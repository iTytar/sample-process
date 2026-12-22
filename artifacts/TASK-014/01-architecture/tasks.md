# TASK-014 — Декомпозиция (tasks.md, round 1)

Для разработчика. UI-задач нет (process-ui не затрагивается, NFR-05).
Принцип: **`mvn -B verify` зелёный после каждой задачи** (исключение в T-05 —
см. Q-ARCH-01; при варианте A исключение снимается).
Общее правило для всех задач: обновляются только импорты/имена; логики,
сообщения, JSON-форматы, `@Transactional`, аннотации JPA — без изменений.
Коммит после каждой задачи: `TASK-014: <описание> round-1`.

## T-01. Модуль process-common: каркас + 4 контракта + unit-тесты

Зависимости: нет (первая задача).
Файлы:

- `pom.xml` (root): `<modules>` — добавить `process-common` первым.
- `process-common/pom.xml` (новый): parent `process-parent`, `packaging=jar`,
  name/description по образцу других модулей; зависимости:
  `com.fasterxml.jackson.core:jackson-annotations` (без версии — BOM root),
  `spring-boot-starter-test` (test). Без `spring-boot-maven-plugin`, без
  активации Jib (ADR-001).
- `process-common/src/main/java/net/tyt/process/common/api/ApiError.java` —
  перенос из `model.dto.ApiError` (построчно, включая `@JsonInclude(NON_NULL)`
  и `FieldError`).
- `process-common/src/main/java/net/tyt/process/common/event/TaskEventPayload.java`
  — по `model.event.TaskEventPayload` (`String eventType` + 6-арг. конструктор;
  ADR-004).
- `process-common/src/main/java/net/tyt/process/common/event/CloudEvent.java` —
  record по `model.event.CloudEvent` + статическая фабрика
  `of(String source, String type, TaskEventPayload data)` (semантика
  `engine.event.CloudEvent.of`, ADR-002).
- `process-common/src/main/java/net/tyt/process/common/engine/EngineOutcome.java`
  — перенос из `model.client.EngineOutcome` (без изменений).
- Unit-тесты (new): `process-common/src/test/java/net/tyt/process/common/...`:
  - `event/CloudEventTest` — `of()`: specversion "1.0", `type` pass-through,
    `subject = pi + ":" + key` (включая `key = null` → `"…:null"`, как сейчас),
    `time = payload.timestamp()`, `datacontenttype = "application/json"`,
    `id` — UUID и уникальный между вызовами.
  - `event/TaskEventPayloadTest` — 6-арг. конструктор → `taskName() == null`;
    7-арг. канонический.
  - `api/ApiErrorTest` — конструкторы record/`FieldError`, значения полей
    (JSON-поведение `@JsonInclude(NON_NULL)` по-прежнему подтверждается
    существующими `GlobalExceptionHandlerTest`/IT в model и engine —
    в common mapper не подключаем, чтобы не расширять зависимости).

Критерии готовности:

- [ ] reactor `mvn -B verify` зелёный (дубли в model/engine пока существуют —
      это нормально, T-05/T-06 их уберут);
- [ ] `process-common` не содержит зависимостей от Spring/JPA/Kafka
      (проверка: `mvn -pl process-common dependency:tree` — только
      jackson-annotations + тестовые).
Ожидаемые тесты: 3 новых unit-тест-класса common.

## T-02. process-model: JPA-сущности → пакет jpa, переименование *Entity

Зависимости: T-01 (формально сборка не зависит; порядок — после common).
Файлы (main):

- `model/domain/Task.java` → `model/jpa/TaskEntity.java` (класс `TaskEntity`,
  `@Entity @Table(name="task")`, все поля/аннотации/конструкторы/setters без
  изменений; `toDto/fromDto` пока сохраняются — T-04).
- `model/domain/TaskState.java` → `model/jpa/TaskStateEntity.java`.
- `model/domain/ProcessStep.java` → `model/jpa/ProcessStepEntity.java`.
- `model/domain/Urgency.java` — **остается** (ADR-004).
- `repository/TaskRepository.java` — `Task` → `TaskEntity`
  (метод `findByProcessInstanceId` и т.д.).
- `repository/TaskStateRepository.java` — тип `TaskStateEntity` + **FQN в JPQL**:
  `findLatestByTaskIdIn` (`select ts from net.tyt.process.model.jpa.
  TaskStateEntity ts ... ts2`).
- `repository/ProcessStepRepository.java` — тип `ProcessStepEntity` + **FQN в
  JPQL**: `incrementActiveCount`, `decrementActiveCount`
  (`update net.tyt.process.model.jpa.ProcessStepEntity p ...`).
- `service/TaskService.java`, `service/TaskEventService.java`,
  `service/ProcessStepService.java`, `service/CompleteStepService.java` —
  импорты/использования `net.tyt.process.model.jpa.*` (simple-имена в
  полностью-квалифицированных обращениях обновить).
- `kafka/TaskEventConsumer.java` — импорты (`domain.Task` → `jpa.TaskEntity`).

Тесты (unit, зона разработчика): `TaskEventServiceTest`, `ProcessStepServiceTest`,
`CompleteStepServiceTest`, `TaskServiceTest`, `TaskControllerTest`,
`ProcessEngineClientTest`, `TaskEventConsumerTest`, `GlobalExceptionHandlerTest`,
`TaskPropertiesTest` — импорты `domain.{Task,TaskState,ProcessStep}` →
`jpa.{TaskEntity,TaskStateEntity,ProcessStepEntity}` (то, что ссылается на
сущности; на DTO — пока нет, T-03).

**IT (проверка):** `domain.Urgency` не трогается → IT компилируются без
изменений (TaskApiIT, TaskListIT, PersistenceIT, TaskProcessLinkIT,
TaskCompleteStepApiIT, TaskEventConsumerIT, ProcessStepStateIT — только Urgency
из domain; проверено).

Критерии готовности:

- [ ] в пакете `model.domain` нет классов с `@Entity` (остаются только
      `Urgency` + в T-03 dto-классы);
- [ ] `model.jpa` содержит ровно `TaskEntity`, `TaskStateEntity`,
      `ProcessStepEntity` с прежними JPA-аннотациями и маппингом (AC-01
      частично);
- [ ] `mvn -B verify` зелёный.
Ожидаемые тесты: существующие unit/IT без изменения логики.

## T-03. process-model: dto → domain (доменная модель)

Зависимости: T-02.
Файлы (main):

- Перенос в `model/domain/` (пакет освобождён от сущностей; `Urgency` уже тут):
  `Task`, `TaskState`, `ProcessStep`, `TaskPage`, `TaskEntry`,
  `TaskProcessLink` — **структура полей, ограничения Bean Validation и
  сообщения без изменений**; import `Urgency` в `domain.Task` становится
  неявным.
- **Новый** `model/domain/ProcessStepTracker.java`:
  `record (UUID id, String processInstanceId, String stepId, String stepName,
  int activeCount, Instant startedAt, Instant updatedAt)` + javadoc
  (соотнесение с `jpa.ProcessStepEntity`, ADR-003).
- **Новый метод** в `model/domain/Task`:
  `public Task withAcknoledged(boolean acknoledged)` (копия record с новым
  флагом).
- `model/dto/ApiError.java` **остаётся до T-05** (его перенос в common и
  переключение `GlobalExceptionHandler` — в T-05; промежуточно `domain.*`
  импортирует `dto.ApiError` — допустимо).
- Обновить импорты: `controller/TaskController.java`,
  `client/ProcessEngineClient.java` (вложенный `CompleteStepRequest` →
  `domain.ProcessStep`), `service/*` (простые имена DTO), unit-тесты
  (`TaskControllerTest` и т.д.).

Критерии готовности:

- [ ] в пакете `model.dto` остался только `ApiError` (финальное удаление — T-05,
      AC-03);
- [ ] `domain` = 8 классов: Task, TaskState, ProcessStep, TaskPage, TaskEntry,
      TaskProcessLink, Urgency, ProcessStepTracker;
- [ ] `mvn -B verify` зелёный.
Ожидаемые тесты: существующие (импорты).

## T-04. process-model: toDomain()/fromDomain() на границе (FR-02, FR-06)

Зависимости: T-03.
Файлы (main):

- `jpa/TaskEntity`: удалить `toDto(boolean)/fromDto`; добавить
  `Task toDomain()` (`acknoledged = null`) и
  `static TaskEntity fromDomain(Task)` (null→null; 7 полей зеркально;
  `acknoledged` игнорируется).
- `jpa/TaskStateEntity`: удалить `toDto/fromDto`; добавить
  `TaskState toDomain()` (`taskId = task.getId()` без lazy-инициализации;
  `state = new ProcessStep(stateId, state)`) и `static TaskStateEntity
  fromDomain(TaskState)` (null→null; task — detached с id).
- `jpa/ProcessStepEntity`: добавить `ProcessStepTracker toDomain()` и
  `static ProcessStepEntity fromDomain(ProcessStepTracker)` (null→null).
- `service/TaskService`: `saved.toDto(true)` → `saved.toDomain().
  withAcknoledged(true)`; `task.toDto(isAcknoledged(…))` →
  `task.toDomain().withAcknoledged(isAcknoledged(…))`; история —
  `TaskStateEntity::toDomain`.
- `service/TaskEventService`: `previous.map(TaskStateEntity::toDomain)`;
  `saved.toDomain()`; `transitionFor` — `ProcessStepEntity` из
  `processStepService.firstActiveStep` (теперь record).
- `service/ProcessStepService`: `firstActiveStep` →
  `Optional<ProcessStepTracker>` (`.map(ProcessStepEntity::toDomain)`).
- `service/CompleteStepService`: `Optional<ProcessStepTracker>`;
  `target.stepId()/stepName()`; `task.toDto(false)` →
  `task.toDomain().withAcknoledged(false)`.

Тесты (unit):

- **Удалить** `domain/TaskDtoTest.java`, `domain/TaskStateDtoTest.java`
  (замещены ниже; проверено: только toDto/fromDto).
- **Новые** `jpa/TaskEntityTest`, `jpa/TaskStateEntityTest`,
  `jpa/ProcessStepEntityTest`: round-trip `fromDomain(x.toDomain())` — все
  поля доменной модели (Task — 7; TaskState — 6: id, taskId, stateId/state,
  startedAt, seq; Tracker — 7) + null→null + TaskState: `sourceEventId` не
  переносится в domain (явный ассерт) + Task.toDomain().acknoledged() == null.
- Обновить `TaskServiceTest`, `TaskEventServiceTest`,
  `CompleteStepServiceTest`, `ProcessStepServiceTest`: mock/asserter по
  `ProcessStepEntity` → `ProcessStepTracker`; `toDto` → `toDomain`.

Критерии готовности:

- [ ] в `model.jpa` нет ссылок на `model.domain.{Task,TaskState,ProcessStep}`
      кроме `toDomain()`/`fromDomain`/`Urgency`;
- [ ] в `model.service` entity-типы не проступают в публичных сигнатурах
      (FR-06);
- [ ] round-trip unit-тесты зелёные (AC-02);
- [ ] `mvn -B verify` зелёный.

## T-05. process-model ↔ process-common: переключение на common, удаление дублей

Зависимости: T-01..T-04. **Блокируется Q-ARCH-01** (см. вопросы).
Файлы (main):

- `process-model/pom.xml`: зависимость `net.tyt.process:process-common:${project.version}`.
- `exception/GlobalExceptionHandler`: `ApiError` → `common.api`; удалить
  `model/dto/ApiError.java` (пакет `dto` исчезает — AC-03).
- `kafka/TaskEventConsumer`: `CloudEvent`/`TaskEventPayload` →
  `common.event`; удалить `model/event/CloudEvent.java`,
  `model/event/TaskEventPayload.java` (пакет `event` исчезает).
- `client/ProcessEngineClient`, `service/CompleteStepService`:
  `EngineOutcome` → `common.engine`; удалить `model/client/EngineOutcome.java`.

Тесты (unit):

- **Удалить** `model/event/TaskEventPayloadTest.java` (покрыт common-тестом,
  T-01).
- Обновить импорты: `TaskEventConsumerTest`, `ProcessEngineClientTest`,
  `CompleteStepServiceTest`, `GlobalExceptionHandlerTest`, `TaskEventServiceTest`
  (где нужны).
- **IT (только при решении Q-ARCH-01 = A):** механическое обновление импортов
  в 3 файлах (зона тестировщика, явное указание):
  `TaskCompleteStepApiIT`, `TaskEventConsumerIT`, `ProcessStepStateIT` —
  `net.tyt.process.model.event.{CloudEvent,TaskEventPayload}` →
  `net.tyt.process.common.event.*`. **Ассерты/логика не меняются.**

Критерии готовности:

- [ ] в `process-model` нет классов `ApiError`/`CloudEvent`/`TaskEventPayload`/
      `EngineOutcome` (AC-04);
- [ ] grep по main: `net.tyt.process.model.event` / `model.dto` — 0 ссылок;
- [ ] `mvn -B verify` зелёный (при варианте A — включая IT-компиляцию).
Ожидаемые тесты: существующие; новые — нет (только round-trip из T-04 уже есть).

## T-06. process-engine ↔ process-common: переключение, удаление дублей

Зависимости: T-01 (логически независим от T-04/T-05, но выполняем после —
одна сборка).
Файлы (main):

- `process-engine/pom.xml`: зависимость `process-common`.
- Удалить: `engine/dto/ApiError.java`, `engine/event/CloudEvent.java`,
  `engine/event/TaskEventPayload.java` (пакет `event` остаётся — `TaskEvent`).
- `listener/TaskEventPublishingListener`, `listener/
  TaskEventPublishingTaskListener`, `listener/ProcessCompletionListener`:
  `new TaskEventPayload(..., event, ...)` → `new TaskEventPayload(...,
  event.name(), ...)` (ADR-004).
- `kafka/KafkaTaskEventPublisher`:
  `CloudEvent.of(event, payload, props)` →
  `CloudEvent.of(props.getKafka().getSource(),
  props.getKafka().getTypePrefix() + "." + event.typeSuffix(), payload)`.
- `exception/GlobalExceptionHandler`: `ApiError` → `common.api`.
- `service/TaskEventPublisher` (интерфейс): импорт `TaskEventPayload` → common.

Тесты (unit):

- `engine/event/CloudEventTest` → адаптировать под common-фабрику
  `of(source, type, payload)`; ассерты на type/subject/time/уникальность id
  сохранить (NFR-01).
- `engine/event/TaskEventPayloadTest` → common-типы; `TaskEvent.X` →
  `TaskEvent.X.name()`.
- `kafka/KafkaTaskEventPublisherTest`, listener-тесты,
  `controller/ProcessControllerTest` — импорты/ассерты (JSON — без изменений).

Критерии готовности:

- [ ] в `process-engine` нет классов `ApiError`/`CloudEvent`/
      `TaskEventPayload` (AC-04); grep: `net.tyt.process.engine.event`
      содержит только `TaskEvent`;
- [ ] `mvn -B verify` зелёный (весь reactor, unit + IT);
- [ ] IT engine без изменений (Java-импортов event/dto не имеют — проверено;
      JSON-ассерты NFR-01).

## Задачи тестировщика (TESTING round, не разработка)

- При необходимости (если Q-ARCH-01 ≠ A): механическое обновление импортов
  3 model-IT (T-05).
- Прогон `mvn -B verify`; проверка AC-01..05; JSON-ассерты IT не менять
  (AC-05/NFR-01). Дефекты — по регламенту.
