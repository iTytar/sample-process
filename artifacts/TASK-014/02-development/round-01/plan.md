# TASK-014 — План разработки (02-development, round 1)

Реализация по `01-architecture/tasks.md` (T-01..T-06), дизайн рев. 1, ADR-001..004.
Принцип: `mvn -B verify` зелёный после каждой задачи (T-05 включает IT-компиляцию —
DEC-005 снимает исключение Q-ARCH-01).

## Порядок работ

### T-01. Модуль process-common: каркас + 4 контракта + unit-тесты
- `pom.xml` (root): `<module>process-common</module>` первым в `<modules>`.
- `process-common/pom.xml` (новый): parent `process-parent`, `packaging=jar`;
  зависимости `com.fasterxml.jackson.core:jackson-annotations` (версия — BOM root),
  `spring-boot-starter-test` (test). Без `spring-boot-maven-plugin`, без Jib (ADR-001).
- Новые классы (package `net.tyt.process.common`):
  - `api/ApiError.java` — перенос `model.dto.ApiError` (включая `@JsonInclude(NON_NULL)`,
    вложенный `FieldError`);
  - `event/TaskEventPayload.java` — по `model.event.TaskEventPayload`
    (`String eventType` + 6-арг. конструктор, ADR-004);
  - `event/CloudEvent.java` — record по `model.event.CloudEvent` + фабрика
    `of(String source, String type, TaskEventPayload data)` (ADR-002);
  - `engine/EngineOutcome.java` — перенос `model.client.EngineOutcome`.
- Новые unit-тесты: `event/CloudEventTest`, `event/TaskEventPayloadTest`,
  `api/ApiErrorTest`.
- Проверка: `mvn -B verify`; `mvn -pl process-common dependency:tree`
  (только jackson-annotations + тестовые).

### T-02. process-model: JPA-сущности → пакет jpa, переименование *Entity
- `domain/Task.java` → `jpa/TaskEntity.java`; `domain/TaskState.java` →
  `jpa/TaskStateEntity.java`; `domain/ProcessStep.java` →
  `jpa/ProcessStepEntity.java` (JPA-маппинг без изменений; `toDto/fromDto` пока
  сохраняются — T-04); `Urgency` остаётся в `domain` (ADR-004).
- Репозитории: типы + FQN в JPQL (`TaskStateRepository.findLatestByTaskIdIn`,
  `ProcessStepRepository.incrementActiveCount/decrementActiveCount`).
- Сервисы/консьюмер: импорты/FQN на `jpa.*Entity`.
- Unit-тесты: импорты/FQN; `TaskDtoTest`/`TaskStateDtoTest` (пакет `domain`) —
  сущности через импорт `jpa.*` (удаляются в T-04).
- IT не трогаются (используют только `domain.Urgency` — проверено).

### T-03. process-model: dto → domain
- Перенос `dto.{Task,TaskState,ProcessStep,TaskPage,TaskEntry,TaskProcessLink}` →
  `domain` (поля/валидация без изменений); `dto/ApiError` — до T-05.
- Новый `domain/ProcessStepTracker` (7 полей, ADR-003); новый метод
  `domain.Task.withAcknoledged(boolean)`.
- Импорты main (`controller`, `client`, `service`, `kafka`) + unit-тесты.

### T-04. process-model: toDomain()/fromDomain() на границе (FR-02, FR-06)
- `jpa.TaskEntity`: удалить `toDto/fromDto`; добавить `toDomain()`
  (`acknoledged = null`) / `static fromDomain(Task)` (null→null).
- `jpa.TaskStateEntity`: `toDomain()` (`taskId = task.getId()` без lazy-инициализации;
  `sourceEventId` не переносится) / `static fromDomain(TaskState)`.
- `jpa.ProcessStepEntity`: `toDomain()` → `ProcessStepTracker` /
  `static fromDomain(ProcessStepTracker)`.
- Сервисы: `toDto→toDomain(+withAcknoledged)` (5 мест: `createTask`, `getTask`,
  `associateProcess`, `listTasks`, `completeStep`); `firstActiveStep` →
  `Optional<ProcessStepTracker>`; `transitionFor` — `stepId()/stepName()`.
- Тесты: удалить `TaskDtoTest`/`TaskStateDtoTest`; новые `jpa/TaskEntityTest`,
  `jpa/TaskStateEntityTest`, `jpa/ProcessStepEntityTest` (round-trip — AC-02);
  обновление `TaskServiceTest`, `TaskEventServiceTest`, `ProcessStepServiceTest`,
  `CompleteStepServiceTest`.

### T-05. process-model ↔ process-common
- `process-model/pom.xml`: зависимость `process-common`.
- `ApiError` → `common.api` (`GlobalExceptionHandler`); удалить `dto/ApiError.java`.
- `CloudEvent`/`TaskEventPayload` → `common.event` (`TaskEventConsumer`); удалить
  `event/` (пакет).
- `EngineOutcome` → `common.engine` (`ProcessEngineClient`, `CompleteStepService`);
  удалить `client/EngineOutcome.java`.
- Тесты: удалить `event/TaskEventPayloadTest`; импорты в
  `TaskEventConsumerTest`, `ProcessEngineClientTest`, `CompleteStepServiceTest`,
  `GlobalExceptionHandlerTest`.
- **DEC-005:** механическое обновление ТОЛЬКО импортов в 3 IT
  (`TaskCompleteStepApiIT`, `TaskEventConsumerIT`, `ProcessStepStateIT`):
  `model.event.*` → `common.event.*`; ассерты/JSON-контракты не менять.

### T-06. process-engine ↔ process-common
- `process-engine/pom.xml`: зависимость `process-common`.
- Удалить `dto/ApiError`, `event/CloudEvent`, `event/TaskEventPayload`
  (в `event` остаётся `TaskEvent`).
- 3 слушателя: `new TaskEventPayload(..., event, ...)` → `event.name()` (ADR-004).
- `KafkaTaskEventPublisher`: `CloudEvent.of(props.getKafka().getSource(),
  props.getKafka().getTypePrefix() + "." + event.typeSuffix(), payload)`.
- `GlobalExceptionHandler` (engine): `ApiError` → `common.api`.
- `TaskEventPublisher`: импорт `TaskEventPayload` → common.
- Unit-тесты: `CloudEventTest` (общая фабрика), `TaskEventPayloadTest`
  (`TaskEvent.X` → `TaskEvent.X.name()`), `KafkaTaskEventPublisherTest`,
  listener-тесты.

## Команды

- После каждой задачи: `./mvnw -B verify` (wrapper в корне).
- T-01 дополнительно: `./mvnw -pl process-common dependency:tree`.
- Fинальный: `./mvnw -B verify` (весь reactor: unit + IT).
