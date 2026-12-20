# Test report: TASK-013, TESTING round-03 (DELIVERY_REWORK, DEC-011, ADR-008)

- Роль: tester
- Дата: 2026-12-20
- **Вердикт: PASS** (все критерии §13 design рев. 5 выполнены; 1 дефект minor — DEF-001,
  не блокирующий, решение — Q-TEST-01)

## 1. Окружение

- Linux; `./mvnw` (Maven wrapper); H2 in-memory (`@ActiveProfiles("test")`);
  `@EmbeddedKafka` (in-JVM) для чтения task-events; REST-деплой моделей — через
  `POST /api/v1/processes` (multipart), конвенции TASK-012/round-02.
- Docker-стенд `process-stack` (process-kafka/process-model/process-engine/process-gateway,
  сеть `process-stack_process-net`) — поднят **только** для ручного сценария, по
  окончании — `docker compose down`.
- Образы: `net.tyt.process/process-engine:0.0.1-SNAPSHOT` — **пересобран Jib (код round-03)**;
  свежесть подтверждена sha256: `StepNormalizationService.class` в `target/classes` ==
  `/app/classes/...` в образе (`641cfe6599f224bbf81dad592ec0790ad18ae006a2f72fed3a9dfd0a1b64877b`).
  `process-model` (round-02, DEC-009) и `process-gateway` — без изменений.

## 2. Команды

| # | Команда | Результат |
|---|---|---|
| 1 | `./mvnw -B -pl process-engine verify -Dit.test='AllTaskTypesWaitStateIT'` (прогон 1) | 3/5 — 2 падения: (а) `doesNotContain("implementation=")` — нативный `userTask` в сериализации moddle несёт атрибут по умолчанию `implementation="##unspecified"` (не баг движка — атрибут по умолчанию intact-узла); (б) редеплой модели с `<documentation>` — недетерминированные байты (DEF-001) |
| 2 | `./mvnw -B -pl process-engine verify -Dit.test='AllTaskTypesWaitStateIT'` (прогон 2, после правки ТОЛЬКО моего тест-файла) | **5/5, BUILD SUCCESS** |
| 3 | `./mvnw -B verify` (все модули, фоновый прогон) | **BUILD SUCCESS, 02:54 min** |
| 4 | `process-ui/frontend: npx tsc --noEmit` | **TSC OK** (0 ошибок) |
| 5 | `git diff fde48b5 --stat -- process-model process-gateway process-ui pom.xml process-model/pom.xml process-engine/pom.xml` | **ПУСТО** (0 изменений) |
| 6 | ручной сценарий: REST через `http://localhost:8080` (gateway) — деплой/старт/`complete-step` | пройден, §6 |
| 7 | `docker compose down` | выполнено; 0 process-контейнеров, 0 сетей |

## 3. Новые IT (T-11) — process-engine

`AllTaskTypesWaitStateIT` — **5/5** (ресурсы: `it/all-task-types-process.bpmn`,
`it/plain-task-process.bpmn`, `it/user-task-only-listener.bpmn`):

| # | Кейс | Результат |
|---|---|---|
| 1 | `deployMixedTaskTypesConvertsAllToUserTaskAndStripsImplementationAttributes` | ✅ — 201; в хранимой модели все 8 узлов — `userTask` (7 сконвертировано + 1 нативный; id/name/documentation сохранены); `scriptFormat`, `<script>`-тело, `implementation="DMN"`, `messageRef=`, `camunda:class` — **отсутствуют**; `userTask` intact; ровно 1 process-level завершающий listener (ADR-007 — нерегрессия) |
| 2 | `everyStepOfAnyTaskTypeWaitsForCompletionUntilProcessEnds` (сквозной) | ✅ — каждый из 8 шагов (plain→script→rule→send→manual→receive→service→user) ждёт: активная tasklist-задача, `taskDefinitionKey` == id узла, автозавершения нет; `steps/complete` → 204; в конце: по 1 `STARTED`/`COMPLETED` на шаг (taskName = имя), ровно 1 `PROCESS_COMPLETED`, 0 активных инстансов |
| 3 | `plainTaskStepWaitsInsteadOfAutoCompleting` (кейс пользователя) | ✅ — plain `task` спустя 2 с **всё ещё активен** (до round-03 проскакивал started→completed за мс); клик → 204; ровно 1 `PROCESS_COMPLETED`, 0 инстансов |
| 4 | `redeployConvertedModelDoesNotIncrementVersion` | ✅ — повторный деплой конвертируемой модели (без documentation) — та же версия/deploymentId, в реестре 1 версия (R16) |
| 5 | `userTaskOnlyModelWithListenerKeepsOriginalBytes` | ✅ — модель без конвертируемых узлов + со ВСЕМИ listener'ами → хранимый XML **== исходным байтам**; listener ровно 1; redeploy — без новой версии (ADR-008 п.4) |

Правки при разработке — только в моём новом тест-файле (2 пункта §2 стр. 1;
`implementation="DMN"` вместо шире `implementation=`, т.к. нативный `userTask` несёт
`implementation="##unspecified"` по умолчанию moddle).

## 4. Нерегрессия (ОБЯЗАТЕЛЬНАЯ)

| Позиция | Итог |
|---|---|
| **IT process-engine TASK-012 (15 классов) — без изменений в файлах** | ✅ зелёные, **56/56**: `StandardStepDeploymentIT 6`, `StandardStepEventsIT 3`, `StepCompletionApiIT 6`, `RestartStepCompletionIT 2`, `WaitingStepVisibilityIT 1`, `ProcessTaskAttributesIT 7`, `ProcessBpmnAndDeleteApiIT 11`, `ProcessesApiIT 8`, `ProcessStartApiIT 3`, `ProcessStartWithTaskIdIT 3`, `ProcessLifecycleEventsIT 1`, `TaskNameInCloudEventIT 2`, `GlobalNodeEventPublishingIT 2`, `ManualNodeListenerNoDuplicateIT 1` |
| `ProcessCompletionListenerGuaranteeIT` (round-02, DEC-010) — без изменений | ✅ 5/5 |
| **IT process-model round-01/02 — без изменений** | ✅ **91/91**: `ProcessStepStateIT 13`, `TaskCompleteStepApiIT 12`, `TaskEventConsumerIT 18` (вкл. 2 DEC-009), `TaskApiIT 26`, `TaskListIT 13`, `PersistenceIT 1`, `TaskProcessLinkIT 8` |
| unit process-engine (DEC-011, зона разработчика) | ✅ 153 (141 round-02 + 12): `StepNormalizationServiceTest 26` (14 прежних + 12 DEC-011), `ProcessServiceTest 29`, `EngineDeployerTest 2` — без падений |
| process-gateway | ✅ 1 unit + 2 IT — без изменений, зелёные |
| process-ui | ✅ vite build (3.6 s) + `tsc --noEmit` OK; `process-ui/**` — 0 изменений |

## 5. `./mvnw -B verify` по модулям (BUILD SUCCESS, 02:54 min)

| Модуль | Unit | IT |
|---|---|---|
| process-gateway | 1 | 2 |
| process-model | 147 | 91 |
| process-engine | 153 | **66** (56 TASK-012 + 5 round-02 DEC-010 + **5 новых DEC-011**) |
| process-ui | npm ci + vite build OK | — |

Всего: 0 failures, 0 errors, 0 skipped.

## 6. Ручной сценарий на стенде (T-08) — **ПРОЙДЕН**

Стенд поднят (4/4 healthy), образ engine — round-03 (sha256). Все данные —
через REST gateway :8080.

### (а) КЛЮЧЕВОЙ (кейс пользователя): plain-task-процесс

Задеплоен `manualPlainProc` (3 × `<bpmn:task>` — палитра bpmn.io, 0 listener'ов в XML,
проверено до деплоя; 201 v1 depId 3001). Хранимая модель: 3 × `userTask`, listener
`${processCompletionListener}` event="end" гарантирован, task/script/… — отсутствуют.
Задача `a28a5c89-1314-4a4d-86af-e01da614c9d7`:

| Шаг | Наблюдение |
|---|---|
| до запуска | `{initial, «СОЗДАНА»}`, pi=null, acknoledged=true — не кликабельна |
| старт | 202, pi=3007 |
| шаг 1 | t=2s: `{mt1, «Обычный 1»}` + pi — **кликабельно (ожидает)** → КЛИК → **HTTP 200** |
| шаг 2 | t=2s: `{mt2, «Обычный 2»}` — **ожидает** → КЛИК → **HTTP 200** |
| шаг 3 | t=1s: `{mt3, «Обычный 3»}` — **ожидает** → КЛИК → **HTTP 200** |
| финал | t=1s: **`{completed, «ЗАВЕРШЕНО»}`** (seq=8) — до round-03 все 3 plain-шага проскакивали за мс и финал был бы «НЕ ОПРЕДЕЛЕНО» |

**Каждый plain-шаг остановился и ждал клик — требование DEC-011 выполнено.**

### (б) scriptTask + receiveTask

`manualMixedProc` (scriptTask с `camunda:scriptFormat`+`<script>`, receiveTask с
`messageRef`; 201 v1 depId 3004; хранимая: 2 × `userTask`, реализаций нет).
Задача `5ad4b608-8b56-46c4-bb89-8e85e8bb0ce4`: старт (202, pi=3017) →
`{sc1, «Скрипт шаг»}` ожидает → КЛИК 200 → `{rc1, «Receive шаг»}` ожидает → КЛИК 200 →
**`{completed, «ЗАВЕРШЕНО»}`** (seq=6). ✅

### (в) Нерегрессия + негатив

`demoProcess` (serviceTask, round-02, из `.data/`): задача `ff035cf0-ca5a-4172-aed1-8cb53c17918e`:
старт (202, pi=3025) → `{step1, «Шаг 1»}` ожидает → КЛИК 200 → `{step2, «Шаг 2»}` ожидает →
КЛИК 200 → **`{completed, «ЗАВЕРШЕНО»}`** (seq=6). ✅
**Повторный клик** после «ЗАВЕРШЕНО» → **HTTP 409** «Активный (ожидающий) шаг не найден:
задача ff035cf0-…» ; состояние **не изменилось** (`{completed, «ЗАВЕРШЕНО»}`, seq=6). ✅

## 7. Матрица AC (design рев. 5) + DEC-011 по типам

| AC | Статус | Подтверждение |
|---|---|---|
| AC-01 (рев. 5: ЛЮБОЙ task-узел → wait-state, состояние кликабельно) | **PASS** | IT кейсы 1–3 (все 8 типов → `userTask`, шаги ждут); ручной (а): после STARTED любого шага состояние = `{id шага, имя}` + pi ≠ null (кликабельно) |
| AC-02 (рев. 5: клик продолжает процесс для ЛЮБОГО исходного типа) | **PASS** | IT кейс 2 (8 шагов по очереди → 204 → PROCESS_COMPLETED) и кейс 3 (plain → 204 → конец); ручной (а)/(б): каждый клик 200 → «ЗАВЕРШЕНО» |
| AC-03 (после клика не кликабельно; конец — текст) | **PASS** | нерегрессия (TaskCompleteStepApiIT 12/12, ProcessStepStateIT 13/13, TaskEventConsumerIT 18/18 — без изменений); ручной (в): после «ЗАВЕРШЕНО» клик → 409, состояние не изменилось |
| AC-04 (ошибки видимы) | **PASS** | нерегрессия (409/404/400/503/502 + ApiError — зелёные); ручной (в): 409 с сообщением |
| AC-05 (сборка) | **PASS** | verify BUILD SUCCESS; tsc OK; vite build OK |
| AC-06 (нерегрессия; diff — только файлы DEC-011) | **PASS** | diff fde48b5 по process-model/gateway/ui, pom.xml* — **пусто**; изменения process-engine = только `StepNormalizationService` + `StepNormalizationServiceTest` (fde48b5, зона разработчика) + мои новые IT (зона тестировщика); 15 IT-классов TASK-012 — без изменений, зелёные; IT process-model — без изменений, зелёные; `Task` (DTO) не тронут в round-03 |

**DEC-011 по типам:**

| Тип | IT (mixed-модель, кейс 1) | Сквозной (кейс 2) | Ручной |
|---|---|---|---|
| plain `task` | ✅ | ✅ | ✅ (а) — 3 шага |
| `scriptTask` | ✅ | ✅ | ✅ (б) |
| `businessRuleTask` | ✅ | ✅ | — |
| `sendTask` | ✅ | ✅ | — |
| `manualTask` | ✅ | ✅ | — |
| `receiveTask` | ✅ | ✅ | ✅ (б) |
| `serviceTask` | ✅ (нерегрессия TASK-012) | ✅ | ✅ (в) |
| `userTask` (intact) | ✅ | ✅ | — |

## 8. Дефекты

- **DEF-001 (minor, open)** — модели с `<documentation>` без явного `id` при
  конверсии (пересериализации) дают недетерминированные байты: moddle выдаёт элементу
  `documentation` случайный UUID → редеплой «тех же» XML создаёт новую версию
  (repro: v1 depId 3033 → v2 depId 3036). Функционального влияния нет;
  обход/решение — Q-TEST-01 (рекомендация — принять как остаточный риск с
  документированием в delivery-report round-03). Подробности — `defects.md`.

Открытых blocker/major: **нет**.

## 9. Запущено/остановлено

| Ресурс | Статус |
|---|---|
| Docker-стенд `process-stack` (kafka/model/engine/gateway + сеть `process-stack_process-net`) | был остановлен до тестирования; поднят `docker compose up -d` (4/4 healthy) для ручного сценария (а)/(б)/(в) + repro DEF-001 → **`docker compose down` выполнен** (контейнеры и сеть удалены; подтверждено: `docker ps | grep -c '^process-'` = **0**, `docker network ls | grep -c 'process-net'` = **0**) |
| Образ `net.tyt.process/process-engine:0.0.1-SNAPSHOT` | **пересобран Jib** (round-03; sha256 `StepNormalizationService.class` target == image) — оставлен в daemon (артефакт сборки) |
| Образы `process-model`, `process-gateway` | без изменений (round-02/текущие) — в daemon, как было |
| Временные файлы | `/tmp/opencode/task013-r3/` (BPMN manual-plain/manual-mixed/manual-doc + task-id) и `/tmp/opencode/task-013-verify-r3.log` (результаты извлечены в §2/§5) — **удалены** (`rm -r`/`rm -f`), подтверждено `ls /tmp/opencode` — пусто |
| Embedded Kafka/Tomcat/H2 (IT) | in-JVM, остановлены JUnit-фреймом; maven-процессы завершены (02:54 min) |
| Данные стенда `.data/` (DEC-001) | сохраняются: `manualPlainProc v1` (pi 3007), `manualMixedProc v1` (pi 3017), `manualDocProc v1+v2` (repro DEF-001), run `demoProcess` pi 3025, задачи `a28a5c89-…`, `5ad4b608-…`, `ff035cf0-…` — dev-контур, чистится по необходимости |

## 10. Вердикт

**PASS** — DEC-011 покрыт IT (все типы + сквозной, 5/5) и ручным сценарием (а)
(ключевой: plain-task шаги ждут клик → «ЗАВЕРШЕНО»); нерегрессия process-engine
(TASK-012, 56 IT) и process-model (91 IT) зелёная; verify BUILD SUCCESS;
тсc OK; git-зоны чистые; дефектов blocker/major нет; DEF-001 (minor) — на согласование
менеджеру (Q-TEST-01).
