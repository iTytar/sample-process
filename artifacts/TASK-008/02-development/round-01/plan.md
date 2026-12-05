# Plan: TASK-008 — 02-development, round-01 (backend)

- Роль: developer
- Вердикт: READY_FOR_REVIEW (см. step.json)

## Скоуп (backend: process-engine + process-model)

Закрываю задачи из `01-architecture/tasks.md` по зоне разработчика (backend):
`T-01`..`T-10` (кроме `T-11` UI и `T-12` сборки полной). `process-gateway` — без
изменений (маршрут `/api/v1/processes/**` уже есть, NFR-05/design §3.4).

### process-engine (ADR-001/002/003)
- T-01: `dto/StartProcessRequest` (record `{ UUID taskId }`) + расширение
  `ProcessController.start` опц. `@RequestBody(required=false)`.
- T-02: `ProcessService.startProcess(String, UUID)` — businessKey+переменная `taskId`
  при не-null; обратная совместимость (`null` → прежнее поведение).
- T-03: `event/TaskEventPayload.businessKey` + заполнение в node-/task-слушателях из
  processVariable `taskId`.
- T-04: `event/TaskEvent.PROCESS_COMPLETED` + `listener/ProcessCompletionListener`
  (process-level `end`) + правка `bpmn/sample-process.bpmn` (process-level
  executionListener end).
- T-05: unit-тесты (обновление существующих + новые).

### process-model (ADR-004/005)
- T-06: зеркальный контракт `event/CloudEvent`, `event/TaskEventPayload`.
- T-07: `spring-boot-starter-kafka` + `application.yml` (`spring.kafka.consumer.*`,
  `process-model.kafka.topic`), `TaskProperties.kafka`.
- T-08: `kafka/TaskEventConsumer` (`@KafkaListener`, парсинг, корреляция по
  businessKey, ручной ack, пропуск при null/нет задачи).
- T-09: `domain.TaskState.sourceEventId` (nullable) + `service/TaskEventService.applyProcessEvent`
  (идемпотентный append, seq=max+1, маппинг `eventStateMapping` default=eventType) +
  `TaskProperties.task.eventStateMapping`.
- T-10: unit-тесты.

## Порядок
1. process-engine main (DTO, controller, service, event, listeners, BPMN).
2. process-engine unit-тесты.
3. process-model main (pom, конфиг, контракт событий, consumer, service, entity, props).
4. process-model unit-тесты.
5. Сборка и self-check.

## Затрагиваемые файлы
Указаны в `changes.md`.
