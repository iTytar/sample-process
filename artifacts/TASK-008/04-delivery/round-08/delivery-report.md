# Delivery Report: TASK-008 (round-08, ревизия 5)

- Роль: manager
- Раунд: 08
- Вердикт: ожидает решения пользователя (принять / замечания)
- Дата: 2026-12-06

## Что реализовано (ревизия 5, итог)

**UI (`process-ui/frontend`):** иконка «Запуск» (▶) только для `launchable=true`; модал выбора процесса + запуск с передачей id задачи; колонка «Процесс» (`processKey`+`processInstanceId`, `-` при null); ручная смена статуса удалена; хардкод `'СОЗДАНА'` отсутствует.

**Backend (process-engine + process-model):**
- **process-engine (без изменений от rev4):** `start` с опц. `{taskId}` → businessKey=id задачи + variable `taskId`; `data.taskStatus` (processVariable `taskStatus`); событие `PROCESS_COMPLETED`; **демо-процесс — авто-прогресс** (`setTaskStatus` → `sampleTask` → endEvent), цепочка `STARTED→COMPLETED→PROCESS_COMPLETED`.
- **process-model (rev5 — явный маппинг состояния по типу события):**
  - `STARTED` → `data.taskStatus`; при пустом → `"! "+taskDefinitionKey` (DEC-020-a);
  - `COMPLETED` → «НЕ ОПРЕДЕЛЕНО» (всегда, без `! <key>`, DEC-020);
  - `PROCESS_COMPLETED` → «ЗАВЕРШЕНО» (всегда, DEC-019).
  - Kafka-потребитель `task-events` (корреляция по `businessKey` + резервная по `processInstanceId`, дедупликация по `sourceEventId`); хранение `processInstanceId`/`processKey`; `launchable = СОЗДАНА && нет процесса` (**повторный запуск недоступен**, `POST /tasks/{id}/process` → 409). «НЕ ОПРЕДЕЛЕНО»/`undefined-state`/`event-state-mapping` — как согласовано (COMPLETED→«НЕ ОПРЕДЕЛЕНО» явно; устаревшие ключи удалены). DEBUG-логирование событий (ADR-008). Удалена неиспользуемая инъекция `taskProperties`.
- **process-gateway:** без изменений.

## Как использовать

```bash
./mvnw clean install       # полная сборка + install (+ Jib Docker-образы)
docker compose up -d       # kafka → model/engine → gateway
```
`http://localhost:8080/` → «Задачи». У «СОЗДАНА» без процесса — иконка ▶ → выбрать процесс → запустить. Демо-процесс исполняется автоматически; статус задачи по цепочке: **«На согласовании» (STARTED) → «НЕ ОПРЕДЕЛЕНО» (COMPLETED) → «ЗАВЕРШЕНО» (PROCESS_COMPLETED)**.

## Подтверждение критериев приёмки

| AC | Результат | Способ подтверждения |
|---|---|---|
| AC-01 | ✅ | иконка только для `launchable=true` |
| AC-02 | ✅ | клик → модал выбора процесса |
| AC-03 | ✅ | запуск: businessKey=id задачи + variable taskId |
| AC-04 | ✅ | статус из события движка: явный маппинг (STARTED→taskStatus, COMPLETED→«НЕ ОПРЕДЕЛЕНО», PROCESS_COMPLETED→«ЗАВЕРШЕНО») |
| AC-05 | ✅ | ручная смена удалена; создание/список без регресса |
| AC-06 | ✅ | `./mvnw -B verify` BUILD SUCCESS |
| AC-07 | ✅ | ошибки запуска — в модале |
| AC-08 | ✅ | повторный запуск недоступен (processInstanceId, 409) |
| AC-09 | ✅ | явный маппинг состояния (rev5, ADR-009) |
| AC-10 | ✅ | колонка «процесс» (processKey+processInstanceId, `-` при null) |

Сборка зелёная: `./mvnw -B verify` — BUILD SUCCESS (71 IT). Ревью архитектора: **APPROVED** (rev5). Тест-отчёт: **PASS (10/10 AC)**.

## История доработок

- round-01..07: PASS/исправления, ревизии 1→4; `mvn clean install` стабилизирован (round-07).
- round-08: ревизия 5 (DEC-020/020-a) — явный маппинг: `STARTED`→taskStatus/`! <key>`; `COMPLETED`→«НЕ ОПРЕДЕЛЕНО»; `PROCESS_COMPLETED`→«ЗАВЕРШЕНО». PASS (10/10 AC).

## Известные ограничения

- Демо-цепочка — 3 события; `TASK_*` не публикуются (авто-демо, serviceTask, DEC-016).
- На `COMPLETED` состояние — «НЕ ОПРЕДЕЛЕНО» (явное значение маппинга, DEC-020); «На согласовании» — только на `STARTED`.
- `processKey` при резервной записи может быть `null`; дедупликация на уровне приложения (нет DB-уникального индекса).
- UI-сценарии подтверждены кодом/контрактом + сборкой; ручной прогон в браузере — на стороне пользователя.

## Очистка окружения

Сборка Maven — без внешних процессов/контейнеров; embedded-брокеры Kafka завершаются со сборкой. Предсуществующая MCP-инфраструктура — вне scope, не тронута. Окружение задачи **чистое**.
