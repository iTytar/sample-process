# Delivery Report: TASK-008 (round-03)

- Роль: manager
- Раунд: 03
- Вердикт: ожидает решения пользователя (принять / замечания)
- Дата: 2026-12-05

## Что реализовано

**UI (`process-ui/frontend`):**
1. **Ручная смена статуса удалена** — инлайн-редактор `StateChangeControl` убран (FR-05, DEC-004).
2. **Иконка «Запуск»** (▶) — отображается **только для задач, у которых `launchable=true`** (`LaunchControl.tsx`), т.е. в состоянии «СОЗДАНА» (FR-01/FR-02).
3. **Модал запуска процесса** (`LaunchProcessModal.tsx`): выбор загруженного в Camunda процесса + запуск с передачей id задачи; после успеха список обновляется (FR-07); ошибки в модале (FR-06/AC-07).
4. **Хардкод `'СОЗДАНА'` удалён** — иконка показывается по `task.launchable`, значение исходит из model (DEC-008).

**Backend:**
- **process-engine (Camunda):** `POST /api/v1/processes/{processKey}/start` расширен опц. телом `{"taskId": "<uuid>"}` → `businessKey = id задачи` + processVariable `taskId` (ADR-001, DEC-002). Обратная совместимость: без тела/без `taskId` — как раньше. В события добавлен `businessKey`; новое событие `PROCESS_COMPLETED` (ADR-002/003, DEC-006).
- **process-model:** Kafka-потребитель topic `task-events` (`TaskEventConsumer`): корреляция по `businessKey`, ручной ack, дедупликация по `sourceEventId`, маппинг «событие→состояние» (default=`eventType`, конфигурируемо через `process-model.task.event-state-mapping`) (ADR-004/005, DEC-001/003). В DTO задачи добавлено `launchable: Boolean` (вычисляется из `process-model.task.initial-state`; DEC-008/009).
- **process-gateway:** без изменений (маршрут `/api/v1/processes/**` → движок уже активен).

## Как запустить / использовать

```bash
./mvnw -B verify           # полная сборка (+ UI)
# запуск через docker-compose (gateway 8080 + model 8081 + engine 8082 + Kafka)
docker compose up
```
Открыть `http://localhost:8080/` → «Задачи». У задач в состоянии «СОЗДАНА» — иконка ▶ → выбрать процесс → «Запустить». Статус задачи проставляется по событиям движка (при завершении процесса задача «передаётся в процесс»).

## Подтверждение критериев приёмки

| AC | Результат | Способ подтверждения |
|---|---|---|
| AC-01 | ✅ | иконка только для `launchable=true`; прочие скрыта |
| AC-02 | ✅ | клик → модал выбора процесса (listProcesses) |
| AC-03 | ✅ | запуск передаёт задачу: businessKey=id задачи + variable taskId (ProcessStartWithTaskIdIT, 202) |
| AC-04 | ✅ | статус из события движка (TaskEventConsumerIT @EmbeddedKafka: correlation, dedup, завершение) |
| AC-05 | ✅ | ручная смена удалена; POST /api/v1/tasks — 201 (DEF-001 закрыт); список/создание/разделы TASK-007 без регресса |
| AC-06 | ✅ | `./mvnw -B verify` BUILD SUCCESS (ui/gateway/model/engine); ProcessLifecycleEventsIT 4→5 обновлён |
| AC-07 | ✅ | ошибки запуска — в модале; пустой выбор/ошибки обработаны |

Сборка зелёная: `./mvnw -B verify` — BUILD SUCCESS (ui, gateway unit 1+IT 2, model unit 47+IT 41, engine unit 51+IT 15). Ревью архитектора: APPROVED (round-01 и round-02). Тест-отчёт: PASS (7/7 AC).

## История доработок

- round-01: PASS (7/7), но пользователь на сдаче запросил убрать хардкод `'СОЗДАНА'` → DEC-008 (launchable в DTO).
- round-02: выявлен DEF-001 (bключ.: примитивный `boolean launchable` ломал `POST /api/v1/tasks`, 400) → DEC-009 (boxed `Boolean launchable`).
- round-03: DEF-001 закрыт, PASS (7/7), `./mvnw -B verify` зелёный.

## Известные ограничения

- Сквозной live-e2e через `process-gateway` автоматизированно не запускался (Q-TEST-01, не блокирует; маршрут `/api/v1/processes/**` не изменён с TASK-007, риск низкий). Сценарии подтверждены IT.
- Дедупликация на уровне приложения (нет DB-уникального индекса `(task_id, sourceEventId)`) — ADR-004 §6.1.
- Сквозной AC-04 проверяется в process-model зеркальным CloudEvents-контрактом движка (два модуля — отдельные приложения); движковый контракт подтверждён отдельными IT.
- UI-сценарии (AC-01/02/05/07) подтверждены по коду/контракту + сборкой; ручной прогон в браузере — на стороне пользователя.

## Очистка окружения

Maven-процессы не остались; фоновых сервисов/контейнеров этой задачей не поднималось; встроенные `@EmbeddedKafka` останавливаются JVM. Отмечены два **предсуществующих** root-процесса `java -jar /app/app.jar` (порты 8051/8054, старт до задачи) — вне scope задачи. Окружение задачи **чистое**.
