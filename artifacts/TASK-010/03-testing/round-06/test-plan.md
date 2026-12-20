# Test plan: TASK-010, TESTING, раунд-06 (удаление `taskStatus` — DEC-015/016, ADR-014, T-26)

- Роль: tester (интеграционное тестирование)
- Основание: `00-intake/decisions.md` (DEC-015/DEC-016), `01-architecture/design.md`
  (§3.4/§3.5/§3.8 — ревизия round-03), `01-architecture/adr/ADR-014`,
  `01-architecture/tasks.md` (T-26), `02-development/round-06` (changes/self-check/step.json).
- Цель раунда: снять межролевой блокер (testCompile по `process-model` падал из-за
  удалённого 8-арг конструктора в `TaskEventConsumerIT.java:509`), привести `*IT.java`
  и тест-ресурсы к новому контракту без `taskStatus`, подтвердить формулу состояния
  ADR-014, read-compat (старое событие с `data.taskStatus`), NFR-01/AC-04 и **NFR-05**
  (зоны записи).

## Матрица покрытия: критерий → тест → тип → что проверяем

| Критерий / ADR | Тест | Тип | Что проверяем |
|---|---|---|---|
| **AC-01** (`TaskEventPayload` + поле `taskName`, fallback `key`), DEC-002 | `TaskNameInCloudEventIT.nodeLevelEventsCarryTaskNameAndProcessCompletedIsNull`; `ProcessLifecycleEventsIT` | integration | node-level `STARTED`/`COMPLETED` несут `data.taskName` == имя BPMN-узла (`sampleTask` → «Sample auto task (demo)»); при этом `data.taskStatus` **отсутствует** |
| **AC-02** (только node-level несёт имя; `TASK_*`/`PROCESS_COMPLETED` — null), DEC-003 | `TaskNameInCloudEventIT`; `GlobalNodeEventPublishingIT`; `ProcessLifecycleEventsIT` | integration | `PROCESS_COMPLETED` → `taskName == null`; `TASK_CREATED`/`TASK_COMPLETED` → `taskName == null`; `data.taskStatus` отсутствует |
| **AC-03** (модель использует имя шага вместо `state`), DEC-004/DEC-006 | `TaskEventConsumerIT.consumerUsesTaskNameAsStateForNodeLevelStarted`; `consumerAppliesProcessEventsUpToCompletedState` | integration | node-level `STARTED` + непустой `taskName` → `TaskState.state` == `taskName`; демо-цепочка: «Sample auto task (demo)» → «НЕ ОПРЕДЕЛЕНО» → «ЗАВЕРШЕНО» |
| **AC-04 / NFR-01** (`./mvnw -B verify` BUILD SUCCESS) | весь `verify` | build | unit + IT зелёные по всем модулям; `testCompile` не падает |
| **AC-05** (существующие поля + обратная совместимость) | `TaskEventConsumerIT.consumerOldEventWithoutTaskNameFallsBackToDefinitionKey`; `consumerReadCompatibleWithLegacyTaskStatusField` | integration | старое событие без `taskName` → `"! " + key`; старое событие с лишним полем `data.taskStatus` — **десериализуется** (Jackson игнорирует неизвестный ключ), `taskStatus` не влияет на состояние |
| **DEC-015/016, ADR-014** — `taskStatus` удалён из `data` | `ProcessLifecycleEventsIT`; `ProcessStartWithTaskIdIT`; `TaskNameInCloudEventIT`; `GlobalNodeEventPublishingIT` | integration | сериализованный `data` **не содержит** поля `taskStatus` (`data.has("taskStatus") == false`) |
| **DEC-015/ADR-014 §4** — узел `setTaskStatus` удалён, демо-цепочка 3 события | `ProcessLifecycleEventsIT`; `ProcessStartWithTaskIdIT`; `TaskNameInCloudEventIT`; `GlobalNodeEventPublishingIT.sampleTaskPublishesNodeEventsExactlyOnce` | integration | демо-процесс публикует **3 события** (`STARTED` → `COMPLETED` → `PROCESS_COMPLETED`), без `setTaskStatus`; `sampleTask` — ровно один раз; узел `setTaskStatus` отсутствует |
| **DEC-015/ADR-014 §5** — формула состояния | `TaskEventConsumerIT.consumerFallsBackToDefinitionKeyWhenTaskNameBlank`; `consumerOldEventWithoutTaskNameFallsBackToDefinitionKey`; `consumerUsesDefinitionKeyFallbackForTaskLevelEvents`; `consumerIgnoresTaskNameForNodeLevelCompleted`; `consumerUsesCompletedWhenKeyAndTaskNameBlank`; `consumerAppliesProcessEventsUpToCompletedState` | integration | `STARTED`+имя→имя; `COMPLETED`→«НЕ ОПРЕДЕЛЕНО» (имя игнорируется); `PROCESS_COMPLETED`→«ЗАВЕРШЕНО»; `TASK_*`/`STARTED` без имени→`"! " + key` |
| **DEC-015/ADR-014 §2/§3** — слушатели/делегат/потребитель без `taskStatus`; делегат удалён | grep по main+test (без `src/main` правок — зона разработчика) | статич. | `SetTaskStatusDelegate`/`SetTaskStatusDelegateTest` отсутствуют; слушатели/consumer не читают `getVariable("taskStatus")`/`event.data().taskStatus()` |
| **NFR-05** — зоны записи | `git diff --name-only` | статич. | изменения раунда-06 — только `process-engine/**/it/*.java` и `process-model/**TaskEventConsumerIT.java` + `artifacts/03-testing/round-06`; `process-gateway`, `process-ui`, `pom.xml` — не затронуты |

## Запуск

- Команда: `./mvnw -B verify` (surefire — unit, failsafe — `*IT.java`).
- Окружение: встроенный Kafka (`@EmbeddedKafka`) + in-memory H2 / файловый H2 (`@TempDir`);
  внешних сервисов не требуется.
- Ожидание: BUILD SUCCESS; unit + IT по `process-engine` / `process-model` / `process-gateway`
  зелёные; `testCompile` по `process-model` проходит (блокер снят).
