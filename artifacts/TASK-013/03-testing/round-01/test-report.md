# Test-report: TASK-013, TESTING round-01 (T-07 + T-08)

- Роль: tester
- Дата: 2026-12-20
- Основание: `test-plan.md` (этот каталог), design рев. 3, ADR-001..006,
  tasks.md (T-07/T-08)

## Вердикт: **PASS**

Все AC-01..AC-06 подтверждены; `./mvnw -B verify` — BUILD SUCCESS (все
модули, unit + IT + npm build); git-зоны соблюдены; открытых
blocker/major-дефектов нет; ручной UI-сценарий на стенде **пройден**.

---

## 1. Окружение

| Параметр | Значение |
|---|---|
| Java | 25.0.3 LTS (JDK), Maven — wrapper 3.x (`./mvnw`) |
| Spring Boot | 4.2.0 (BOM), Java 21 target |
| IT-механика | `@SpringBootTest(RANDOM_PORT)`, файловый H2 в `@TempDir`, JDK `HttpClient`, `@EmbeddedKafka(partitions=1, topics="task-events")`, фейковый движок — JDK `HttpServer` (0 новых зависимостей) |
| Стенд (ручной сценарий) | docker-compose `process-stack`: `process-kafka` (apache/kafka:3.9.1), `process-model`/`process-engine`/`process-gateway` (0.0.1-SNAPSHOT, Jib); gateway :8080 — same-origin точка (UI + `/api/v1/**`) |
| Образы для стенда | `process-model` — пересобран (Jib, код TASK-013); `process-gateway` — пересобран с `-am` (включая npm-сборку process-ui — новый UI, маркер `state-action` подтверждён в бандле `index-Bv_bBTTZ.css`/`index-4wcAb5pC.js`); `process-engine` — существующий образ (TASK-012, 0 изменений по задаче) |

## 2. Команды и результаты

| # | Команда | Результат |
|---|---|---|
| 1 | `./mvnw -B -pl process-model test-compile` | BUILD SUCCESS (новые + обновлённые IT компилируются) |
| 2 | `./mvnw -B -pl process-model verify -Dit.test='ProcessStepStateIT,TaskCompleteStepApiIT'` (итерация) | **ProcessStepStateIT 13/13, TaskCompleteStepApiIT 12/12** — 0 failures |
| 3 | `./mvnw -B -pl process-model verify -Dit.test='TaskApiIT,TaskListIT,PersistenceIT,TaskProcessLinkIT,TaskEventConsumerIT'` (итерация) | **64/64** (26+13+1+8+16) — 0 failures |
| 4 | `./mvnw -B verify` (все модули, unit + IT + npm) | **BUILD SUCCESS** (03:08 min). process-ui — npm ci + vite build SUCCESS; process-gateway — unit 1 + IT 2; process-model — **unit 143 + IT 89** (25 новых + 64 обновлённых); process-engine — **unit 136 + IT 56** (TASK-012, без изменений, зелёные) |
| 5 | `process-ui/frontend: npx tsc --noEmit` (локальный tsc) | 0 ошибок |
| 6 | `git diff 869dbaa..HEAD -- process-engine process-gateway` | **пусто** (0 изменений TASK-013; 869dbaa — baseline перед DEV_OPS) |
| 7 | `git diff 869dbaa..HEAD -- pom.xml 'process-*/pom.xml' package.json process-ui/package.json process-ui/frontend/package.json` | **пусто** (0 новых зависимостей, NFR-02) |
| 8 | `git diff 869dbaa..HEAD -- docker-compose.yml` | ровно **1 строка T-05**: `PROCESS_MODEL_ENGINE_BASE_URL: http://process-engine:8082` + предсуществующие незакоммиченные строки TASK-010 (logging/томы `.data/logs`) — вошли в коммит `472f0ad` как git-механика (зафиксировано devops R-1 и architect review §5(в), не дефект) |
| 9 | ручной сценарий на стенде (HTTP через gateway :8080) | **пройден** — см. §4 |

Примечание к п.6: working tree несёт **предсуществующие** незакоммиченные
правки TASK-010 в `process-engine/**` (11 файлов) — они **не** относятся к
TASK-013 (проверено: 0 маркеров TASK-013; baseline-сравнение выше).

## 3. Матрица AC-01..AC-06

| AC | Статус | Подтверждение |
|---|---|---|
| AC-01 (кликабельна только при процессе + активном шаге; иначе текст) | ✅ | `ProcessStepStateIT`: state={stepA,…} (не-системный id) после STARTED в `/state` и списке; задача без процесса → {initial,…}; `hasActiveStep` в DTO **нет** (сигнал — только из `state.id`, ADR-004 superseded). Обновлённые ①②④ — форма state/acknoledged. Ручной: «СОЗДАНА» (initial), «НЕ ОПРЕДЕЛЕНО» (undefined), «ЗАВЕРШЕНО» (completed) — системные id → span; {sampleTask,…} + pi → кнопка (UI-бандл с `state-action` отдан gateway) |
| AC-02 (клик → именно текущий шаг; процесс продолжается) | ✅ | `TaskCompleteStepApiIT`: точное тело `{"step":{"id":"stepA","name":"Шаг А"}}` (ровно `step`→{id,name}, без `comment`), путь `POST /api/v1/processes/{pi}/steps/complete`; две ветки → первый по `startedAt` (ADR-005); после COMPLETED(A) → `step.id == stepB` (DEC-005). Ручной: клик → 200, процесс 2601 прошёл sampleTask → test_id → endEvent (PROCESS_COMPLETED) |
| AC-03 (после клика не кликабельно; следующий шаг — кликабельно) | ✅ | `ProcessStepStateIT`: COMPLETED(A) при ветке B → {stepB,…} (кликабельно), COMPLETED(B) → {undefined,…} (текст), PROCESS_COMPLETED при активных → {completed,…} (текст); `TaskCompleteStepApiIT`: retry после 503 → 200; self-heal → повторный клик 409 **без вызова движка**. Ручной: 200 → t=1 s «НЕ ОПРЕДЕЛЕНО», t=2 s «ЗАВЕРШЕНО» (опрос ≤10 s — как в UI, design §10) |
| AC-04 (ошибки видимы; бездействие молча отсутствует) | ✅ | `TaskCompleteStepApiIT`: 404/400/409×3/409-self-heal×2/502 (код 500 в сообщении)/503 — русские сообщения design §5.1, `ApiError` без стектрейсов; ручной: негативный клик → 409 «Активный (ожидающий) шаг не найден: задача {id}», состояние **не изменилось** (seq=6 «ЗАВЕРШЕНО» до и после) |
| AC-05 (сборка) | ✅ | `./mvnw -B verify` — BUILD SUCCESS (все 4 модуля; unit 143+136+1, IT 89+56+2, npm build); `npx tsc --noEmit` — 0 |
| AC-06 (нерегрессия) | ✅ | `git diff 869dbaa..HEAD -- process-engine process-gateway` — пусто; pom/package.json — пусто; docker-compose — 1 строка T-05; IT process-engine TASK-012 (13 классов, 56 тестов) — без изменений, зелёные; IT process-gateway — зелёные; обновлённые ①..⑤ — зелёные в новом формате state (R13 — ожидаемое следствие DEC-005/DEC-006, не регрессия); ручной: start/associate/завершение шага — без изменений контрактов |

## 4. Новые IT (T-07) — 25/25

### `ProcessStepStateIT` (FR-03, ADR-002/006; @EmbeddedKafka) — **13/13**

| Тест | Кейс | Результат |
|---|---|---|
| `usesOnlyFileH2InTempDir` | защитный (H2 в temp, не in-memory/./data) | ✅ |
| `startedEventSetsProcessStepStateInStateEndpointAndList` | STARTED → {stepA, «Шаг А»} в `GET /{id}/state` и `GET /tasks` (`TaskEntry.currentState`); sourceEventId не выводится | ✅ |
| `startedWithoutTaskNameFallsBackToExclamationKey` | STARTED без имени → {stepA, «! stepA»} | ✅ |
| `completedSingleChainMapsToUndefined` | COMPLETED одиночный → {undefined, «НЕ ОПРЕДЕЛЕНО»} | ✅ |
| `parallelBranchesLastStartedBecomesState` | две ветки: после STARTED обоих state.id == stepB | ✅ |
| `completedOfFirstBranchKeepsRemainingStepAsState` | **DEC-005**: COMPLETED(stepA) → остаточный {stepB, «Шаг Б»} | ✅ |
| `completedOfLastBranchFallsBackToUndefined` | COMPLETED(stepB) → {undefined, «НЕ ОПРЕДЕЛЕНО»} | ✅ |
| `processCompletedWithActiveStepsMapsToCompleted` | PROCESS_COMPLETED при активных → {completed, «ЗАВЕРШЕНО»} | ✅ |
| `duplicateStartedEventIsDeduplicatedTrackerCountsOnce` | повтор STARTED (тот же CloudEvent.id) → activeCount==1 (одиночный COMPLETED → undefined), dубля записи нет (seq/история) | ✅ |
| `stepCanBeStartedAgainAfterCompletion` | цикл STARTED X → COMPLETED X → STARTED X → снова {X,…} | ✅ |
| `taskLevelEventMapsToUnknownStateAndDoesNotTouchTracker` | TASK_* → {unknown, «! key»}; трекер не трогает (COMPLETED → undefined) | ✅ |
| `newTaskHasInitialStateWithIdInitial` | без процесса → {initial, «СОЗДАНА»}, acknoledged=true, `hasActiveStep` отсутствует | ✅ |
| `historyCarriesProcessStepShapeInAppendOnlyOrder` | история: 4 записи, все state — {id,name}, seq 1..4, append-only | ✅ |

### `TaskCompleteStepApiIT` (FR-02/05, ADR-001/003/005; фейковый движок JDK HttpServer) — **12/12**

| Тест | Кейс | Результат |
|---|---|---|
| `usesOnlyFileH2InTempDir` | защитный | ✅ |
| `completeStepSendsCurrentStepToEngineAndReturnsTask` | 200 + **точное тело** `{"step":{"id":"stepA","name":"Шаг А"}}` (ровно 2 поля, без comment), путь/метод контракта TASK-012, ответ — Task (acknoledged=false) | ✅ |
| `completeStepWithTwoBranchesSendsFirstStartedStep` | две ветки → цель — первый по startedAt (stepA), не последний | ✅ |
| `completeStepAfterCompletedFirstBranchSendsRemainingStep` | **новый кейс рев. 2 (DEC-005)**: после COMPLETED(A) state={B,…} → клик → в теле движка `step.id == stepB` | ✅ |
| `completeStepForUnknownTaskReturns404` | 404 «Задача не найдена: {id}», движок не вызывался | ✅ |
| `completeStepWithMalformedUuidReturns400` | 400 «Некорректный идентификатор задачи» | ✅ |
| `completeStepForTaskWithoutProcessReturns409` | 409 «У задачи нет запущенного процесса» (TaskNotInProcess) | ✅ |
| `completeStepWithoutActiveStepReturns409` | 409 «Активный (ожидающий) шаг не найден: задача {id}» (TaskHasNoActiveStep) | ✅ |
| `completeStepAfterInstanceNotFoundSelfHealsAndSecondClickSkipsEngine` | 404-инстанс → 409 «Процесс уже завершён или удалён: {pi}» (self-heal `clearProcess`); **повторный клик → 409 без повторного вызова движка** (count==1) | ✅ |
| `completeStepAfterStepNotFoundSelfHealsAndSecondClickSkipsEngine` | 404-шаг → 409 «Шаг уже завершён: {pi}» (self-heal `removeStep`); повторный клик → 409, count==1 | ✅ |
| `completeStepReturns503WhenEngineUnavailable` | 503 «Движок процессов временно недоступен» (разрыв соединения); трекер не повреждён — retry → 200 | ✅ |
| `completeStepReturns502WhenEngineFails` | 502 «Движок процессов вернул ошибку (код 500)» | ✅ |

## 5. Обновлённые существующие IT (①..⑤) — 64/64

Ожидаемое следствие DEC-005/DEC-006 (R13): JSON `state` — объект {id,name},
флаг `launchable` → `acknoledged`. **НЕ регрессия AC-06** — контракты
приведены к согласованному дизайну рев. 3.

| # | IT | Что изменено | Результат |
|---|---|---|---|
| ① | `TaskApiIT` | `state.asText()` → `state.name` (+ассерты `state.id`: initial); `PUT /state` — новое тело `{"state":{"name":"…"}}`; новый кейс `putStateWithStateIdStoresStateId` (с id); 400 под новое DTO (`state.name` пуст → 400; объект `state` отсутствует → 400); `launchable` → `acknoledged` (3 теста, имена, DisplayName; «возврат в СОЗДАНА» — теперь с id=initial по ADR-006 §4) | **26/26** ✅ |
| ② | `TaskListIT` | `currentState.state` → объект {id,name} (ассерты isObject/name/id); `launchable` → `acknoledged` (ассерты + DisplayName) | **13/13** ✅ |
| ③ | `PersistenceIT` | `state.name` (+`state.id`: «initial»/null); `PUT /state` — новое тело; флаг не использовался — проверено, изменений по нему нет | **1/1** ✅ |
| ④ | `TaskProcessLinkIT` | «СОЗДАНА» → `state.name` (+`state.id`); `launchable` → `acknoledged` (ассерты, имена методов, DisplayName, javadoc); кейс «возврат {initial, СОЗДАНА} + pi!=null → acknoledged=false» (guard по pi) | **8/8** ✅ |
| ⑤ | `TaskEventConsumerIT` | хелперы `awaitState`/`assertState`/`assertHistoryState` → `state.name` (все ожидаемые тексты — без изменений, display-совместимо ADR-006 §3); `launchable` → `acknoledged` (ассерт + javadoc); **новые кейсы**: `startedEventCarriesTaskDefinitionKeyAsStateId` (STARTED → state.id == taskDefinitionKey + резервная запись pi), `completedWithRemainingBranchKeepsRemainingStepAsState` (DEC-005: COMPLETED при остаточной ветке → state.id == «stepB», ожидание по seq). **Статус чужих правок TASK-010: сохранены** (taskName-кейсы, 7-арг `TaskEventPayload`, read-compat `taskStatus`, INFO-лог-кейсы) — откат не выполнялся, мои правки добавлены поверх; конфликтов/пересечений hunks нет (0 маркеров TASK-013 в чужих hunk'ах и наоборот) | **16/16** (14 прежних + 2 новых) ✅ |

Bodies тестов, не зависящие от формы `state`, — без изменений.

Итого IT process-model в `verify`: **89** (25 новых + 64 обновлённых) —
0 failures.

## 6. Ручной UI-сценарий на стенде (FR-01/04/05, AC-01/03) — **ПРОЙДЕН**

Стенд поднят по runbook `00-devops/round-01/runbook.md`: образы
`process-model`/`process-gateway` пересобраны (Jib; gateway — с npm-сборкой
нового UI), `docker compose up -d` — все 4 сервиса healthy (kafka, model,
engine, gateway). Действия — HTTP через gateway :8080 (same-origin пути,
ровно те, что шлёт UI; «клик» = `POST /api/v1/tasks/{id}/complete-step`
без тела — вызов `completeStep` из `api/tasksApi.ts`).

| Шаг | Действие | Ожидание | Факт | Статус |
|---|---|---|---|---|
| 0 | `GET /` (UI) | новый UI-бандл | `index-4wcAb5pC.js`/`index-Bv_bBTTZ.css`, в CSS класс `.state-action` (курсор/hover) | ✅ |
| 1 | `POST /api/v1/tasks` — создать задачу | 201, acknoledged=true | 201, `acknoledged=true`, pi=null | ✅ |
| 2 | состояние до запуска | «СОЗДАНА» — **не кликабельна** (span) | currentState = {id:**initial**, name:«СОЗДАНА»}, pi=null → системный id, pi=null → UI: span | ✅ |
| 3 | запустить процесс (UI-сценарий: `POST /processes/sampleProcess/start` {taskId} → 202; associate → 409 — событие уже записало pi резервной записью, ADR-007 §5.5, защита AC-08) | процесс запущен | 202, processInstanceId=2601; pi=2601 на задаче (резервная запись) | ✅ |
| 4 | опрос ≤10 s (как UI, design §10) | состояние = имя шага, **кликабельно** | t=1 s: currentState = {id:**sampleTask**, name:«Sample auto task (demo)»}, pi=2601 → не-системный id + pi → UI: кнопка `state-action` | ✅ |
| 5 | **КЛИК**: `POST /api/v1/tasks/{id}/complete-step` (без тела) | 200; движок завершил текущий шаг | 200; у движка `POST /processes/2601/steps/complete` (sampleTask) | ✅ |
| 6 | опрос ≤10 s (UI-опрос) | состояние обновилось | t=1 s: {undefined, «НЕ ОПРЕДЕЛЕНО»} (COMPLETED); t=2 s: {**completed**, «ЗАВЕРШЕНО»} (PROCESS_COMPLETED) — **не кликабельно** (системный id) | ✅ |
| 7 | история задачи | append-only, все state — {id,name} | 6 записей seq 1..6: {initial,СОЗДАНА} → {sampleTask,…} → {undefined,НЕ ОПРЕДЕЛЕНО} → {test_id,testname} → {undefined,НЕ ОПРЕДЕЛЕНО} → {completed,ЗАВЕРШЕНО} (test_id — авто-шаг задеплоенной версии процесса v10, см. примечание) | ✅ |
| 8 | негатив: повторный клик при завершённом процессе (UI — баннер ошибки) | 409 + видимое сообщение; состояние **не** меняется | 409 «Активный (ожидающий) шаг не найден: задача {id}»; seq=6 «ЗАВЕРШЕНО» до и после — без изменений (append-only) | ✅ |
| 9 | «ЗАВЕРШЕНО»/«НЕ ОПРЕДЕЛЕНО»/«СОЗДАНА» — кликабельны? | нет (текст) | state.id ∈ {completed, undefined, initial} — системные → UI: span (условие кликабельности design §10) | ✅ |

Примечание к шагу 7: в H2 движка задеплоена модельлер-версия процесса
`sampleProcess` v10 (через UI-моделлер до задачи): `start → sampleTask
(userTask, wait-state) → test_id (обычный task, «test name», завершается
автоматически) → end`. После клика процесс корректно прошёл остаток цепи —
подтверждает AC-02 «процесс продолжается».

## 7. НFR-проверки (T-08)

| NFR | Проверка | Результат |
|---|---|---|
| NFR-01 | `./mvnw -B verify` + `npx tsc --noEmit` + `npm run build` (в составе verify) | ✅ зелёные |
| NFR-02 | `git diff 869dbaa..HEAD -- pom.xml* package.json*` — пусто; фейковый движок — JDK `HttpServer` (0 зависимостей) | ✅ |
| NFR-03 | `git diff 869dbaa..HEAD -- process-gateway/**` — пусто; путь `complete-step` под существующим `Path=/api/v1/**`; ручной сценарий — same-origin через gateway | ✅ |
| NFR-04 | `git diff 869dbaa..HEAD -- process-engine/**` — пусто; тело к движку ровно `{"step":{"id","name"}}` (IT); IT TASK-012 — без изменений | ✅ |
| NFR-05 | зоны: создано/изменено только `*IT.java` (7 файлов process-model) и `artifacts/TASK-013/03-testing/round-01/**`; src/main, process-ui/src, pom.xml, docker-compose — **не тронуты**; коммиты не делаются (менеджер) | ✅ |
| NFR-06 | дедуп-кейс IT (activeCount==1) + unit `TaskEventServiceTest.deduplicationSkipsTrackerAndHistory` (в составе verify) | ✅ |

## 8. Дефекты

Открытых blocker/major/minor — **нет** (см. `defects.md`).

## 9. Наблюдения (не дефекты TASK-013)

1. **Гонка start/associate (предсуществующая семантика)**: движок публикует
   STARTED почти мгновенно → резервная запись pi (ADR-007 §5.5) успевает
   раньше UI-вызова `associateTaskProcess` → associate 409
   «Задача уже в процессе». Защищающее поведение корректно (задача
   привязана, запуск не дублируется), но в UI модал запуска может показать
   ошибку (AC-07 — модал с ошибкой). Поведение введено в TASK-008 (ADR-007),
   TASK-013 его не меняет. Рекомендация менеджеру: при докоммите TASK-010/
   следующей задаче рассмотреть идемпотентный 200 при 409-associate
   (не блокирует TASK-013).
2. **Данные стенда**: в H2 движка — модельлер-версия `sampleProcess` v10 с
   дополнительным авто-шагом `test_id`; в H2 модели — задачи стенда
   (вкл. «Ручной сценарий TASK-013»). Данные в `.data/` сохраняются (DEC-001) —
   на стенде допустимо.
3. **Working tree**: предсуществующие незакоммиченные правки TASK-010
   (process-engine/**, TaskEventConsumerIT-смежные файлы, root) — не
   затронуты тестировщиком; сравнение зон выполнено по baseline 869dbaa.

## 10. Запущено/остановлено

| Ресурс | Запущено | Остановлено |
|---|---|---|
| Docker-образы (Jib) | `net.tyt.process/process-model:0.0.1-SNAPSHOT` (пересобран), `net.tyt.process/process-gateway:0.0.1-SNAPSHOT` (пересобран с `-am`, npm-сборка process-ui) | образы оставлены в docker daemon (артефакт сборки, как до раунда — образы уже существовали) |
| Контейнеры `process-kafka`, `process-model`, `process-engine`, `process-gateway` (compose `process-stack`) | `docker compose up -d` для ручного сценария | **`docker compose down`** — контейнеры и сеть `process-stack_process-net` удалены; `docker ps` — 0 process-контейнеров (стенд возвращён в исходное состояние — был остановлен до тестирования) |
| Файловые БД `.data/h2`, `.data/kafka`, `.data/logs` | использовались стендом | не удалялись (постоянные данные DEC-001, были до раунда) |
| Временные файлы | `/tmp/opencode/task-013-verify.log` (лог verify) | **удалён** после извлечения результатов в отчёт |
| Встроенные Kafka/HTTP-серверы IT | in-JVM (embedded broker, фейковый движок, Tomcat) | остановлены JUnit-фреймом (`@AfterAll`/shutdown) — проверено: 0 остаточных процессов |

## 11. Итог

- AC-01..AC-06: **6/6 подтверждены**.
- Новые IT: **25/25** (ProcessStepStateIT 13, TaskCompleteStepApiIT 12).
- Обновлённые IT: **64/64** (① 26, ② 13, ③ 1, ④ 8, ⑤ 16; чужие правки
  TASK-010 в ⑤ сохранены).
- `./mvnw -B verify`: **BUILD SUCCESS** (process-ui npm build; gateway 1u+2i;
  model 143u+89i; engine 136u+56i).
- `npx tsc --noEmit`: 0 ошибок.
- Ручной сценарий на стенде: **пройден** (все 9 шагов, негатив — 409 +
  состояние без изменений).
- Git-зоны: соблюдены; дефектов нет; вопросов менеджеру (блокирующих) — нет.

**Вердикт: PASS** → DELIVERY (T-07/T-08 закрыты).
