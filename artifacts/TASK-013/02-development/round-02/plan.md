# Plan: TASK-013, DEVELOPMENT round-02 (причина DELIVERY_REWORK, DEC-009)

- Роль: developer
- Дата: 2026-12-20
- Входы: `04-delivery/round-01/delivery-report.md` (замечания пользователя),
  `00-intake/decisions.md` (DEC-009), `01-architecture/design.md` (рев. 3, §5.3
  state-машина), `00-devops/round-01/runbook.md`, код process-model/process-engine,
  данные стенда `.data/` (H2 движка — определения, Kafka, логи).

## Дефект (отчёт пользователя)

«При создании задачи задача переходит в состояние **НЕ ОПРЕДЕЛЕНО**; в логах
видно, что все шаги проскакивают started - completed». Уточнение: пользователь
запускал **свой процесс** — загруженный в движок ранее, до нормализации TASK-012.

## Задачи раунда (по DEC-009)

| # | Что | Где |
|---|---|---|
| 1 | **Диагностика**: поднять стенд, срепродуцировать дефект, собрать (а) порядок/контент task-events, (б) логи process-model (корреляция/application/WARN-drops), (в) финальное состояние; установить корневую причину из кандидатов A/B/C/D | стенд (docker compose), `.data/logs/*`, API |
| 2 | **Robustness state-машины** (process-model, `TaskEventService`): `COMPLETED` без остаточного активного шага, пришедший после `PROCESS_COMPLETED` (reorder/ретрансляция), НЕ затирает `{completed, «ЗАВЕРШЕНО»}` → no-op без записи в историю (в духе дедуп-early-return); то же для ретрансляций после завершения | `service/TaskEventService.java` |
| 3 | Если корень в (B) (корреляция/формат PROCESS_COMPLETED) — read-compat в пределах контракта | (оказалось: не формат — см. changes.md, корень B') |
| 4 | **Операционно**: зафиксировать «старым определениям — редеплой через UI (GET/POST bpmn)»; на стенде отредеплой затронутые процессы и продемонстрировать старт → шаг ждёт → клик → 200 → продолжение → «ЗАВЕРШЕНО» | API через gateway, `.data/` (H2 движка — данные стенда, не код) |
| 5 | **Unit-тесты**: `TaskEventServiceTest` — COMPLETED после PROCESS_COMPLETED → no-op; дубль COMPLETED после завершения; COMPLETED без активного при НЕЗАВЕРШЁННОМ процессе → по-прежнему `{undefined,…}` | `service/TaskEventServiceTest.java` |
| 6 | Сборка: `./mvnw -B -pl process-model -am test` зелёная; полный `verify` с IT — **НЕ** (IT — за тестировщиком, TESTING round-02) | — |
| 7 | Остановить стенд за собой (`docker compose down`) | — |

## Сценарий диагностики (выполнен)

1. **Стенд**: `docker compose up -d` (к началу раунда стенд уже был поднят —
   Up 14 минут, все healthy; образы process-model/process-gateway — сборка
   тестировщика round-01, process-engine — как есть). Образ process-engine
   проверен: классы совпадают с working tree (TASK-012 `StepNormalizationService`
   + TASK-010 `GlobalActivityNodeEventPublishingBpmnParseListener` на месте) —
   образ актуальный, пересборка не потребовалась.
2. **Определения в БД движка** (`GET /api/v1/processes`): `Process_1` v3
   (resourceName `process.bpmn`, пользовательский) и `sampleProcess` v10
   (resourceName `bpmn/sample-process.bpmn` — **фактически пользовательская
   модификация** classpath-образца: содержит extra-узел `<bpmn:task id="test_id"
   name="test name">`).
3. **BPMN `Process_1`** (`GET /api/v1/processes/Process_1/bpmn`): два plain
   `<bpmn:task>` узла (`test_id`/«test», `test2-id`/«test2»), **никаких
   execution-listener'ов** — ни node-level, ни process-level.
4. **Код движка**: `ProcessCompletionListener` (PROCESS_COMPLETED) регистрируется
   **только** через `camunda:executionListener event="end"
   delegateExpression="${processCompletionListener}"` в XML BPMN на
   `<process>`; глобального process-level parse-listener'а в движке **нет**
   (глобальный parse-listener TASK-010 покрывает только node-level).
5. **Репродукция (старое определение)**: создать задачу → `POST
   /api/v1/processes/Process_1/start` с `taskId` → наблюдать состояние и логи.
6. **Контроль (нормализованное)**: тот же сценарий на `sampleProcess`
   (listener в XML есть, шаг — userTask, ждёт «закончить шаг»).
7. **Операционный демо-редеплой**: GET bpmn `Process_1` → `task → serviceTask`
   (движок при деплое нормализует в `userTask`, `StepNormalizationService`) +
   добавить process-level end-listener (конвенция `sample-process.bpmn`) →
   POST (201, v4) → полный сценарий с кликами.
8. **Live-проверка robustness-фикса**: после «ЗАВЕРШЕНО» опубликовать в
   `task-events` ретрансляцию `COMPLETED` с **новым** CloudEvent.id → ожидать
   no-op (состояние и история не меняются, DEBUG-лог пропуска).

## Порядок работ и затрагиваемые файлы

1. Диагностика (п. 1–4) — код не менялся.
2. Репродукция (п. 5–6) — код не менялся.
3. Фикс `process-model/src/main/java/net/tyt/process/model/service/TaskEventService.java`
   (терминальный guard в `applyProcessEvent` + javadoc).
4. Unit-тесты `process-model/src/test/java/net/tyt/process/model/service/TaskEventServiceTest.java`
   (+4 кейса; существующие — без изменений).
5. `./mvnw -B -pl process-model -am test` (147/147).
6. Jib-пересборка `process-model`, `docker compose up -d --force-recreate
   process-model`, демо-сценарии (п. 7–8).
7. Артефакты round-02, коммит, `docker compose down`.

Зона: process-model main/test (без `*IT.java`); артефакты.

## Дополнение раунда: DEC-010 (решение менеджера по Q-DEV-01, вариант B)

После промежуточного отчёта менеджер принял **DEC-010** (вариант B по
Q-DEV-01) — в этот же раунд, зона расширяется на process-engine
(StepNormalizationService + его unit-тесты):

| # | Что | Где |
|---|---|---|
| 8 | `StepNormalizationService.normalize` гарантирует на каждом `<process>` `camunda:executionListener event="end" delegateExpression="${processCompletionListener}"` (конвенция `sample-process.bpmn`); идемпотентно (идентичный listener — без дубля); покрывает обе точки деплоя (REST + classpath — общий `normalize`); идемпотентность байтов расширена: без serviceTask **и** со всеми listener'ами → исходные байты | `process-engine/src/main/java/.../service/StepNormalizationService.java` |
| 9 | Unit `StepNormalizationServiceTest`: +5 кейсов (listener добавлен; уже есть — без дубля; без serviceTask — всё равно гарантируется; мультипроцессная модель — на каждом; процесс без id — moddle автогенерирует id, listener на каждом). Идемпотентный кейс переделан под расширенную семантику; `ProcessServiceTest.deployProcessDeploysOriginalBytesWhenNoServiceTask(AndListenerPresent)` — модель дополнена вшитым listener'ом | `process-engine/src/test/java/.../service/StepNormalizationServiceTest.java`, `.../ProcessServiceTest.java` |
| 10 | Сборка: `./mvnw -B -pl process-engine -am test` (141/141) и `./mvnw -B -pl process-model -am test` (147/147) — зелёные | — |
| 11 | Стенд: Jib-пересборка `process-engine` (+ process-model с фиксом), `--force-recreate`; **демо DEC-010**: деплой нового определения **без вшитого listener'а** → старт → шаг ждёт → complete-step → `{completed, «ЗАВЕРШЕНО»}`; выдержки логов — self-check.md §4 | стенд |
| 12 | Очистка: `docker compose down`, `rm -rf /tmp/opencode/task013/`; коммит — только свои 5 кодовых файлов + артефакты round-02 | — |

`process-engine/pom.xml` — 0 изменений.
