# TASK-014, 02-development round 1 — пофайловый перечень изменений

Все изменения — только импорты/имена/конверсии на границе; логики, сообщения,
JSON-форматы, `@Transactional`, JPA-маппинг (аннотации, колонки, таблицы) —
без изменений (NFR-01/NFR-02). Путь от корня репо.

## Root

| Файл | Изменение | Задача |
|---|---|---|
| `pom.xml` | `<modules>`: добавлен `process-common` первым | T-01 |

## process-common (новый модуль — 10 файлов)

| Файл | Изменение | Задача |
|---|---|---|
| `process-common/pom.xml` | Новый: parent `process-parent`, packaging jar; `jackson-annotations` (без версии — BOM root) + `spring-boot-starter-test` (test); без Spring Boot-плагина и Jib (ADR-001) | T-01 |
| `process-common/src/main/java/net/tyt/process/common/api/ApiError.java` | Новый: перенос из `model.dto.ApiError` (построчно, `FieldError`, `@JsonInclude(NON_NULL)`) | T-01 |
| `process-common/src/main/java/net/tyt/process/common/event/TaskEventPayload.java` | Новый: общий контракт Kafka `task-events`; `eventType` — `String` (ADR-004); 7-арг. record + обратно-совместимый 6-арг. конструктор | T-01 |
| `process-common/src/main/java/net/tyt/process/common/event/CloudEvent.java` | Новый: record CloudEvents 1.0 + общая фабрика `of(String source, String type, TaskEventPayload data)` (semантика бывшей `engine.event.CloudEvent.of`, ADR-002) | T-01 |
| `process-common/src/main/java/net/tyt/process/common/engine/EngineOutcome.java` | Новый: перенос из `model.client.EngineOutcome` (без изменений) | T-01 |
| `process-common/src/test/java/net/tyt/process/common/event/CloudEventTest.java` | Новый: 3 unit-теста фабрики (`specversion`, `type` pass-through, `subject` вкл. `key=null → ":null"`, `time`, `datacontenttype`, UUID-уникальность `id`) | T-01 |
| `process-common/src/test/java/net/tyt/process/common/event/TaskEventPayloadTest.java` | Новый: 2 unit-теста (6-арг. → `taskName()==null`; 7-арг. канонический) | T-01 |
| `process-common/src/test/java/net/tyt/process/common/api/ApiErrorTest.java` | Новый: 3 unit-теста (конструкторы, значения полей) | T-01 |

## process-model — main

| Файл | Изменение | Задача |
|---|---|---|
| `process-model/src/main/java/net/tyt/process/model/jpa/TaskEntity.java` | `git mv` из `domain/Task.java`; класс `TaskEntity`, JPA-маппинг без изменений; `toDto(boolean)/fromDto` → `toDomain()` (`acknoledged=null`) + `static fromDomain(Task)` (null→null; `acknoledged`/process-поля не переносятся); import `domain.Urgency` | T-02, T-04 |
| `process-model/src/main/java/net/tyt/process/model/jpa/TaskStateEntity.java` | `git mv` из `domain/TaskState.java`; `toDto/fromDto` → `toDomain()` (`taskId = task.getId()` без lazy; `sourceEventId` не переносится) + `static fromDomain(TaskState)` (task — detached c id) | T-02, T-04 |
| `process-model/src/main/java/net/tyt/process/model/jpa/ProcessStepEntity.java` | `git mv` из `domain/ProcessStep.java`; добавлены `toDomain()` → `ProcessStepTracker` + `static fromDomain(ProcessStepTracker)` (7 полей 1:1) | T-02, T-04 |
| `process-model/src/main/java/net/tyt/process/model/domain/Task.java` | `git mv` из `dto/Task.java`; package; убран self-import `Urgency`; новый метод `withAcknoledged(boolean)` (копия record) | T-03 |
| `process-model/src/main/java/net/tyt/process/model/domain/TaskState.java` | `git mv` из `dto/TaskState.java`; package | T-03 |
| `process-model/src/main/java/net/tyt/process/model/domain/ProcessStep.java` | `git mv` из `dto/ProcessStep.java`; package | T-03 |
| `process-model/src/main/java/net/tyt/process/model/domain/TaskPage.java` | `git mv` из `dto/TaskPage.java`; package | T-03 |
| `process-model/src/main/java/net/tyt/process/model/domain/TaskEntry.java` | `git mv` из `dto/TaskEntry.java`; package; javadoc `{@link dto.Task}` → `{@link Task}` | T-03 |
| `process-model/src/main/java/net/tyt/process/model/domain/TaskProcessLink.java` | `git mv` из `dto/TaskProcessLink.java`; package | T-03 |
| `process-model/src/main/java/net/tyt/process/model/domain/ProcessStepTracker.java` | Новый: record `(UUID id, String processInstanceId, String stepId, String stepName, int activeCount, Instant startedAt, Instant updatedAt)` + javadoc (соотнесение с `jpa.ProcessStepEntity`, ADR-003) | T-03 |
| `process-model/src/main/java/net/tyt/process/model/domain/Urgency.java` | Не изменялся (остался в `domain`, ADR-004/FR-07) | — |
| `process-model/src/main/java/net/tyt/process/model/repository/TaskRepository.java` | Типы `Task` → `TaskEntity` | T-02 |
| `process-model/src/main/java/net/tyt/process/model/repository/TaskStateRepository.java` | Тип `TaskStateEntity` + FQN в JPQL `findLatestByTaskIdIn` (ts/ts2) | T-02 |
| `process-model/src/main/java/net/tyt/process/model/repository/ProcessStepRepository.java` | Тип `ProcessStepEntity` + FQN в JPQL `incrementActiveCount`/`decrementActiveCount` | T-02 |
| `process-model/src/main/java/net/tyt/process/model/service/TaskService.java` | FQN `jpa.*Entity`; `toDto(…)` → `toDomain().withAcknoledged(…)` (createTask/getTask/associateProcess/listTasks); история — `TaskStateEntity::toDomain`; javadoc-конвенция импортов обновлена (§7.2) | T-02, T-03, T-04 |
| `process-model/src/main/java/net/tyt/process/model/service/TaskEventService.java` | FQN `jpa.*Entity`; `toDto` → `toDomain`; `transitionFor` — `ProcessStepTracker`, `step.stepId()/stepName()` | T-02, T-04 |
| `process-model/src/main/java/net/tyt/process/model/service/ProcessStepService.java` | `firstActiveStep` → `Optional<ProcessStepTracker>` (`.map(ProcessStepEntity::toDomain)`); импорт `domain.ProcessStepTracker` | T-02, T-04 |
| `process-model/src/main/java/net/tyt/process/model/service/CompleteStepService.java` | `ProcessStepEntity` → `ProcessStepTracker` (`target.stepId()/stepName()`); `task.toDto(false)` → `task.toDomain().withAcknoledged(false)`; `EngineOutcome` → `common.engine` | T-02, T-04, T-05 |
| `process-model/src/main/java/net/tyt/process/model/kafka/TaskEventConsumer.java` | `domain.Task` → `jpa.TaskEntity`; `model.event.*` → `common.event.*` | T-02, T-05 |
| `process-model/src/main/java/net/tyt/process/model/controller/TaskController.java` | Импорты `model.dto.*` → `model.domain.*` | T-03 |
| `process-model/src/main/java/net/tyt/process/model/client/ProcessEngineClient.java` | Import `common.engine.EngineOutcome` (ранее — тот же пакет) | T-05 |
| `process-model/src/main/java/net/tyt/process/model/client/EngineOutcome.java` | **Удалён** (перенесён в `process-common`, ADR-002) | T-05 |
| `process-model/src/main/java/net/tyt/process/model/exception/GlobalExceptionHandler.java` | `ApiError` → `common.api` | T-05 |
| `process-model/pom.xml` | Зависимость `net.tyt.process:process-common:${project.version}` | T-05 |
| `process-model/src/main/java/net/tyt/process/model/dto/ApiError.java` | **Удалён** (перенесён в `process-common`; пакет `dto` исчезает — AC-03) | T-05 |
| `process-model/src/main/java/net/tyt/process/model/dto/Task.java`, `dto/TaskState.java`, `dto/TaskEntry.java`, `dto/TaskPage.java`, `dto/TaskProcessLink.java`, `dto/ProcessStep.java` | **Удалены** (перенесены в `domain` пакетными `git mv`) | T-03 |
| `process-model/src/main/java/net/tyt/process/model/event/CloudEvent.java`, `event/TaskEventPayload.java` | **Удалены** (перенесены в `process-common`; пакет `event` исчезает) | T-05 |

## process-model — test (unit + IT)

| Файл | Изменение | Задача |
|---|---|---|
| `process-model/src/test/java/net/tyt/process/model/jpa/TaskEntityTest.java` | Новый: 7 unit-тестов — `toDomain()` (все поля, `acknoledged()==null`, null-process-поля), `withAcknoledged` (копия, исходный record не мутируется), round-trip (AC-02), null→null, `fromDomain` игнорирует `acknoledged`/process-поля | T-04 |
| `process-model/src/test/java/net/tyt/process/model/jpa/TaskStateEntityTest.java` | Новый: 9 unit-тестов — `toDomain()` (все поля, `state = ProcessStep{stateId,state}`, system-`initial`, null-stateId), `sourceEventId` не переносится (явный ассерт + round-trip), round-trip (AC-02), null→null, detached-task c id, `taskId` без lazy-инициализации | T-04 |
| `process-model/src/test/java/net/tyt/process/model/jpa/ProcessStepEntityTest.java` | Новый: 5 unit-тестов — `toDomain()` (7 полей, null-`stepName`), round-trip (AC-02), null→null, зеркальный `fromDomain` | T-04 |
| `process-model/src/test/java/net/tyt/process/model/domain/TaskDtoTest.java` | **Удалён** (замещён `jpa/TaskEntityTest`) | T-04 |
| `process-model/src/test/java/net/tyt/process/model/domain/TaskStateDtoTest.java` | **Удалён** (замещён `jpa/TaskStateEntityTest`) | T-04 |
| `process-model/src/test/java/net/tyt/process/model/service/TaskServiceTest.java` | FQN `jpa.*Entity`; `TaskEntity.fromDto(` → `fromDomain(`; ассерты `toDto` → `toDomain().withAcknoledged` | T-02, T-04 |
| `process-model/src/test/java/net/tyt/process/model/service/TaskEventServiceTest.java` | FQN `jpa.*Entity`; хелпер `step()` — mock-сущность → реальный `ProcessStepTracker`; `fromDto` → `fromDomain`; `toDto` → `toDomain` | T-02, T-04 |
| `process-model/src/test/java/net/tyt/process/model/service/ProcessStepServiceTest.java` | `ProcessStepEntity` → `ProcessStepEntity`/`ProcessStepTracker`; `firstActiveStepDelegatesToRepository` → `firstActiveStepDelegatesToRepositoryAndMapsToDomain` (реальная сущность, сервис возвращает `ProcessStepTracker`) | T-02, T-04 |
| `process-model/src/test/java/net/tyt/process/model/service/CompleteStepServiceTest.java` | `step()`/`noName` — mock-сущности → реальные `ProcessStepTracker`; `fromDto` → `fromDomain` | T-02, T-04 |
| `process-model/src/test/java/net/tyt/process/model/kafka/TaskEventConsumerTest.java` | `domain.Task` → `jpa.TaskEntity` (import + FQN); FQN `model.event.CloudEvent` → `common.event.CloudEvent`; `fromDto` → `fromDomain` | T-02, T-05 |
| `process-model/src/test/java/net/tyt/process/model/client/ProcessEngineClientTest.java` | Import `common.engine.EngineOutcome` (ранее — тот же пакет) | T-05 |
| `process-model/src/test/java/net/tyt/process/model/controller/TaskControllerTest.java` | Импорты `model.dto.*` → `model.domain.*` | T-03 |
| `process-model/src/test/java/net/tyt/process/model/exception/GlobalExceptionHandlerTest.java` | `ApiError` → `common.api` | T-05 |
| `process-model/src/test/java/net/tyt/process/model/event/TaskEventPayloadTest.java` | **Удалён** (покрыт `process-common`-тестом, T-01) | T-05 |
| `process-model/src/test/java/net/tyt/process/model/TaskCompleteStepApiIT.java` | **Только импорты** (DEC-005): `model.event.{CloudEvent,TaskEventPayload}` → `common.event.*` (2 строки); ассерты/JSON не тронуты | T-05 |
| `process-model/src/test/java/net/tyt/process/model/TaskEventConsumerIT.java` | **Только импорты** (DEC-005): то же (2 строки) | T-05 |
| `process-model/src/test/java/net/tyt/process/model/ProcessStepStateIT.java` | **Только импорты** (DEC-005): то же (2 строки) | T-05 |

## process-engine — main

| Файл | Изменение | Задача |
|---|---|---|
| `process-engine/pom.xml` | Зависимость `net.tyt.process:process-common:${project.version}` | T-06 |
| `process-engine/src/main/java/net/tyt/process/engine/kafka/KafkaTaskEventPublisher.java` | `CloudEvent.of(event, payload, props)` → `CloudEvent.of(props.getKafka().getSource(), props.getKafka().getTypePrefix() + "." + event.typeSuffix(), payload)`; импорты → `common.event` | T-06 |
| `process-engine/src/main/java/net/tyt/process/engine/listener/TaskEventPublishingListener.java` | `new TaskEventPayload(…, event, …)` → `event.name()`; импорт → `common.event` | T-06 |
| `process-engine/src/main/java/net/tyt/process/engine/listener/TaskEventPublishingTaskListener.java` | `event.name()`; импорт → `common.event` | T-06 |
| `process-engine/src/main/java/net/tyt/process/engine/listener/ProcessCompletionListener.java` | `TaskEvent.PROCESS_COMPLETED` → `.name()`; импорт → `common.event` | T-06 |
| `process-engine/src/main/java/net/tyt/process/engine/service/TaskEventPublisher.java` | Импорт `TaskEventPayload` → `common.event` | T-06 |
| `process-engine/src/main/java/net/tyt/process/engine/exception/GlobalExceptionHandler.java` | `ApiError` → `common.api` | T-06 |
| `process-engine/src/main/java/net/tyt/process/engine/dto/ApiError.java` | **Удалён** (перенесён в `process-common`) | T-06 |
| `process-engine/src/main/java/net/tyt/process/engine/event/CloudEvent.java` | **Удалён** (перенесён в `process-common`) | T-06 |
| `process-engine/src/main/java/net/tyt/process/engine/event/TaskEventPayload.java` | **Удалён** (перенесён в `process-common`) | T-06 |
| `process-engine/src/main/java/net/tyt/process/engine/event/TaskEvent.java` | Не изменялся (остался в `engine.event` — движковой enum) | T-06 |

## process-engine — test

| Файл | Изменение | Задача |
|---|---|---|
| `process-engine/src/test/java/net/tyt/process/engine/event/CloudEventTest.java` | Переписан под common-фабрику `of(source, type, payload)` (7 тестов): тип строится как в `KafkaTaskEventPublisher` (`typePrefix + "." + typeSuffix()`); ассерты `type`/`subject`/`time`/`source`/`datacontenttype`/UUID-уникальность `id`/`typePrefix` из `EngineProperties` сохранены (NFR-01) | T-06 |
| `process-engine/src/test/java/net/tyt/process/engine/event/TaskEventPayloadTest.java` | Импорт `common.event.TaskEventPayload`; `TaskEvent.X` → `TaskEvent.X.name()` | T-06 |
| `process-engine/src/test/java/net/tyt/process/engine/kafka/KafkaTaskEventPublisherTest.java` | Пейлоады: `TaskEvent.X` → `TaskEvent.X.name()`; ассерты `parsed.data().eventType()` → `.name()`; JSON-ассерты без изменений | T-06 |
| `process-engine/src/test/java/net/tyt/process/engine/listener/TaskEventPublishingListenerTest.java` | Ассерты `payload.eventType()` → `TaskEvent.X.name()` (eventCaptor-ассерты на enum — без изменений) | T-06 |
| `process-engine/src/test/java/net/tyt/process/engine/listener/TaskEventPublishingTaskListenerTest.java` | То же | T-06 |
| `process-engine/src/test/java/net/tyt/process/engine/listener/ProcessCompletionListenerTest.java` | То же | T-06 |

## Не затрагивано (проверено)

- `process-ui/**`, `process-gateway/**` — 0 изменений (git status; NFR-05).
- Остальные 4 model-IT (`TaskApiIT`, `TaskListIT`, `PersistenceIT`, `TaskProcessLinkIT`) — без изменений.
- Все engine-IT — без изменений (Java-импортов `event`/`dto` не имели).
- Внешние REST/Kafka API, JSON-форматы, схема БД (таблицы/колонки/аннотации) — без изменений (NFR-01/02).
- `TODO.md` — изменение предшествовало раунду, не трогалось (зона менеджера).
