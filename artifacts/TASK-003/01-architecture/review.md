# Review реализации

- TASK: TASK-003
- Раунд: 03
- Проверено: `00-intake/requirements.md` (FR-01..06, NFR-01..06, AC-01..06),
  `00-intake/decisions.md` (DEC-001..018), `01-architecture/design.md` (**ревизия 6** —
  §5, §9.1, §9.1.1, §9.2, §10, §12.1, §12.2), `01-architecture/adr/ADR-002.md`
  (гибрид, DEC-018), `01-architecture/tasks.md` (rev 6), `01-architecture/step.json`
  (rev 6, APPROVED_BY_USER), `01-architecture/approval.md` (rev 6),
  `02-development/round-03/plan.md`, `changes.md`, `self-check.md`,
  `questions-to-manager.md`, `step.json` (READY_FOR_REVIEW) и исходники:
  `event/TaskEvent.java`, `event/TaskEventPayload.java`, `event/CloudEvent.java`,
  `listener/TaskEventPublishingListener.java`, `listener/TaskEventPublishingTaskListener.java`,
  `service/TaskEventPublisher.java`, `kafka/KafkaTaskEventPublisher.java`,
  `resources/bpmn/sample-process.bpmn`, тесты `CloudEventTest`,
  `TaskEventPublishingListenerTest`, `TaskEventPublishingTaskListenerTest`,
  `KafkaTaskEventPublisherTest`.
- Вердикт: **APPROVED**

## Соответствие дизайну (ревизия 6, DEC-018 — гибрид)

- [x] **TaskEvent** — enum `{STARTED, COMPLETED, TASK_CREATED, TASK_COMPLETED}`,
  `typeSuffix()` = `started/completed/task-created/task-completed`
  (`TaskEvent.java:29-38,52-54`) — соответствует §9.2/§12.1.
- [x] **node-слушатель** (`TaskEventPublishingListener`) — `@Component("taskEventPublishingListener")`
  `implements ExecutionListener`; `start→STARTED`, `end→COMPLETED`, прочее — без
  публикации; `taskId = null` всегда; `TaskService`/`resolveTaskId` **удалены**
  (поле/конструктор/импорты/метод), DI только `TaskEventPublisher`
  (`listener/TaskEventPublishingListener.java:30-58`) — соответствует §10/§12.1.
- [x] **task-слушатель** (`TaskEventPublishingTaskListener`) —
  `@Component("taskEventPublishingTaskListener")` `implements TaskListener`;
  `create→TASK_CREATED`, `complete→TASK_COMPLETED`, прочее (DELETE) — без публикации;
  `taskId = delegateTask.getId()` — не-null; DI конструктором
  (`listener/TaskEventPublishingTaskListener.java:33-61`) — соответствует §10/§12.1.
- [x] **BPMN** — userTask `sampleTask`: два `camunda:executionListener`
  (`start`/`end`, `delegateExpression="${taskEventPublishingListener}"`) и два
  `camunda:taskListener` (`create`/`complete`,
  `delegateExpression="${taskEventPublishingTaskListener}"`);
  `camunda:historyTimeToLive="30"` сохранён
  (`resources/bpmn/sample-process.bpmn:7,13-18`) — соответствует §5. (Лишний
  `xmlns:xsi` — допустимая неймспейс-декларация, на контракт не влияет.)
- [x] **CloudEvent.of** — `specversion="1.0"`, `id`=UUID, `source` из props,
  `type = typePrefix + "." + event.typeSuffix()` —
  `net.tyt.process.task.started|completed|task-created|task-completed`,
  `subject = processInstanceId:taskDefinitionKey`, `datacontenttype=application/json`,
  `time=data.timestamp`, `data`=payload
  (`event/CloudEvent.java:44-54`) — соответствует §9.2.
- [x] **Контракт публикации** — `TaskEventPublisher.publish(TaskEvent, TaskEventPayload)`
  не изменён; `KafkaTaskEventPublisher` строит `type` динамически через
  `event.typeSuffix()`, отправляет в топик с ключом `processInstanceId`,
  ловит `tools.jackson.core.JacksonException` → `IllegalStateException` (DEC-016)
  (`kafka/KafkaTaskEventPublisher.java:41-50`) — соответствует §8/§10.
- [x] **taskId-семантика** — node (`STARTED`/`COMPLETED`): `null`;
  task (`TASK_CREATED`/`TASK_COMPLETED`): **не-null** — закреплена в
  `TaskEventPayload` Javadoc, слушателей и unit-тестах (пересмотр DEC-012/DEC-018).
- [x] **Q-ARCH-08** — реализован принятый по умолчанию суффикс
  `.task-created`/`.task-completed` (eventType `TASK_CREATED`/`TASK_COMPLETED`),
  как в design §9.2/ADR-002.

## Проверка критериев приёмки (AC-01..AC-06)

| AC | Статус (round-03) | Подтверждение |
|---|---|---|
| AC-01 | ⏳ часть (не дефект разработчика) | `./mvnw -B verify` зелёный во всех модулях, кроме `process-engine`, где failsafe падает **только** по устаревшему `ProcessLifecycleEventsIT` (зона тестировщика). Финальный зелёный verify — после обновления IT в TESTING. |
| AC-02 | ✅ | `EngineApplicationTests.contextLoads` — контекст стартует, движок `taskEngine` создан через `ProcessEngineConfig` (standalone), `sampleProcess` задеплоен. |
| AC-03 | ✅ (unit-уровень) | `TaskEventPublishingListenerTest` (STARTED) + `TaskEventPublishingTaskListenerTest` (TASK_CREATED). Полное подтверждение событий в Kafka — IT тестировщика. |
| AC-04 | ✅ (unit-уровень) | `TaskEventPublishingListenerTest` (COMPLETED) + `TaskEventPublishingTaskListenerTest` (TASK_COMPLETED). Полное подтверждение в Kafka — IT тестировщика. |
| AC-05 | ✅ (unit-уровень) | `CloudEventTest` (4 типа + taskId-семантика), `KafkaTaskEventPublisherTest` (4 типа), слушатели (node null / task не-null). Полное подтверждение контракта в Kafka (4 события) — IT тестировщика. |
| AC-06 | ✅ (контракт; часть подтверждена IT) | `ProcessControllerTest` (202 + processInstanceId, 400, 404) + `ProcessStartApiIT` (3/3 PASS). |

## Нарушения

Отсутствуют. Реализация round-03 полностью соответствует design.md (ревизия 6),
ADR-002 (пересмотрен на гибрид) и tasks.md (rev 6); необоснованных отклонений от
контракта CloudEvents/модели данных нет; скрытых обходов безопасности/транзакционности
не выявлено; `*IT.java`/`resources/it/**`/`pom.xml`/`artifacts/01-architecture` не
изменялись (зоны соблюдены).

## Замечания без блокировки

1. **MINOR (для тестировщика, НЕ дефект разработчика).** `ProcessLifecycleEventsIT`
   (`process-engine/src/test/java/.../it/ProcessLifecycleEventsIT.java`) **устарел**
   под старую двухсобытийную модель: ожидает ровно **2** события (`started`+`completed`)
   и `taskId` **не-null в STARTED** (строки 46-49, 126, 147-148), тогда как заданное
   поведение (design §12.2, DEC-018) — **4** события в порядке
   `STARTED → TASK_CREATED → TASK_COMPLETED → COMPLETED` и `taskId`:
   node — `null`, task — не-null. Из-за этого корневой/модульный `verify` падает на
   failsafe. **IT-файл правится тестировщиком в TESTING** под 4-событийный контракт
   design §12.2 (зона тестировщика; разработчик его не трогал). Это не дефект
   реализации и не отклонение от дизайна.
2. **MINOR (наблюдение, фиксация не требуется).** `CloudEventTest.startedEventProducesExpectedCloudEvent`
   (`CloudEventTest.java:55`) проверяет `data.taskId` = не-null для `STARTED`
   (передаёт `TASK_ID` в payload). Это корректная проверка **чистой обёртки**
   `CloudEvent.of(...)` (она пасс-грезит payload как есть, семантику `taskId`
   диктуют слушатели) и не является нарушением AC-05: node-семантика `taskId=null`
   проверяется в `TaskEventPublishingListenerTest` и в IT. Для единообразия можно
   заменить на `null` в этом тесте — optional, не блокирует.

## Вывод

Реализация гибридного механизма (revision 6, DEC-018) соответствует дизайну и
ADR; unit-тесты (surefire 27/27 PASS) подтверждают AC-02/AC-03/AC-04/AC-05 на
unit-уровне; контракт CloudEvents (4 события, двухуровневая семантика `taskId`)
реализован верно. Единственный блокер сборки — устаревший `ProcessLifecycleEventsIT`
(зона тестировщика), который актуализируется в TESTING и не относится к качеству
реализации. **Вердикт: APPROVED.** Переход к TESTING; тестировщик обновляет
`ProcessLifecycleEventsIT` под 4-событийный контракт design §12.2.
