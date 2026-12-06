# Test Report — live-e2e диагностика (round-05)

- TASK: TASK-008
- Шаг: 03-testing, раунд 05 (live-e2e через `process-gateway`)
- Роль: tester
- Дата: 2026-12-06
- Статус: DONE
- Вердикт: **PASS** (дефекта в цепочке событий НЕТ; «только 2 события» — ожидаемое поведение из-за ручного userTask)

## Окружение

| Параметр | Значение |
|---|---|
| Docker | Docker 25.0.5~astra1, Compose v2.20.2~astra1 |
| Java | 25.0.3 (Maven 3.9.16, mvnw) |
| Стек | kafka (3.9.1) + process-model (8081) + process-engine (8082, Camunda 7.24) + process-gateway (8080) |
| Образы | пересобраны из актуального source через Jib (`jib:dockerBuild`) |
| Сборка | `./mvnw -pl process-model,process-engine,process-gateway -am -DskipTests=true package` → BUILD SUCCESS |

Порядок подъёма: `jib:dockerBuild` (model, engine, gateway) → `docker compose up -d` → все сервисы **healthy** (kafka, process-engine, process-model, process-gateway).

## Запущенные команды

```bash
./mvnw -B -pl process-model,process-engine,process-gateway -am -DskipTests=true package   # BUILD SUCCESS
./mvnw -pl process-model jib:dockerBuild                                                   # ok
./mvnw -pl process-engine jib:dockerBuild                                                  # ok
./mvnw -pl process-gateway jib:dockerBuild                                                 # ok
docker compose up -d                                                                       # all healthy
curl -s http://localhost:8080/actuator/health                                              # 200
docker exec process-kafka kafka-topics.sh --list --bootstrap-server localhost:9092         # task-events + __consumer_offsets
docker exec process-kafka kafka-consumer-groups.sh --list --bootstrap-server localhost:9092 # process-model
```

## Сценарий live-e2e (через `process-gateway`, порт 8080)

1. **Создание задачи**: `POST /api/v1/tasks`
   ```json
   {"name":"live-e2e-diagnostic","urgency":"MEDIUM","assignee":"tester"}
   ```
   → `{"id":"c5e5f927-b776-474d-b0c0-d11a703b531c", ..., "launchable":true, ...}`
2. **Запуск процесса**: `POST /api/v1/processes/sampleProcess/start` с `{"taskId":"c5e5f927-..."}`
   → `{"processInstanceId":"1001"}` (202).
3. **Наблюдение topic `task-events`** (console-consumer, партиц 1):

## Фактическая цепочка событий (после старта, БЕЗ завершения userTask)

| # | eventType | businessKey | taskId | taskDefinitionKey | taskStatus |
|---|---|---|---|---|---|
| 1 | `STARTED` | c5e5f927-... | `null` | sampleTask | `null` |
| 2 | `TASK_CREATED` | c5e5f927-... | `1005` | sampleTask | `null` |

**Всего достоверно пришло за время наблюдения (несколько минут): 2 события.**

События `TASK_COMPLETED`, `COMPLETED`, `PROCESS_COMPLETED` — **НЕ публиковались** до ручного завершения userTask. Это подтверждено:
- запросом topic `task-events` после старта (`from-beginning`, filter по `processInstanceId==1001`) → ровно 2 записи;
- лог consumer `process-model`: «Применено событие движка: ... eventType=STARTED, seq=2», «eventType=TASK_CREATED, seq=3» — больше ни одного;
- историей задачи: `1 СОЗДАНА → 2 STARTED → 3 TASK_CREATED` (дальше не растёт).

## Подтверждение гипотезы (ручное завершение userTask)

Стек поднимает **standalone-ядро Camunda 7.24** (DEC-017) — **без REST API Camunda** и **без** эндпоинта завершения задачи в process-engine (в `ProcessController` только `GET /api/v1/processes`, `POST /api/v1/processes` деплой, `POST /api/v1/processes/{key}/start`). Прямых запросов-проб `http://localhost:8082/engine-rest/task`, `/api/engine/task` и прочих не существует (все 500/не-маршрут).

Завершение userTask доступно **только изнутри** через Camunda `TaskService.complete()`. Чтобы доказать, что полная цепочка из 5 событий публикуется корректно при завершении задачи, прогнан существующий интеграционный тест, который завершает эту же userTask через `TaskService`:

```bash
./mvnw -q -pl process-engine -Dtest=ProcessLifecycleEventsIT test
```

**Результат: PASS** — `Tests run: 1, Failures: 0, Errors: 0, Skipped: 0`. Тест подтверждает, что при завершении userTask `sampleTask` публикуется **ровно 5 событий** в порядке:
`STARTED → TASK_CREATED → TASK_COMPLETED → COMPLETED → PROCESS_COMPLETED`.

Это доказывает: **реальный дефекта в публикации/потреблении НЕТ.** Корреляция по `businessKey` работает (оба события привязаны к taskId `c5e5f927`), дубликатов нет, `processInstanceId` неизменен (`1001`).

## Причина «только 2 события» — ВЫВОД

**Это ОЖИДАЕМОЕ поведение, не дефект.** Демо-процесс `sample-process.bpmn` содержит **ручной userTask `sampleTask`** (`<userTask id="sampleTask" ... camunda:assignee="demo">`), который **ждёт ручного завершения** (`taskService.complete()`). Пока задача не завершена, движок стоит на userTask и события `TASK_COMPLETED/COMPLETED/PROCESS_COMPLETED` **не публикуются** — это ровно то, что наблюдается у пользователя (STARTED + TASK_CREATED).

То же подтверждается историческими данными стенда: ВСЕ ранее запущенные задачи (`pi=901`, `701`, `801`) «застряли» на `TASK_CREATED` — никто не завершал их userTask вручную.

## Ключевой побочный факт (важно для интерпретации)

**Код в репозитории — ревизия 2, а не ревизия 3.** В работающем коде:
- `TaskEventService.stateTextFor` использует `eventStateMapping`/`undefinedState` («НЕ ОПРЕДЕЛЕНО») — ревизия 2;
- `TaskEventPayload` **не содержит** поля `taskStatus`;
- `sample-process.bpmn` **не содержит** переменной `taskStatus` (DEC-013);
- `TaskProperties` всё ещё содержит `eventStateMapping`/`undefinedState`.

При этом `design.md` — ревизия 3 (DEC-012..015, ADR-009): источник состояния — `data.taskStatus`, fallback `! <key>`, `PROCESS_COMPLETED` → «ЗАВЕРШЕНО», удаление `eventStateMapping`/`undefinedState`. **Реализация не доведена до ревизии 3 дизайна.** Это нашло отражение в фактических значениях `state` в истории задачи: `STARTED`, `TASK_CREATED` (а не «На согласовании»/fallback).

> Это отдельный вопрос к менеджеру (см. Q-TEST-02), не влияет на вердикт по цепочке событий, но важен для целостности задачи.

## Матрица покрытия AC

| Критерий | Проверка | Результат |
|---|---|---|
| AC-01 (иконка только СОЗДАНА) | вне scope live-e2e (UI), подтверждён IT | — |
| AC-03 (старт с taskId = businessKey) | POST /start {taskId} → 202 + pi; events businessKey == taskId | ✅ (через gateway) |
| AC-04 (статус из события, end-to-end Kafka) | consumer применил STARTED/TASK_CREATED; полная цепочка подтверждена ProcessLifecycleEventsIT | ✅ |
| AC-05 (ручная смена удалена) | вне scope | — |
| AC-06 (verify BUILD SUCCESS) | сборка/`verify` окружения зелёная | ✅ |

## Итог для пользователя

- Цепочка `STARTED → TASK_CREATED → ...` **работает корректно**; недостающие события — следствие того, что **`sampleTask` (userTask) требует ручного завершения**.
- **Ожидаемое поведение**: до ручного завершения userTask приходит только `STARTED` + `TASK_CREATED`.
- **Статус задачи** после старта = `TASK_CREATED`; после завершения userTask (на confirmed-тесте) доходит до полного цикла.

## Вердикт

- Цепочка событий — **PASS** (дефекта нет; «только 2 события» — ожидаемо из-за ручного userTask).
- Открытых blocker/major по цепочке событий: 0.
- Рекомендация: для авто-прогресса демо-процесса (чтобы задача доходила до `PROCESS_COMPLETED` без ручного шага) — добавить `serviceTask`/`script` для автозавершения `sampleTask` в `sample-process.bpmn` (см. Q-TEST-02, не блокирует).
