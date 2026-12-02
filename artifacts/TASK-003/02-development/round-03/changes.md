# Изменения — TASK-003, round-03 (ГИБРИД, ревизия 6, DEC-018)

- Роль: developer
- Шаг: 02-development, round 03
- Дата: 2026-12-02

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `process-engine/src/main/java/net/tyt/process/engine/event/TaskEvent.java` | Enum расширен с 2 до **4** значений: добавлены `TASK_CREATED("task-created")`, `TASK_COMPLETED("task-completed")`; `typeSuffix()` возвращает `started/completed/task-created/task-completed`; Javadoc обновлён под двухуровневую (node/task) модель | Реализация расширенного списка событий (DEC-018); префикс `type` (`net.tyt.process.task`) без изменений (DEC-014), суффиксы — по design §9.2 | T-03 |
| `process-engine/src/main/java/net/tyt/process/engine/event/TaskEventPayload.java` | Обновлён Javadoc: **двухуровневая семантика `taskId`** — node-уровень (STARTED/COMPLETED): `null`; task-уровень (TASK_CREATED/TASK_COMPLETED): **не-null**; `eventType` — 4 значения | Пересмотр DEC-012 (DEC-018): гарантия не-null `taskId` перенесена с узлового события на ресурсное; контракт (record) не меняется | T-03 |
| `process-engine/src/main/java/net/tyt/process/engine/event/CloudEvent.java` | Комментарий к `type`/`of(...)` обновлён на 4 суффикса (`started/completed/task-created/task-completed`); код без изменений (`typePrefix + "." + event.typeSuffix()` уже динамический) | Косметика; динамический сбор `type` уже покрывает 4 типа | T-03 |
| `process-engine/src/main/java/net/tyt/process/engine/listener/TaskEventPublishingListener.java` | **Node-уровень:** удалён `TaskService` (поле, конструктор, импорты, метод `resolveTaskId`); `taskId` — всегда `null` (и в STARTED, и в COMPLETED); конструктор теперь только `TaskEventPublisher`; Javadoc переписан под гибрид | Исправление Q-DEV-02/DEC-018: на node-уровне не-null `taskId` недоступен (задача создаётся ПОСЛЕ старта узла; для service-узла нет вовсе), поэтому node-событие описывает переход узла и несёт `taskId=null`; `TaskService` больше не используется | T-04 |
| `process-engine/src/main/java/net/tyt/process/engine/listener/TaskEventPublishingTaskListener.java` | **НОВЫЙ** `@Component("taskEventPublishingTaskListener") implements TaskListener`: `create`→`TASK_CREATED`, `complete`→`TASK_COMPLETED`, прочее — без публикации; `taskId = delegateTask.getId()` — не-null; DI через конструктор | Task-уровень гибрида (DEC-018): даёт корректный не-null `taskId` для user-задач (ресурс `Task` существует в момент `create`/`complete`) | T-04 |
| `process-engine/src/main/java/net/tyt/process/engine/service/TaskEventPublisher.java` | Javadoc обновлён: потребители — оба слушателя (node + task); контракт `publish(TaskEvent, TaskEventPayload)` **не меняется** | Отражает гибрид; контракт остаётся строгим (DEC-018, design §10) | T-04 |
| `process-engine/src/main/resources/bpmn/sample-process.bpmn` | Добавлены **два `camunda:taskListener`** (`create`/`complete`) с `delegateExpression="${taskEventPublishingTaskListener}"` на `userTask sampleTask` (существующие 2 `camunda:executionListener` сохраняются) | Гибрид в BPMN (design §5, DEC-018): node-уровень (executionListener) + task-уровень (taskListener) | T-04 |
| `process-engine/src/main/java/net/tyt/process/engine/kafka/KafkaTaskEventPublisher.java` | **Без изменений** (структурно); `type` строится динамически через `event.typeSuffix()` → уже покрывает 4 типа; `JacksonException` → `IllegalStateException` (DEC-016) | T-05 — без структурных изменений по rev 6 | T-05 |
| `process-engine/src/test/java/net/tyt/process/engine/event/CloudEventTest.java` | Добавлены тесты `TASK_CREATED`/`TASK_COMPLETED` (type `...task-created`/`...task-completed`, eventType, taskId не-null) и `allFourEventTypesProduceDistinctCloudEventsTypes`; `completedEventUsesCompletedTypeSuffix` переосмыслен (taskId=null — node) | Converage AC-05 по всем **4 типам** (design §12.1, rev 6) | T-06 |
| `process-engine/src/test/java/net/tyt/process/engine/listener/TaskEventPublishingListenerTest.java` | Удалены `TaskService`/`TaskQuery`/`stubTaskQuery`; тесты переписаны: **`taskId = null`** в STARTED и COMPLETED; удалён тест `completedWhenTaskStillPresentResolvesTaskId` (не применим — taskId всегда null); добавлен `endEventPublishesCompletedWithNullTaskId` | Node-уровень несёт только `null` (rev 6); соответствие design §12.1 | T-06 |
| `process-engine/src/test/java/net/tyt/process/engine/listener/TaskEventPublishingTaskListenerTest.java` | **НОВЫЙ** — mock `DelegateTask`: `create`→`TASK_CREATED`, `complete`→`TASK_COMPLETED`, прочее (DELETE) — без публикации; `taskId = delegateTask.getId()` — не-null; payload содержит pi/taskDefinitionKey | unit-тест task-уровня (design §12.1, rev 6) | T-06 |
| `process-engine/src/test/java/net/tyt/process/engine/kafka/KafkaTaskEventPublisherTest.java` | Добавлены тесты `publishTaskCreatedSendsTaskCreatedTypeWithNonNullTaskId` / `publishTaskCompletedSendsTaskCompletedTypeWithNonNullTaskId`; добавлена константа `TASK_ID` | Проверка сериализации task-событий (4-событийная модель) | T-06 |

## Не затронуто (осознанно)

- `ProcessStartApiIT` / `ProcessLifecycleEventsIT` (`*IT.java`) — **зона тестировщика**;
  НЕ правились. (См. self-check: `ProcessLifecycleEventsIT` устарел под старую
  2-событийную модель и будет переписан тестировщиком в TESTING.)
- `src/test/resources/it/**` — зона тестировщика, не затронуто.
- `pom.xml`, корневой `pom.xml`, `artifacts/00-intake/**`, `artifacts/01-architecture/**` —
  не затронуты.
