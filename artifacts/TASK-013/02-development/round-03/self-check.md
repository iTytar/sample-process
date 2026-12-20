# Self-check: TASK-013, DEVELOPMENT round-03 (DELIVERY_REWORK, DEC-011)

## 1. Сборка и unit-тесты

| Команда | Результат |
|---|---|
| `./mvnw -B -pl process-engine -am compile` | BUILD SUCCESS (без ошибок) |
| `./mvnw -B -pl process-engine -am test` | **BUILD SUCCESS**, process-engine: `Tests run: 153, Failures: 0, Errors: 0, Skipped: 0` (round-02: 141 → +12) |
| из них `StepNormalizationServiceTest` | **26 кейсов** (14 round-01/02 — **без изменений, зелёные** (нерегрессия serviceTask-кейсов) + 12 новых DEC-011) |
| из них `ProcessServiceTest` | 29 кейсов — без изменений, зелёные (адаптация не потребовалась: serviceTask-сценарий — нерегрессия, идемпотентный кейс `...AndListenerPresent` по-прежнему валиден — модель без конвертируемых узлов + listener'ы → исходные байты) |
| из них `EngineDeployerTest` | 2 кейса — без изменений, зелёные (демо `sample-process.bpmn`: serviceTask конвертируется + listener не дублируется) |
| `./mvnw -B -pl process-model -am test` | BUILD SUCCESS, 147/147 (sanity-check: процесс-model в зоне round-03 не изменялся — подтверждено, что раунд не регрессит соседний модуль) |
| полный `./mvnw -B verify` (IT) | **не запускался** — по заданию IT за тестировщиком (T-11); `*IT.java`/`src/test/resources/it/**` не тронуты |

Известные ограничения:

- Стенд **не поднимался** (round-03 — unit-уровень по T-09/T-10; сквозное демо —
  зона T-11/тестировщика и DELIVERY round-03). Поведение на стенде проверено будет
  IT-матрицей типов (T-11) и ручным сценарием DELIVERY.
- moddle-специфика (changes.md «Замечание по unit-стилю»): `getIncoming()`/
  `getOutgoing()` — child-based view, для ручных моделей не отражает атрибуты
  sourceRef/targetRef; контракт нормализации — атрибуты (именно их читает
  Camunda при деплое) — asserted явно.

## 2. Разбор единственного провала при разработке (учтено)

Первый прогон: 1/26 fail — `userTaskIsNotChangedByNormalization`
(`ut.getIncoming()` пусто). Диагностика (отдельные moddle-скрипты на
camunda-bpmn-model 7.24, bytecode `FlowNodeImpl.getIncoming()` →
`ElementReferenceCollectionImpl.getView`): `getIncoming()`/`getOutgoing()`
читают child-элементы `<incoming>`/`<outgoing>` внутри flow-node, а не атрибуты
`sourceRef`/`targetRef`; для моделей, собранных `newInstance` + `setSource`/
`setTarget` вручную, child-элементы отсутствуют → пустой view (и до, и после
serialize/reparse). Флюент-билдер child-элементы поддерживает — поэтому
существующие round-01/02 кейсы зелёные. Решение: новые кейсы утверждают
переключение потоков явным сканированием по `sourceRef`/`targetRef`
(`flowBySource`/`flowByTarget`) — это и есть контракт нормализации. Повторный
прогон — зелёный. Временные debug-файлы удалены.

## 3. Нерегрессия (проверено)

- 14 кейсов `StepNormalizationServiceTest` round-01/02 — **0 изменений** в коде
  (git diff — только новые блоки/imports/helpers), все зелёные:
  `replacesServiceTaskWithUserTaskKeepingIdNameAndFlows`,
  `removesCamundaImplementationAttributesAndExtensionElements`,
  `switchesBoundaryEventAttachedToRef`, `returnsOriginalBytesWithoutReserialization
  WhenNoServiceTaskAndListenerPresent`, 5 DEC-010-кейсов listener'ов,
  `normalizesServiceTaskInSubProcess`, `normalizesServiceTasksInMultipleProcesses`,
  `handlesServiceTaskWithoutName`, `invalidXmlThrowsInvalidBpmnException`,
  `serializationIsDeterministic`.
- `ProcessServiceTest` (29), `EngineDeployerTest` (2), остальные классы
  process-engine (CloudEventTest, KafkaTaskEventPublisherTest,
  ProcessCompletionListenerTest, TaskEventPublishingListenerTest,
  TaskEventPublishingTaskListenerTest, StepCompletionServiceTest,
  ProcessControllerTest, GlobalActivityNodeEventPublishingBpmnParseListenerTest,
  ProcessEngineConfigTest, EngineApplicationTests, …) — без изменений, зелёные.
- process-model: 147/147 (модуль не тронут).

## 4. Запущено/остановлено

| Ресурс | Статус |
|---|---|
| Docker-стенд | **не поднимался** (к началу раунда остановлен — после round-02; round-03 — unit-уровень) |
| Maven/Jib/JVM-процессы | завершены (одноразовые команды; Jib не запускался — стенд не поднимался) |
| `/tmp/opencode/ucdebug/`, `/tmp/opencode/uc-debug.java` (moddle-debug-скрипты) | **удалены** (`/tmp/opencode` — пусто) |
| Контейнеры/сети/тома | не запускались — подтверждено: остановок не требуется |

## 5. Зоны и чужие изменения

- Изменено **только**: `process-engine/src/main/java/.../service/StepNormalizationService.java`,
  `process-engine/src/test/java/.../service/StepNormalizationServiceTest.java`,
  `artifacts/TASK-013/02-development/round-03/**`.
- process-model/**, process-gateway/**, process-ui/**, `pom.xml` (root и
  process-engine) — **0 изменений**.
- process-engine main: `ProcessService`, `EngineDeployer`, `ProcessEngineConfig`,
  `TaskEventPayload`, `KafkaTaskEventPublisher`, `ProcessCompletionListener`,
  `TaskEventPublishingListener`, `TaskEventPublishingTaskListener`,
  `GlobalActivityNodeEventPublishingBpmnParseListener` (untracked), `ProcessBpmnDto`
  (untracked) — не тронуты (TASK-010 dirt в working tree — не включена в коммит).
- `*IT.java` и `src/test/resources/it/**` — не тронуты (T-11 — зона тестировщика).
- Чужие незакоммиченные изменения (TASK-009/010, `.gitignore`, `opencode.jsonc`,
  `.opencode/**`) — в коммит **не включены** (явный список путей; общих файлов
  с чужими hunk'ами раунд не затронул — см. changes.md «Git-статус»).
