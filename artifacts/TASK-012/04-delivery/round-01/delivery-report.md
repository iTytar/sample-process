# Delivery Report: TASK-012 — единая стандартная реализация шагов (входной/выходной топики)

- Роль: manager (шаг DELIVERY, round-01)
- Дата: 2026-12-20
- Статус: **ACCEPTED_BY_USER** (итерация 1/3, основание DEC-013)

## Вердикт пользователя

**Принять** — задача принимается без замечаний.

## Что реализовано

1. **Единая стандартная реализация всех шагов** (DEC-001, DEC-008): при деплое через `POST /api/v1/processes` **и** при автодеплое демо (`sampleProcess`) движок нормализует модель: каждый `serviceTask` → `userTask` (id/имя сохраняются, ручные реализации отбрасываются). Шаг «ждёт» внешнего сигнала как нативный wait-state Camunda (строка задачи в БД) — **перезапуск-безопасно**, нитки не блокируются. `SampleAutoCompleteDelegate` удалён.
2. **Завершение шага** (DEC-002..005, DEC-008): единая точка `StepCompletionService`:
   - **входной Kafka-топик** `step-completions`: `{"processInstanceId","step":{"id","name"}}` (+опц. комментарий) — корреляция **по `id` шага** (taskDefinitionKey), первый активный; `name` — опциональная мягкая сверка (WARN);
   - **REST**: `POST /api/v1/processes/{processInstanceId}/steps/complete`, тело `{"step":{"id","name"},"comment"?}` → **204**; 404 — нет инстанса / нет активного шага с id; 400 — валидация тела. Доступен через gateway (маршрут без изменений).
3. **«Шаг начат»** — существующий `STARTED` в `task-events` (с `taskDefinitionKey` = id и `taskName` = имя) — симметричный контракт завершения.
4. **UI**: отменена клиентская блокировка «Укажите реализацию для узл(а/ов)…» — serviceTask без реализации деплоится (201). Панель свойств (TASK-011) работает как раньше.
5. **Демо `sampleProcess`** (DEC-008): тоже нормализуется — «Запуск» demo останавливается на `sampleTask` и ждёт «закончить шаг» (intended).

## Как запустить/использовать

- Стек: docker-compose (`process-gateway :8080`, `process-engine :8082`, `process-model :8081`, `process-kafka :9092`) — стенд поднят (предзапущен до задачи, не изменялся).
- **Создать/редактировать процесс** в UI: нарисовать шаги (serviceTask/userTask) → «Загрузить в систему» → деплой без требований к реализации.
- **Запустить** процесс (`POST /api/v1/processes/{key}/start` / UI) → процесс входит в первый шаг → в `task-events` событие `STARTED` (несёт `taskDefinitionKey` и `taskName`); шаг активен в разделе «Задачи».
- **Завершить шаг** одним из способов:
  - REST: `curl -X POST http://localhost:8080/api/v1/processes/{processInstanceId}/steps/complete -H 'Content-Type: application/json' -d '{"step":{"id":"<id шага>","name":"<имя>"}}'` → 204;
  - Kafka: в топик `step-completions` → `{"processInstanceId":"...","step":{"id":"...","name":"..."}}`.
  - Процесс продолжает следующий шаг; «шаг закончен» видно по `COMPLETED` в `task-events`; после последнего — `PROCESS_COMPLETED`.
- **Демо**: `GET /api/v1/processes/sampleProcess/bpmn` — `sampleTask` теперь userTask; «Запуск» → инстанс ждёт; завершить: `step.id="sampleTask"`, `step.name="Sample auto task (demo)"`.

## Подтверждение критериев приёмки

| AC | Статус | Подтверждение |
|---|---|---|
| AC-01 (serviceTask без/с «чужой» реализацией → 201; нормализация; демо — userTask, не само-завершается) | ✅ | `StandardStepDeploymentIT` (5 тестов) |
| AC-02 (STARTED с taskDefinitionKey/taskName для обоих типов шагов) | ✅ | `StandardStepEventsIT` |
| AC-03 (сообщение в топик → завершение по id, процесс продолжается; негатив чужого id; дубль — без двойного эффекта) | ✅ | `StandardStepEventsIT` (3) |
| AC-04 (ожидающий шаг активен: taskDefinitionKey/имя) | ✅ | `WaitingStepVisibilityIT` |
| AC-05 (рестарт: ожидание переживает перезапуск; завершение REST и топиком) | ✅ | `RestartStepCompletionIT` (2, две жизни контекста на одной H2) |
| AC-06 (сборки зелёные, нерегрессии; `process-model`/`process-gateway` — 0 изменений) | ✅ | `./mvnw -B verify` — BUILD SUCCESS: process-engine **136 unit + 56 IT**, process-model 80 unit + 60 IT, process-gateway, process-ui (npm ci + build); `npx tsc --noEmit` — 0 ошибок |
| AC-07 (REST: 204/404×2/400×3; через gateway) | ✅ | `StepCompletionApiIT` (6) |

**Дефекты**: DEF-001 (blocker, тестовый) — найден и **исправлен** (pi-коллизия на общем embedded-топике; структурный фикс — «якорь» чтения топика; 3/3 контрольных прогона зелёные). Продуктивных дефектов нет.

Артефакты: `01-architecture/{design.md рев.2, approval.md (APPROVED_BY_USER, итер. 2/3), review.md (APPROVED)}`, `02-development/round-01`, `02-frontend/round-01`, `03-testing/round-01 (PASS + evidence)`.

## Ручной чек-лист для пользователя

1. UI: «Новый процесс» → serviceTask без реализации → «Загрузить в систему» → **201 без ошибки** (AC-01).
2. Запустить процесс → в `task-events` (Kafka) `STARTED` с `taskDefinitionKey`/`taskName`; шаг активен в «Задачах».
3. `POST .../steps/complete` с `step.id` → 204 → `COMPLETED` → следующий шаг / `PROCESS_COMPLETED` (AC-03/AC-07).
4. То же — сообщением в топик `step-completions`.
5. «Запуск» `sampleProcess` → ждёт на `sampleTask` (не само-завершается); завершить по `step.id="sampleTask"` (DEC-008).

## Известные ограничения

- **Демо не само-завершается** (intended, DEC-008) — «Запуск» sampleProcess останавливается на шаге.
- `GET .../bpmn` (в т.ч. в «Редактировать») отдаёт **нормализованный** XML: serviceTask отображаются как userTask (id/имя сохранены; инвариант «хранимое = исполняемое», ADR-002).
- Смена `id` шага в моделлере: старые сообщения с прежним id не найдут шаг (404/WARN) — риск R12, принят.
- **R1 (known recommendation, DEC-012)**: в `kafka-clients 4.1.2` — race KIP-744/KIP-516 («invalid full fetch response»; в IT-среде самоустраняется, в production теоретическая «слепота» до 5 мин). К исполнению в отдельной задаче (апгрейд ≥4.2.x, KAFKA-20040).
- Коммиты TASK-012 включают ранее незакоммиченные изменения прошлых задач в файлах, которые касались (git-механика; зафиксировано в self-check разработчика) — контекст аудита.

## Очистка окружения

- В ходе задачи запускались только Maven/npm/node-процессы (все завершены; промежуточные отладочные прогоны остановлены вручную); embedded Kafka — внутри JVM Maven-процесса (порты освобождены).
- Временные файлы `/tmp/opencode/*` — **удалены** (критичные выдержки логов — в `03-testing/round-01/evidence/`).
- Docker-стенд (gateway/engine/model/kafka) и MCP-контейнеры: работали **до** начала задачи, в ходе TASK-012 не запускались и не останавливались (не ресурсы задачи). Остановка — отдельным действием при желании.
