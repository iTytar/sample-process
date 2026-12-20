# Changes: TASK-013, DEVELOPMENT round-03 (DELIVERY_REWORK, DEC-011, ADR-008)

## Что реализовано (T-09)

`StepNormalizationService.normalize` — единый проход по семейству `bpmn:Task`:

- **Механика (модель API)**: `model.getModelElementsByType(Task.class)` —
  moddle отдаёт **все подтипы** `bpmn:task` (проверено: `FlowNodeImpl`/
  `AbstractModelInstance` — `type.isA(...)`; зафиксировано unit-кейсом
  `getModelElementsByTypeTaskSeesAllSubtypesAndEachIsConverted` — 7 конвертируемых
  типов + userTask в одной модели). Выбран этот путь (а не перебор перечня классов)
  по ADR-008: один вызов, полное покрытие подтипов, перебор перечня дублировал бы
  тип-лист.
- **Отбор**: `filter(task -> !(task instanceof UserTask))` — `userTask`
  (нативный wait-state + задача в tasklist — единственный тип, который
  завершает `StepCompletionService`) остаётся как есть.
- **`replaceWithUserTask` обобщён с `ServiceTask` на `Task`** (общий код, не
  копипаст ветки): тело использует только `getId/getName/getChildElementsByType(
  Documentation)/getParentElement` — всё доступно на базовом `Task` (наследник
  `BaseElement`/`Activity`); вставка в тот же родитель на том же месте
  (`replaceChildElement`); переключение in/out `sequenceFlow` и boundary
  `attachedToRef` — по id узла, как раньше (ADR-002 §7.1).
- **Не переносятся** (правило DEC-001/DEC-011, ADR-008 п.2): camunda-атрибуты
  реализации (`class`/`delegateExpression`/`expression`/`type`),
  BPMN-специфичные атрибуты (`script`/`scriptFormat`, `implementation`/DMN,
  `messageRef`) и extension-элементы узла (в т.ч. `camunda:multiInstanceLoopCharacteristics`)
  — новый `userTask` — «чистый» экземпляр (id + name + documentation только).
- **Не трогаются** (ADR-008): `UserTask`; `CallActivity` (нативный wait-state на
  вызываемый процесс); `SubProcess`/`AdHocSubProcess`/`ImplicitSubProcess`/
  `Transaction` (контейнеры); события/шлюзы/потоки. Шаги **внутри** контейнеров —
  тем же проходом по всей модели (`getModelElementsByType` идёт по всему дереву).
- **`ReceiveTask` — конвертируется** (решение ADR-008 «Граничные случаи»): в
  движке нет message-инфраструктуры, клик работает только через tasklist —
  неконвертированный `receiveTask` завис бы навсегда (сильнее, чем «проскочит»);
  `messageRef` не переносится.
- **Байтовая идемпотентность расширена** (ADR-008 п.4): условие
  `serviceTasks.isEmpty() && listenersAdded == 0` →
  `tasksToConvert.isEmpty() && listenersAdded == 0` — модель без task-узлов,
  требующих конверсии (только `userTask` + не-task-элементы), и со всеми
  process-level listener'ами → исходные байты без пересериализации. Demo
  `sample-process.bpmn` (serviceTask + вшитый listener): serviceTask всё равно
  конвертируется → пересериализация, как и в round-01/02 (поведание демо без
  изменений).
- **DEBUG-лог** (без PII): `конвертировано task-узлов (кроме userTask) = N [task=1, receiveTask=1], добавлено process-level listener'ов (DEC-010) = M`
  (счётчик по типам, имена — moddle-типы без префикса `bpmn:`, `TreeMap` —
  детерминированный порядок).
- **Точки деплоя** — без изменений: `ProcessService.deployProcess` (REST/UI) и
  `EngineDeployer` (classpath) вызывают общий `normalize` (ADR-007) — обе покрыты.
- `process-engine/pom.xml` — **0 изменений** (moddle-API — существующая зависимость).

## Изменения по файлам

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `process-engine/src/main/java/net/tyt/process/engine/service/StepNormalizationService.java` | imports: +`Task`, +`Map`/`TreeMap`, −`ServiceTask`; класс-комментарий под ADR-008 (перечень типов, граничные случаи, расширенная идемпотентность); `normalize()`: проход `getModelElementsByType(Task.class)` + фильтр `!(task instanceof UserTask)` → `tasksToConvert`; условие байтовой идемпотентности расширено; DEBUG со счётчиком по типам; `replaceWithUserTask(Task)` — обобщён с `ServiceTask` (тело — только общие атрибуты `Task`); новые private-хелперы `convertedByType`/`typeNameWithoutPrefix`; javadoc `normalize` (семантика `getModelElementsByType` с подтипами) | DEC-011/ADR-008: «каждый шаг останавливается и ожидает продолжения по клику» — все task-узлы (кроме userTask) → userTask wait-state | T-09 (DEC-011) |
| `process-engine/src/test/java/net/tyt/process/engine/service/StepNormalizationServiceTest.java` | +12 кейсов (14→26) + helpers `modelWithTaskNode`/`assertConvertedToUserTask`/`flowBySource`/`flowByTarget`: ① `convertsPlainTaskToUserTaskKeepingIdNameDocumentationAndFlows` (plain `Task`: id/name/documentation, in/out flows, boundary `attachedToRef`); ② `convertsScriptTaskToUserTaskWithoutScriptAttributes` (`script`/`scriptFormat` не переносятся); ③ `convertsBusinessRuleTaskToUserTaskWithoutImplementationAttribute` (`implementation` не переносится); ④ `convertsSendTaskToUserTask`; ⑤ `convertsManualTaskToUserTask`; ⑥ `convertsReceiveTaskToUserTaskWithoutMessageRef` (решение ADR-008; `messageRef` не переносится); ⑦ `userTaskIsNotChangedByNormalization` (id/name/documentation/потоки intact); ⑧ `callActivityAndSubProcessAreNotTouchedButInnerTaskIsConverted` (контейнеры как есть, plain `task` внутри subprocess конвертируется, остаётся в том же subprocess); ⑨ `modelWithOnlyUserTaskAndCallActivityAndListenerKeepsOriginalBytes` (расширенная байтовая идемпотентность: `isSameAs`); ⑩ `modelWithPlainTaskAndScriptTaskIsReserializedAndBothConverted` (пересериализация + оба конвертированы, цепочка plain→script→end); ⑪ `serializationIsDeterministicAcrossTaskTypes` (serviceTask+plain+script+receiveTask: 2× normalize + повторная → те же байты); ⑫ `getModelElementsByTypeTaskSeesAllSubtypesAndEachIsConverted` (фиксация семантики moddle: 7 подтипов + userTask видны, все 8 id → userTask, non-userTask не осталось, дублей нет). Существующие 14 кейсов round-01/02 — **без изменений** (нерегрессия serviceTask-кейсов — зелёные) | DEC-011/ADR-008: покрытие всего перечня + граничных случаев + идемпотентности/детерминизма | T-10 (DEC-011) |

`ProcessServiceTest`/`EngineDeployerTest` — **без изменений** (не потребовали
адаптации: serviceTask-сценарии — нерегрессия, демо-модель — serviceTask +
listener, поведение идентично). `ProcessService`/`EngineDeployer` (main) —
**без изменений** (общая точка `normalize`).

### Замечание по unit-стилю (moddle-специфика, учтено)

Модdle-взгляды `FlowNode.getIncoming()`/`getOutgoing()` читают child-элементы
`<incoming>`/`<outgoing>` внутри flow-node (их держит fluent-билдер), а НЕ
атрибуты `sourceRef`/`targetRef` — для моделей, собранных moddle-API вручную
(`newInstance` + `setSource`/`setTarget`), они возвращают пусто (проверено
экспериментом на moddle 7.24: `ElementReferenceCollectionImpl.getView` итерирует
`<incoming>`-child'ы). Контракт нормализации — атрибуты `sourceRef`/`targetRef`
(именно их читает Camunda при деплое; сервис сам сканирует потоки по id) —
поэтому новые кейсы утверждают переключение потоков явным сканированием
`flowBySource`/`flowByTarget`. Существующие кейсы (fluent-билдер) не изменены.

## Тип-лист (ADR-008)

| Тип | Действие |
|---|---|
| `Task` (plain `bpmn:task`, палитра bpmn.io) | → `userTask` |
| `ServiceTask` | → `userTask` (TASK-012 — нерегрессия) |
| `ScriptTask` | → `userTask` (`script`/`scriptFormat` — нет) |
| `BusinessRuleTask` | → `userTask` (`implementation` — нет) |
| `SendTask` | → `userTask` |
| `ManualTask` | → `userTask` |
| `ReceiveTask` | → `userTask` (решение ADR-008; `messageRef` — нет) |
| `UserTask` | без изменений (нативный wait-state) |
| `CallActivity`, `SubProcess`/`AdHoc`/`ImplicitSubProcess`/`Transaction` | не трогать (не task-узлы; шаги внутри — тем же проходом) |
| события/шлюзы/потоки | не трогать |

## Git-статус

- Коммит этого шага: **только** 2 файла process-engine
  (`StepNormalizationService.java` + `StepNormalizationServiceTest.java`) +
  артефакты `artifacts/TASK-013/02-development/round-03/` (plan/changes/
  self-check/questions/step.json).
- Общих файлов с чужими hunk'ами **нет** (`StepNormalizationService` — чистый:
  round-02 коммит — мой; других «общих» файлов раунда нет) — git-механика hunk'и
  из чужих файлов не тянет (добавление — явный список путей).
- Чужие незакоммиченные изменения working tree **не включены**: `process-engine`
  main (ProcessEngineConfig, TaskEventPayload, KafkaTaskEventPublisher,
  ProcessCompletionListener, TaskEventPublishingListener,
  TaskEventPublishingTaskListener — TASK-010 dirt) и test
  (CloudEventTest, KafkaTaskEventPublisherTest, ProcessCompletionListenerTest,
  TaskEventPublishingListenerTest, TaskEventPublishingTaskListenerTest) и
  untracked (`GlobalActivityNodeEventPublishingBpmnParseListener.java`,
  `ProcessBpmnDto.java` и др.), `artifacts/TASK-009/**`, `artifacts/TASK-010/**`,
  `.gitignore`, `opencode.jsonc`, `.opencode/**`.
- `*IT.java` и `src/test/resources/it/**` — не тронуты (T-11 — зона тестировщика).
- `manifest.json`/`history.md` — зона менеджера, в коммит не входят.
