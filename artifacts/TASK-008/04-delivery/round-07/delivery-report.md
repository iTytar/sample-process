# Delivery Report: TASK-008 (round-07)

- Роль: manager
- Раунд: 07
- Вердикт: ожидает решения пользователя (принять / замечания)
- Дата: 2026-12-06

## Что реализовано (ревизия 3, итог)

**UI (`process-ui/frontend`):** иконка «Запуск» (▶) только для `launchable=true`; модал выбора процесса + запуск с передачей id задачи; колонка «Процесс» (`processKey`+`processInstanceId`, `-` при null); ручная смена статуса удалена; хардкод `'СОЗДАНА'` отсутствует.

**Backend (process-engine + process-model):**
- **process-engine:** `start` с опц. телом `{taskId}` → businessKey=id задачи + variable `taskId`; `data.taskStatus` (processVariable `taskStatus`); событие `PROCESS_COMPLETED`; **демо-процесс — авто-прогресс** (`setTaskStatus` (delegate) → `sampleTask` (autocomplete delegate) → endEvent), демо само доходит до конца (цепочка `STARTED→COMPLETED→PROCESS_COMPLETED`).
- **process-model:** Kafka-потребитель `task-events` (корреляция по `businessKey` + резервная по `processInstanceId`, дедупликация по `sourceEventId`), **состояние из `data.taskStatus`**, при пустом — `"! " + taskDefinitionKey`, при пустых обоих — **«ЗАВЕРШЕНО»** (DEC-014). Хранение `processInstanceId`/`processKey`; `launchable = СОЗДАНА && нет процесса` (**повторный запуск недоступен**, `POST /tasks/{id}/process` → 409). «НЕ ОПРЕДЕЛЕНО»/`undefined-state`/`event-state-mapping` удалены (DEC-015). DEBUG-логирование событий (ADR-008).
- **process-gateway:** без изменений.

## Как запустить / использовать

```bash
./mvnw clean install       # полная сборка + install (+ Jib Docker-образы)
./mvnw -pl process-model,process-engine,process-gateway jib:dockerBuild
docker compose up -d       # kafka → model/engine → gateway
```
`http://localhost:8080/` → «Задачи». У «СОЗДАНА» без процесса — иконка ▶ → выбрать процесс → запустить. Демо-процесс исполняется автоматически: статус → «На согласовании» (по `taskStatus`); в колонке «Процесс» — ключ + инстанс; повторный запуск недоступен.

## Подтверждение критериев приёмки

| AC | Результат | Способ подтверждения |
|---|---|---|
| AC-01 | ✅ | иконка только для `launchable=true` |
| AC-02 | ✅ | клик → модал выбора процесса |
| AC-03 | ✅ | запуск: businessKey=id задачи + variable taskId (ProcessStartWithTaskIdIT) |
| AC-04 | ✅ | статус из события: `taskStatus`/fallback/«ЗАВЕРШЕНО» (TaskEventConsumerIT) |
| AC-05 | ✅ | ручная смена удалена; создание/список без регресса |
| AC-06 | ✅ | `./mvnw -B verify` BUILD SUCCESS; `./mvnw -B clean install` стабильно BUILD SUCCESS (2×) |
| AC-07 | ✅ | ошибки запуска — в модале |
| AC-08 | ✅ | повторный запуск недоступен (processInstanceId, 409; TaskProcessLinkIT) |
| AC-09 | ✅ | состояние из `taskStatus`/`! <key>`/«ЗАВЕРШЕНО» |
| AC-10 | ✅ | колонка «процесс» (processKey+processInstanceId, `-` при null) |

Сборка зелёная и стабильная: `./mvnw clean install` — BUILD SUCCESS (2×), `./mvnw -B verify` — BUILD SUCCESS (71 IT). Ревью архитектора: APPROVED (rev1/2/3). Тест-отчёт: PASS (10/10 AC).

## История доработок

- round-01: PASS (7/7); хардкод `'СОЗДАНА'` → DEC-008.
- round-02/03: DEF-001 (boxed Boolean) → DEC-009.
- round-03 сдача: «статус не меняется / повторный запуск / колонка процесса» → ревизия 2.
- round-04: ревизия 2 (+ Q-TEST-01) → PASS (10/10).
- round-05: процесс-model↔Kafka в compose (DEC-011); live-e2e (Q-TEST-01 закрыт; «2 события» — ручной userTask, не дефект).
- round-06: ревизия 3 (DEC-012..017: `taskStatus`, авто-прогресс, «ЗАВЕРШЕНО») → PASS (10/10).
- **round-07:** «`mvn clean install` не собирается» → причина — флейки-IT (`TaskEventConsumerIT`, гонка по `taskStatus`), тест стабилизирован (`awaitSeq(4)`); `mvn clean install` стабильно зелёный.

## Известные ограничения

- Цепочка демо — 3 события (`STARTED→COMPLETED→PROCESS_COMPLETED`); `TASK_*` не публикуются (полностью авто-демо, serviceTask; DEC-016).
- Финальный демо-статус = «На согласовании»; «ЗАВЕРШЕНО» — терминальный предохранитель (DEC-013/014).
- `processKey` при резервной записи может быть `null` (UI покажет `-`); обычно фиксируется синхронным `associateProcess`.
- Дедупликация на уровне приложения (нет DB-уникального индекса `(task_id, sourceEventId)`; ADR-004 §6.1).
- UI-сценарии подтверждены кодом/контрактом + сборкой; ручной прогон в браузере — на стороне пользователя.

## Очистка окружения

Сборка Maven — без внешних процессов/контейнеров; embedded-брокеры Kafka завершаются со сборкой; временные `/tmp/kafka-*` удалены. Предсуществующая MCP-инфраструктура — вне scope, не тронута. Окружение задачи **чистое**.
