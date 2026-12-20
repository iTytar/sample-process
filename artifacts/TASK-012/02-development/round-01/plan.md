# Plan: TASK-012, 02-development (backend), round-01

- Роль: developer
- Шаг: DEVELOPMENT, round-01
- Входы: `00-intake/requirements.md` (FR-01..07, NFR-01..05, AC-01..07),
  `01-architecture/design.md` (рев. 2), ADR-001..005 (рев. 2), `01-architecture/tasks.md`
  (T-01..T-05 — backend-скоуп разработчика)
- Фронтенд-скоуп (T-06) — не исполняется (роль frontend); IT (T-07/T-08) — не
  исполняются (роль тестировщик; `*IT.java`/`src/test/resources/it/**` не трогаются)

## Задачи и порядок

| # | Задача (tasks.md) | Что сделано | Порядок |
|---|---|---|---|
| 1 | **T-01** — `service/StepNormalizationService` | Новый сервис: serviceTask→userTask (id, name, documentation; in/out SequenceFlow; boundary `attachedToRef`; camunda-реализации/extension-элементы не переносятся); модель без serviceTask → исходные байты без пересериализации; parse-ошибка → `InvalidBpmnException`. Unit: `StepNormalizationServiceTest` (9 тестов по списку T-01) | 1 |
| 2 | **T-02** — нормализация обоих путей деплоя + демо | Хук в `ProcessService.deployProcess` (после `validateFile`, до `createDeployment`); хук в `config/EngineDeployer` (classpath-ресурс → normalize → `addInputStream("sample-process.bpmn", ...)`, `enableDuplicateFiltering` сохранён); **удалён** `delegate/SampleAutoCompleteDelegate` (main); `resources/bpmn/sample-process.bpmn` — удаление `camunda:delegateExpression` у `sampleTask` (узел остаётся serviceTask; process-level `${processCompletionListener}` без изменений); новый test-scope `delegate/NoOpTestDelegate`; обновлён `ProcessServiceTest` (+3 тест нормализации), новый `EngineDeployerTest` (2) | 2 (зависит от T-01) |
| 3 | **T-03** — `StepCompletionService` + DTO + exceptions + handler | Новый сервис (корреляция по `taskDefinitionKey = step.id`, первый по id задачи, мягкая сверка name → WARN); `dto/ProcessStep`, `dto/CompleteStepRequest`; `exception/ProcessInstanceNotFoundException`, `exception/ActiveStepNotFoundException`; `GlobalExceptionHandler` +2×404 + `MethodArgumentNotValidException`→400 (`ApiError.fields`). Unit: `StepCompletionServiceTest` (11 тестов по списку T-03) | 3 (параллельно с T-01/02) |
| 4 | **T-04** — REST-эндпоинт | `ProcessController`: `POST /{processInstanceId}/steps/complete` → `@Valid @RequestBody CompleteStepRequest` → сервис → 204. Расширен `ProcessControllerTest` (+7 тестов по таблице §5.1: 204/400×3/404×2) | 4 (зависит от T-03) |
| 5 | **T-05** — Kafka-консьюмер + конфиг | `dto/CompleteStepCommand`; `kafka/StepCompletionConsumer` (`@KafkaListener` topics `${process-engine.kafka.input-topic}`, groupId `${spring.kafka.consumer.group-id}`, `Acknowledgment`; ack-семантика ADR-003 рев. 2); `EngineProperties.Kafka.inputTopic` (default `step-completions`); `application.yml` (+`spring.kafka.consumer.*`, `listener.ack-mode: manual_immediate`, `process-engine.kafka.input-topic`). `pom.xml` — **без изменений** (NFR-02). Unit: `StepCompletionConsumerTest` (11 тестов по списку T-05) | 5 (зависит от T-03) |

## Затрагиваемые файлы

- **Новые (main, 8):** `service/StepNormalizationService`, `service/StepCompletionService`,
  `kafka/StepCompletionConsumer`, `dto/ProcessStep`, `dto/CompleteStepRequest`,
  `dto/CompleteStepCommand`, `exception/ProcessInstanceNotFoundException`,
  `exception/ActiveStepNotFoundException`
- **Изменённые (main, 6):** `service/ProcessService`, `config/EngineDeployer`,
  `controller/ProcessController`, `exception/GlobalExceptionHandler`, `EngineProperties`,
  `resources/application.yml`, `resources/bpmn/sample-process.bpmn` (7)
- **Удалённые (main, 1):** `delegate/SampleAutoCompleteDelegate`
- **Новые (test, 6):** `service/StepNormalizationServiceTest`,
  `service/StepCompletionServiceTest`, `kafka/StepCompletionConsumerTest`,
  `config/EngineDeployerTest`, `delegate/NoOpTestDelegate`
- **Изменённые (test, 2):** `service/ProcessServiceTest`, `controller/ProcessControllerTest`
- **Не трогаются:** `*IT.java`, `src/test/resources/it/**`, `process-model/**`,
  `process-gateway/**`, `process-engine/pom.xml` (NFR-02/03)

## Проверка

- `./mvnw -B -pl process-engine -am test` — unit-тесты (surefire, без IT)
- `./mvnw -B -pl process-engine -am compile`
- grep: `SampleAutoCompleteDelegate` в `process-engine/src/main/**` — 0 вхождений
