# Согласование архитектуры: TASK-014

## Сводка (итерация 1/3)

Дизайн рев. 1 (`design.md` + ADR-001..004 + `tasks.md` T-01..T-06):

- Новый Maven-модуль `process-common` (пакет `net.tyt.process.common`): ровно 4 контракта — `api.ApiError`(+FieldError), `event.CloudEvent`(+общая фабрика `of(source,type,payload)`), `event.TaskEventPayload`(`eventType=String`), `engine.EngineOutcome`. Без Spring/JPA, без Jib; зависимости — `jackson-annotations` (версия из BOM) + `spring-boot-starter-test`.
- Направление зависимостей: `process-model → process-common ← process-engine` (ADR-001); прямых зависимостей model↔engine не вводится.
- Не в common: `ProcessStep` (лимиты валидации model ≤100 / engine ≤512 — объединение изменило бы 400-поведение, NFR-01), `TaskEvent` (Camunda-специфика), `CompleteStep*/StartProcess*/ProcessDefinition/ProcessBpmnDto` (только engine) (ADR-002).
- `process-model`: JPA-сущности → `jpa.{TaskEntity,TaskStateEntity,ProcessStepEntity}` (маппинг без изменений); `dto` → `domain` (6 records, поля без изменений); `Urgency` — в `domain`; новый record `domain.ProcessStepTracker`; конверсии `toDomain()`/`fromDomain(...)` (ADR-003: `acknoledged` — derived через `Task.withAcknoledged`, `sourceEventId` — persistence-only; `firstActiveStep` → `Optional<ProcessStepTracker>`).
- API REST/Kafka, схема БД, `process-ui`, `process-gateway` — без изменений (NFR-01/02/05, DEC-003).
- План миграции T-01..T-06: зелёный reactor `mvn -B verify` после каждой задачи (исключение R1/Q-ARCH-01 снято решением DEC-005).

## Ответ пользователя (итерация 1/3)

**Согласовать** (дизайн без изменений).

Дополнительно по Q-ARCH-01 (блокирующий для Development gate): выбран **вариант A** — по прямому указанию пользователя разработчику разрешено **механическое обновление только импортов** в 3 model-IT (`TaskCompleteStepApiIT`, `TaskEventConsumerIT`, `ProcessStepStateIT`) в рамках T-05; ассерты и JSON-контракты IT не менять (→ DEC-005).

## Вердикт

**APPROVED_BY_USER** — итерация 1/3, основание `DEC-004`. Переход: DEVELOPMENT (round 1, T-01..T-06).
