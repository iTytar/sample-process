# Test plan: TASK-013, TESTING round-03 (DELIVERY_REWORK, DEC-011, ADR-008)

- Роль: tester
- Дата: 2026-12-20
- Основание: `00-intake/decisions.md` (DEC-011), design **рев. 5** (§3, §4.3, §14 AC-01..AC-06, §15 R17–R19), **ADR-008** (перечень типов + граничные случаи), `01-architecture/round-03/review.md` (APPROVED), `02-development/round-03/{plan,changes,self-check}.md` (коммит **fde48b5**), tasks.md (T-11, T-08 round-03).

## Исправление под тестом (DEC-011)

`StepNormalizationService` (process-engine) конвертирует в `userTask` **ВСЕ** task-узлы,
кроме `userTask`: plain `task`, `serviceTask`, `scriptTask`, `businessRuleTask`,
`sendTask`, `manualTask`, `receiveTask`. Механика — `getModelElementsByType(Task.class)`
(все подтипы) + `filter(!(task instanceof UserTask))`. Итог: **каждый шаг любого типа
останавливается и ждёт продолжения по клику на состояние**. CallActivity/SubProcess
не трогаются (plain `task` внутри SubProcess конвертируется).

## T-11 — новые IT (process-engine)

Новый класс **`AllTaskTypesWaitStateIT`** (`process-engine/src/test/java/net/tyt/process/engine/it/`)
+ ресурсы `process-engine/src/test/resources/it/`:

| Ресурс | Назначение |
|---|---|
| `all-task-types-process.bpmn` | 1 процесс, цепь из ВСЕХ типов: plain `task` → `scriptTask` (script+camunda:scriptFormat) → `businessRuleTask` (implementation="DMN") → `sendTask` (camunda:class) → `manualTask` → `receiveTask` (messageRef) → `serviceTask` → `userTask` (все с documentation/именами) |
| `plain-task-process.bpmn` | процесс только из plain `<task>` (палитра bpmn.io, кейс пользователя); **без** `<documentation>` (см. DEF-001) |
| `user-task-only-listener.bpmn` | модель без конвертируемых узлов (только `userTask`) со ВСЕМИ process-level listener'ами — проверка байтовой идемпотентности (ADR-008 п.4) |

Матрица «кейс → что проверяем» (конвенции TASK-012/round-02: `@SpringBootTest(RANDOM_PORT)`,
`@ActiveProfiles("test")` (H2 in-memory), JDK HttpClient, деплой только через REST multipart;
чтение task-events — `@EmbeddedKafka` + anchor-паттерн `StandardStepEventsIT`):

| # | Кейс | AC | Тип | Что проверяем |
|---|---|---|---|---|
| 1 | `deployMixedTaskTypesConvertsAllToUserTaskAndStripsImplementationAttributes` | AC-01/AC-02 (рев. 5), DEC-011, ADR-008 п.1–2, R19 | IT | REST-деплой смешанной модели → 201; в хранимой модели **все 8 узлов** — `userTask` (7 сконвертировано + 1 нативный), id/name/documentation сохранены; специфичные реализации **отсутствуют**: `scriptFormat`, тело `<script>`, `implementation="DMN"`, `messageRef=`, `camunda:class`; `userTask` intact; process-level завершающий listener — ровно 1 (ADR-007, нерегрессия). Счёт узлов — через moddle-API (`getModelElementsByType`) + текстовые проверки |
| 2 | `everyStepOfAnyTaskTypeWaitsForCompletionUntilProcessEnds` | AC-01/AC-02 (рев. 5) — сквозной, DEC-011 | IT e2e | **каждый** шаг по очереди (plain → script → rule → send → manual → receive → service → user) **ожидает**: активная tasklist-задача, `taskDefinitionKey` == id узла, автозавершения нет; `POST .../steps/complete` → 204; следующий шаг — аналогично; в конце: по 1 `STARTED`/`COMPLETED` на каждый шаг (taskName = имя узла), ровно 1 `PROCESS_COMPLETED`, 0 активных инстансов |
| 3 | `plainTaskStepWaitsInsteadOfAutoCompleting` | AC-01/AC-02 (кейс пользователя) | IT | plain `task` **не автозавершается**: после старта задача активна на `plainStep`; спустя 2 с (старое поведение — проскок started→completed за мс) **всё ещё активна**; «закончить шаг» → 204 → 1 `PROCESS_COMPLETED`, 0 инстансов |
| 4 | `redeployConvertedModelDoesNotIncrementVersion` | AC-06, R16 | IT | повторный REST-деплой конвертируемой модели (plain task, **без** documentation) — та же версия и deploymentId, в реестре 1 версия (детерминизм нормализованных байтов; модели с documentation — см. DEF-001) |
| 5 | `userTaskOnlyModelWithListenerKeepsOriginalBytes` | ADR-008 п.4 (расширенная байтовая идемпотентность) | IT | модель без конвертируемых узлов + со ВСЕМИ listener'ами → хранимый XML **== исходным байтам**; `userTask` intact; listener ровно 1 (без дубля); redeploy — без новой версии |

## Нерегрессия (T-08, ОБЯЗАТЕЛЬНА)

| Позиция | Ожидание |
|---|---|
| IT process-engine TASK-012 (15 классов: `StandardStep*`, `StepCompletionApiIT`, `RestartStepCompletionIT`, `WaitingStepVisibilityIT`, `ProcessTaskAttributesIT`, `ProcessBpmnAndDeleteApiIT`, `ProcessesApiIT`, `ProcessStartApiIT`, `ProcessStartWithTaskIdIT`, `ProcessLifecycleEventsIT`, `TaskNameInCloudEventIT`, `GlobalNodeEventPublishingIT`, `ManualNodeListenerNoDuplicateIT`) + `ProcessCompletionListenerGuaranteeIT` (round-02, DEC-010) | файлы **без изменений**, зелёные (подхватятся `mvn verify`) |
| unit process-engine (вкл. `StepNormalizationServiceTest` 26 кейсов = 14 прежних + 12 DEC-011, `ProcessServiceTest`, `EngineDeployerTest` — зона разработчика) | зелёные в `mvn verify` |
| IT process-model round-01/02 (`ProcessStepStateIT`, `TaskCompleteStepApiIT`, ①..⑤, `TaskEventConsumerIT` 18/18) | файлы без изменений, зелёные |
| process-gateway / process-ui | без изменений (git-зоны), npm-сборка + `npx tsc --noEmit` — 0 ошибок (AC-05) |
| git-зоны round-03 (vs **fde48b5**) | `process-model/**`, `process-gateway/**`, `process-ui/**`, `pom.xml*` — **0 изменений**; коммит разработчика fde48b5 — 7 файлов (StepNormalizationService + тест + артефакты) |
| Docker-образы | `process-engine` — **пересобрать Jib** (код round-03; свежесть — sha256 class-файлов в образе и в `target/classes`); `process-model` (round-02) и `process-gateway` — без изменений |

## Ручной сценарий на стенде (T-08)

Стенд `docker compose` (kafka/model/engine/gateway); образ `process-engine` — пересборка
round-03 (Jib), `process-model`/`process-gateway` — текущие. После — `docker compose down`.

| Часть | Что | Ожидание |
|---|---|---|
| **(а) КЛЮЧЕВОЙ (кейс пользователя)** | деплой REST процесса, нарисованного **plain-задачами** (`<bpmn:task>`, палитра bpmn.io, 0 listener'ов в XML) → задача → старт → каждый plain-шаг | каждый из 3 шагов: состояние = имя шага (кликабельно, `pi != null`) → клик → 200 → следующий → финал **`{completed, «ЗАВЕРШЕНО»}`** (до round-03 шаги проскакивали) |
| **(б)** | процесс с `scriptTask` + `receiveTask` (scriptFormat/messageRef в исходном XML) | оба шага ждут клик (реализации не переносятся — шаг всё равно завершим кликом) → «ЗАВЕРШЕНО» |
| **(в) нерегрессия** | serviceTask-процесс (round-02, `demoProcess` из `.data/`) | шаги ждут клик → «ЗАВЕРШЕНО»; **повторный клик после «ЗАВЕРШЕНО» → 409**, состояние не изменилось |

## Критерий вердикта

**PASS** только если:

1. DEC-011 покрыт IT: все типы конвертируются (кейс 1), сквозной «каждый шаг ждёт клик» (кейсы 2–3), идемпотентность (кейсы 4–5);
2. нерегрессия (TASK-012 + round-01/02 IT process-model и process-engine, unit) — зелёная;
3. `./mvnw -B verify` — BUILD SUCCESS (все модули); `npx tsc --noEmit` — 0 ошибок;
4. git-зоны round-03 — чистые (только мои `*IT.java` + `src/test/resources/it/**` + артефакты);
5. ручной сценарий (а) пройден (ключевой: plain-task шаги ждут клик → «ЗАВЕРШЕНО»), (б)/(в) — пройдены;
6. нет открытых дефектов blocker/major (minor — с согласованием менеджера).
