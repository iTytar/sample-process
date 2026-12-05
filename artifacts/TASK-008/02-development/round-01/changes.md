# Changes: TASK-008 — 02-development, round-01 (backend)

Реализация по `01-architecture/design.md` (ревизия 1) и ADR-001..006, задачи
`T-01`..`T-10` (backend-зона). `process-gateway` — без изменений (NFR-05, design §3.4).

## process-engine

| Файл | Изменение | Зачем | Задача |
|---|---|---|---|
| `src/main/java/.../dto/StartProcessRequest.java` | **новый** record `{ UUID taskId }` | опц. тело запуска с id задачи (ADR-001) | T-01 |
| `src/main/java/.../controller/ProcessController.java` | `start` принимает `@RequestBody(required=false) StartProcessRequest`; передаёт `taskId` в сервис | расширение запуска, обратная совместимость (без тела = null) | T-01 |
| `src/main/java/.../service/ProcessService.java` | `startProcess(String, UUID)`: при `taskId != null` → `startProcessInstanceByKey(key, businessKey, {taskId})`; иначе прежний вызов | businessKey+переменная = id задачи (DEC-002); обратная совместимость | T-02 |
| `src/main/java/.../event/TaskEventPayload.java` | добавлено поле `String businessKey` | идентификатор доменной задачи в каждом событии (ADR-002) | T-03 |
| `src/main/java/.../event/TaskEvent.java` | добавлено значение `PROCESS_COMPLETED("process-completed")` | фиксация завершения процесса (ADR-003, DEC-006) | T-04 |
| `src/main/java/.../listener/TaskEventPublishingListener.java` | `businessKey = (String) execution.getVariable("taskId")` | источник бизнес-ключа на node-уровне (ADR-002) | T-03 |
| `src/main/java/.../listener/TaskEventPublishingTaskListener.java` | `businessKey = (String) delegateTask.getVariable("taskId")` | источник бизнес-ключа на task-уровне (ADR-002) | T-03 |
| `src/main/java/.../listener/ProcessCompletionListener.java` | **новый** process-level `end` → `PROCESS_COMPLETED` (taskId/taskDefinitionKey = null, businessKey из переменной) | событие завершения процесса (ADR-003) | T-04 |
| `src/main/java/.../exception/GlobalExceptionHandler.java` | добавлен `@ExceptionHandler(HttpMessageNotReadableException)` → 400 | невалидный `taskId` → 400 (ADR-001, AC-06) | T-01 |
| `src/main/resources/bpmn/sample-process.bpmn` | на `<process>` добавлен `camunda:executionListener event="end" delegateExpression="${processCompletionListener}"` | привязка process-end к слушателю (ADR-003) | T-04 |

## process-engine — unit-тесты (зона разработчика)

| Файл | Изменение |
|---|---|
| `test/.../controller/ProcessControllerTest.java` | `start` → 2-арг.; добавлены: `startWithTaskIdBodyPassesTaskIdToService` (тело → taskId), `startWithInvalidTaskIdBodyReturns400` |
| `test/.../service/ProcessServiceTest.java` | `startProcess` → 2-арг.; добавлены: `startProcessWithTaskIdUsesBusinessKeyAndVariable` (businessKey+переменная), `startProcessWithoutTaskIdUsesLegacyCall` |
| `test/.../event/CloudEventTest.java` | конструкторы `TaskEventPayload` с `businessKey` |
| `test/.../kafka/KafkaTaskEventPublisherTest.java` | конструкторы `TaskEventPayload` с `businessKey` |
| `test/.../listener/TaskEventPublishingListenerTest.java` | stub `getVariable("taskId")`; проверка `businessKey`; добавлен тест `businessKey=null` при отсутствии переменной |
| `test/.../listener/TaskEventPublishingTaskListenerTest.java` | stub `getVariable("taskId")`; проверка `businessKey`; добавлен тест `businessKey=null` при отсутствии переменной |
| `test/.../listener/ProcessCompletionListenerTest.java` | **новый**: `end` → `PROCESS_COMPLETED` с businessKey; `businessKey=null`; прочие события — без публикации |

## process-model

| Файл | Изменение | Зачем | Задача |
|---|---|---|---|
| `pom.xml` | добавлены `spring-boot-starter-kafka`, `spring-kafka-test` (test) | Kafka-потребитель (ADR-004); @EmbeddedKafka для IT (зона тестировщика) | T-07 |
| `src/main/resources/application.yml` | блок `spring.kafka.consumer.*`, `spring.kafka.listener.ack-mode: manual_immediate`, `process-model.kafka.topic` | конфигурация потребителя, ручной ack (ADR-004) | T-07 |
| `TaskProperties.java` | добавлены `task.eventStateMapping` (Map, дефолт `{}`) и `kafka.topic` | маппинг «событие→состояние» (ADR-005); топик (ADR-004) | T-07, T-09 |
| `src/main/java/.../event/CloudEvent.java` | **новый** record — зеркало контракта движка | десериализация structured-CloudEvents (ADR-004) | T-06 |
| `src/main/java/.../event/TaskEventPayload.java` | **новый** record — зеркало `data` (в т.ч. `businessKey`) | корреляция по businessKey (ADR-002/004) | T-06 |
| `src/main/java/.../domain/TaskState.java` | добавлено поле `sourceEventId` (nullable), 5-арг. конструктор, геттер; в DTO не выводится | дедупликация по id события (ADR-004), контракт DTO без изменений (NFR-05) | T-09 |
| `src/main/java/.../repository/TaskStateRepository.java` | `existsByTaskIdAndSourceEventId(...)` | идемпотентная дедупликация (ADR-004) | T-09 |
| `src/main/java/.../service/TaskEventService.java` | **новый** `applyProcessEvent(taskId, eventType, eventId)`: маппинг (default=eventType), дедупликация, `seq=max+1` | запись состояния из события (ADR-004/005, DEC-001/003) | T-09 |
| `src/main/java/.../kafka/TaskEventConsumer.java` | **новый** `@KafkaListener` на `process-model.kafka.topic`: парсинг, корреляция по businessKey, ручной ack, пропуск при пустом businessKey/не-UUID/нет задачи/пустом eventType, fail-fast при parse-ошибке | подписка на события движка (ADR-004) | T-08 |

## process-model — unit-тесты (зона разработчика)

| Файл | Изменение |
|---|---|
| `test/.../service/TaskEventServiceTest.java` | **новый**: default=eventType, конфигурируемый маппинг, дедупликация (1 запись), `seq=max+1`, старт от 1, 404 при отсутствии задачи |
| `test/.../kafka/TaskEventConsumerTest.java` | **новый**: применение по businessKey; пропуск+ack при пустом businessKey/не-UUID/пустом eventType/нет задачи; fail-fast при parse-ошибке; round-trip `CloudEvent` |
| `test/.../domain/TaskStateDtoTest.java` | добавлены: `toDtoDoesNotExposeSourceEventId` (контракт без изменений), `fromDtoYieldsNullSourceEventId` |

## process-gateway

Без изменений (NFR-05, design §3.4).
