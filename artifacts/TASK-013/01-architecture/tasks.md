# Tasks: TASK-013 (round-01, **рев. 3** по DEC-005/DEC-006; **рев. 5** —
блок round-03 по DEC-011)

Декомпозиция для реализации. Основание — `design.md` (рев. 3; **рев. 5**
для round-03) и ADR-001..006 (ADR-002/003/005 — рев. 2; ADR-004 —
superseded; ADR-006 — новый, рев. 2 по DEC-006), ADR-007 (DEC-010,
рев. 4), **ADR-008 (DEC-011, рев. 5)**. Изменения рев. 2: сущность/
сервисы трекера → `ProcessStep` / `ProcessStepService`; **состояние
задачи — `ProcessStep{id, name}`** (новая state-машина, `task_state +
state_id`, флаг `acknoledged` по id, `PUT /state` новое тело);
кликабельность — из состояния (поле `hasActiveStep` **снято**);
**обязательное обновление 5 существующих IT** process-model (T-07).
Изменения рев. 3 (DEC-006): **флаг задачи `launchable` → `acknoledged`
— чистое переименование** (логика без изменений: `state.id ==
"initial" && pi == null`; UI-кнопка «Запуск» без изменений) —
затронуты T-04 (DTO/сервис/unit-тесты), T-06 (frontend-тип/проп),
T-07 (ассерты IT по полю флага). **Изменения рев. 5 (DEC-011,
DELIVERY round-02, итерация 2/3)**: «каждый шаг должен останавливаться
и ожидать продолжения по клику» — нормализация расширяется на ВСЕ
task-узлы кроме `userTask` (ADR-008) — новый блок **round-03**
(T-09/T-10/T-11) в конце документа.

Роли: **dev** — разработчик (process-model; process-engine — **не
требуется**, design §2), **fe** — frontend-разработчик (process-ui/
frontend), **test** — тестировщик (`*IT.java`), **devops** — 1 строка
`docker-compose.yml` (T-05, DEC-004). Зоны записи — по AGENTS.md.

## Зависимости

```text
T-01 ──► T-02 ──► T-04          (ProcessStep/репозиторий → state-машина+трекер → оркестрация/DTO)
T-03 ───────────► T-04          (клиент движка → оркестрация)
T-04 ──► T-07                    (endpoint/DTO → IT)
T-02 ──► T-07                    (state-машина → IT)
T-06 — независимо (frontend; контракт зафиксирован в design §5/§10)
T-05 — независимо (devops, DEC-004)
T-07 ──► T-08                    (IT → финальная регрессия/вердикт)
```

---

## Backend (developer — process-model)

### T-01. Сущность `ProcessStep` + репозиторий (ADR-002 рев. 2, DEC-005 п.1)

- Новый `domain/ProcessStep` (таблица `process_step` — конвенция
  snake_case `task`/`task_state`): `id` (UUID, система),
  `processInstanceId` (64, NOT NULL), `stepId` (255, NOT NULL, =
  `taskDefinitionKey`), `stepName` (255, NULL), `activeCount` (int,
  NOT NULL, ≥1), `startedAt` (Instant, NOT NULL), `updatedAt` (Instant,
  NOT NULL); `UNIQUE (process_instance_id, step_id)` + индекс по
  `process_instance_id`.
- Новый `repository/ProcessStepRepository` (Spring Data JPA):
  `findFirstByProcessInstanceIdOrderByStartedAtAscIdAsc(pi)`;
  `findByProcessInstanceIdAndStepId(pi, stepId)`; `@Modifying` JPQL
  атомарные `activeCount = activeCount + 1 / - 1` (декремент — с
  условием `activeCount > 0`); `deleteByProcessInstanceIdAndStepId`;
  `deleteAllByProcessInstanceId`.
- **DoD**: сущность/репозиторий компилируются; контекст поднимается;
  таблица создаётся Hibernate `ddl-auto=update` (миграций нет,
  конвенция ADR-007/DEC-014).

### T-02. `ProcessStepService` + новая state-машина `ProcessStep` в `TaskEventService` (ADR-002/006, DEC-005 п.2, NFR-06)

- Новый `service/ProcessStepService` (конструктор-DI, `@Transactional`
  REQUIRED): `recordStarted(pi, stepId, stepName, now)` (upsert: есть →
  `activeCount+1` + новое имя + `updatedAt`; нет → insert `activeCount=1`
  / `startedAt=now`; unique-конфликт → повтор как инкремент),
  `recordCompleted(pi, stepId)` (`activeCount-1`; 0 → delete; нет →
  no-op + DEBUG), `clearProcess(pi)` (deleteAll); guards blank `pi`/
  `stepId` → no-op.
- **`domain/TaskState`**: `+ String stateId` (колонка `state_id`,
  VARCHAR(255), nullable) — **id** состояния; существующая колонка
  `state` (VARCHAR(100)) — **name** состояния (ProcessStep.name);
  конструкторы/`toDto`/`fromDto` — под новую форму (toDto возвращает
  `dto/ProcessStep` — класс из T-04; при необходимости — временный
  forward-маппинг, синхронизируется в T-04).
- **Системные id состояний** — константы (ADR-006 §1; размещение на
  усмотрение — `TaskProperties`/служебный holder, пакет по конвенции):
  `"initial"`, `"undefined"`, `"completed"`, `"unknown"`.
- **`service/TaskEventService.applyProcessEvent`** — новая state-машина
  (таблица design §5.3, ADR-006 §3), порядок в одной транзакции:
  1. задача → previous → **dedup по `sourceEventId` → early return до
     записей** (трекер и история не повторяются);
  2. `STARTED` (node, непустой `key`): `recordStarted(pi, key, taskName,
     clock.instant())` → append `{key, taskName ?? "! " + key}`;
  3. `COMPLETED` (node, непустой `key`): `recordCompleted(pi, key)` →
     append: первый остаточный
     `findFirstByProcessInstanceIdOrderByStartedAtAscIdAsc(pi)` есть →
     `{stepId, stepName ?? "! " + stepId}`; нет → `{undefined, «НЕ
     ОПРЕДЕЛЕНО»}`;
  4. `PROCESS_COMPLETED`: `clearProcess(pi)` → append `{completed,
     «ЗАВЕРШЕНО»}`;
  5. прочие (`TASK_*`): трекер не меняет → append `{unknown, "! " + key}`;
  6. guards: `pi` blank → трекер не трогает; резервная запись `pi` на
     задачу — без изменений.
- **Unit-тесты**:
  - новый `ProcessStepServiceTest`: insert/инкремент/декремент/удаление/
    no-op/blank-guards (мок репозитория).
  - `TaskEventServiceTest` — обновить конструктор + **новые кейсы
    state-машины**: `STARTED` → `{key, name}`; `STARTED` без имени →
    `{key, "! key"}`; `COMPLETED` без остаточных → `{undefined, «НЕ
    ОПРЕДЕЛЕНО»}`; **`COMPLETED` при остаточном шаге → `{stepIdB,
    nameB}`** (DEC-005, новая семантика); `PROCESS_COMPLETED` →
    `{completed, «ЗАВЕРШЕНО»}` + trекер чист; `TASK_*` → `{unknown,
    "! key"}`, трекер не трогает; **дедупликация → трекер и история НЕ
    повторяются**; `pi=null` → трекер не трогает.
- **DoD**: unit-тесты зелёные; идемпотентность счётчика подтверждена.

### T-03. `ProcessEngineClient` + конфигурация (ADR-001)

Без изменений относительно рев. 1 (имя/контракт те же):
`client/ProcessEngineClient` (`RestClient`, body
`{"step":{"id","name"}}`, исходы `OK`/`INSTANCE_NOT_FOUND`/
`STEP_NOT_FOUND`/`ENGINE_ERROR`/`UNAVAILABLE`; нераспознанный 404 →
`STEP_NOT_FOUND`, R10); `TaskProperties.Engine` (`baseUrl` default
`http://localhost:8082`, таймауты 5 s/10 s); `application.yml` блок
`process-model.engine.*` (env `PROCESS_MODEL_ENGINE_BASE_URL`);
unit-тесты (`ProcessEngineClientTest`, JDK `HttpServer`).
**DoD**: unit-тесты зелёные; контекст стартует без доступного движка.

### T-04. `CompleteStepService` + endpoint + DTO `ProcessStep`/`TaskState` + `acknoledged` + exceptions (ADR-003/006)

- Новый `dto/ProcessStep` (record): `String id` (nullable; на входе
  `PUT /state` — опц., `@Size(max=255)`), `String name`
  (`@NotBlank @Size(max=100)` на входе).
- `dto/TaskState`: `state: ProcessStep` (было `String`);
  `TaskState.toDto`/`fromDto` — финальный маппинг (синхронизация с T-02).
- `dto/Task` — **переименование** поля `launchable` → **`acknoledged`**
  (DEC-006: чистое переименование, логика без изменений; JSON-поле
  `acknoledged`, boxed `Boolean` по конвенции DEC-009);
  `hasActiveStep` не вводится (ADR-004 superseded).
- `service/TaskService`: `isAcknoledged` (переименовано из
  `isLaunchable`, DEC-006) — **`stateId == "initial" &&
  pi == null`** (ADR-006 §4, логика без изменений); `createTask` →
  запись состояния `{initial, <process-model.task.initial-state>}`;
  `changeState` — новое тело `{id?, name}` (append, `seq=max+1`,
  тримминг name до 100, трекер не трогает); `Task.toDto(acknoledged)`
  (параметр переименован, DEC-006).
- Новый `service/CompleteStepService` (T-04): задача (404) → guard
  `pi` (409 `TaskNotInProcessException`) → первый активный
  `ProcessStep` (`startedAt ASC`, ADR-005) (пусто → 409
  `TaskHasNoActiveStepException`) → `ProcessEngineClient` → маппинг:
  `OK` → 200 `Task`; `INSTANCE_NOT_FOUND` → `deleteAllByProcessInstanceId`
  + 409; `STEP_NOT_FOUND` → `deleteByProcessInstanceIdAndStepId` + 409;
  `ENGINE_ERROR` → 502 (`EngineResponseException`); `UNAVAILABLE` → 503
  (`EngineUnavailableException`). HTTP-вызов вне БД-транзакции
  (design §6). Состояние самоисцелением не правится (append-only).
- Новые exception-классы + `GlobalExceptionHandler`: +4 обработчика
  (409/409/503/502, рус. сообщения, единый `ApiError`); валидация
  `PUT /state` — по `ProcessStep` (существующий
  `MethodArgumentNotValidException`-обработчик покрывает).
- `controller/TaskController`: `+ POST /{id}/complete-step` (без тела)
  → 200 `Task`; `PUT /{id}/state` — новое тело; 7 существующих путей —
  без изменений.
- **Unit-тесты**: `CompleteStepServiceTest` (200/404/409×3/502/503,
  выбор цели по `startedAt ASC`, self-healing-вызовы);
  `GlobalExceptionHandlerTest` (+4); `TaskControllerTest` (complete-step
  + `PUT /state` новое тело); `TaskServiceTest` (acknoledged по
  `stateId`: `{initial,…}`+pi=null → true; `{undefined,…}`/
  `{stepA,…}` → false; `createTask` → `{initial, config}`; `changeState`
  новое тело); `TaskStateDtoTest`/`TaskDtoTest` (маппинг `ProcessStep`; `Task` —
   переименование `acknoledged` по DEC-006, включая кейс DEC-009
   boxed-`Boolean` (null при создании));
  ``TaskEntry` без изменений).
- **DoD**: unit-тесты зелёные; контракт §5 design (таблица кодов,
  форма `TaskState`) выполнен; git diff `process-engine/**` — пустой.

---

## DevOps (DEC-004)

### T-05. `docker-compose.yml` — 1 строка env (ADR-001)

Сервис `process-model` → `environment`:
`PROCESS_MODEL_ENGINE_BASE_URL: http://process-engine:8082`.
Остальное — без изменений. **Выполняет devops** (DEC-004; до TESTING).
**DoD**: `docker compose config` валиден; на стенде клик → 200.

---

## Frontend (frontend-разработчик — process-ui/frontend)

### T-06. Кликабельная ячейка «Состояние» + обработчик клика (FR-01/04/05, DEC-001..003, DEC-005 п.3)

- `types/task.ts`: `+ interface ProcessStep { id: string | null; name:
  string }`; `TaskState.state: ProcessStep` (было `string`);
  `StateChangeRequest.state: ProcessStep`;
  `+ const SYSTEM_STATE_IDS: readonly string[] = ['initial',
  'undefined', 'completed', 'unknown']` (со ссылкой на design §5/ADR-006
  §5); `Task.launchable` → **`Task.acknoledged`** (чистое переименование,
   DEC-006).
- `api/tasksApi.ts`: `+ completeStep(id): Promise<Task>` — `POST
  ${TASKS_URL}/{id}/complete-step`, **без тела**, `parseResponse<Task>`;
  `changeState` — тип `StateChangeRequest` с `state: ProcessStep`
  (функция в UI не вызывается — проверено; правка типа только).
- `components/LaunchControl.tsx` (проп `currentState: ProcessStep`;
  `+ processInstanceId`, `completing: boolean`, `onCompleteStep(taskId)`;
  либо вынесенная ячейка при сохранении структуры):
  - текст — **`currentState.name`**;
  - кликабельно при `processInstanceId !== null && currentState.id
    !== null && !SYSTEM_STATE_IDS.includes(currentState.id)` &&
    `!completing` → `<button type="button" className="state-action"
    title="Закончить текущий шаг процесса" aria-label=…>`;
  - `completing` → кнопка `disabled` (приглушение);
  - иначе → `<span className="state-text">` (как сейчас).
  Иконка «Запуск» (поведение — без изменений; проп `launchable` → `acknoledged` — чистое переименование, DEC-006, аналогично передача в `TaskListView.tsx`: `acknoledged={entry.task.acknoledged}`; `App.tsx` — использования флага нет — проверено по коду) — без изменений.
- `App.tsx`: `completingTaskId: string | null`; `onCompleteStep(taskId)`:
  запомнить `prevStateId`/`prevStateName` строки → `setError(null)` →
  busy → `completeStep(taskId)` → при успехе — ожидание смены
  (`listTasks` текущей страницы, ≤10 × 1 s, пока `currentState.state.id`
  И `.name` совпадают с записанными) → `setPage(result)`; при ошибке —
  `setError(err.message)`, `setPage` не сбрасывать; `finally` — сброс
  busy.
- `styles.css`: `+ .state-action` (курсор pointer, hover) + `:disabled`.
- **Проверка**: `npm run build`, `npx tsc --noEmit` (тест-раннера нет —
  vitest не добавляется, NFR-02); ручной сценарий на стенде (клик →
  состояние обновилось; «СОЗДАНА»/«ЗАВЕРШЕНО» — не кликабельны;
  «НЕ ОПРЕДЕЛЕНО» — не кликабельно; ошибка → баннер).
- **DoD**: контракт §5/§10 design; кликабельность — ровно по п. «кликабельно»
  выше; в полёте заблокирована только кликнувшая строка.

---

## Testing (тестировщик)

### T-07. Новые IT + **обязательное обновление существующих IT** (зона `*IT.java`)

Стек — конвенции существующих IT (`@SpringBootTest(RANDOM_PORT)`,
временная H2, JDK `HttpClient`; `@EmbeddedKafka(partitions=1, topics=
"task-events")` где нужны события). process-engine — **не
затрагивается** (его IT без изменений, AC-06).

**Новые IT:**

- `ProcessStepStateIT` (FR-03, ADR-002/006; `@EmbeddedKafka`):
  - `STARTED` → `state = {id: "stepA", name: «Шаг А»}` в
    `GET /api/v1/tasks/{id}` (`currentState`) и `GET /api/v1/tasks`
    (`TaskEntry.currentState`);
  - `STARTED` без имени → `{id: "stepA", name: "! stepA"}`;
  - `COMPLETED` (одиночный) → `{id: "undefined", name: «НЕ ОПРЕДЕЛЕНО»}`;
  - **две ветки** (`stepA` → `stepB`): после `STARTED` обоих —
    `state.id == "stepB"` (последний event); `COMPLETED(stepA)` →
    **`state.id == "stepB"` (остаточный, новая семантика DEC-005)**;
    `COMPLETED(stepB)` → `{undefined,…}`;
  - `PROCESS_COMPLETED` при активных → `{completed, «ЗАВЕРШЕНО»}`;
  - **дедупликация**: повтор `STARTED` (тот же `CloudEvent.id`) →
    дубля нет (единственный последующий `COMPLETED` → `undefined`, т.е.
    `activeCount=1`);
  - **цикл**: `STARTED X` → `COMPLETED X` → `STARTED X` → снова `X`;
  - `TASK_*` → `{unknown, "! key"}`;
  - задача без процесса — `state.id == "initial"` (создание),
    `hasActiveStep`-сигнала нет (клик-сигнал — только из `state.id`);
  - история (GET `/history`) — форма `state: {id, name}` во всех
    записях, append-only порядок.
- `TaskCompleteStepApiIT` (FR-02/05, ADR-001/003/005; фейковый движок —
  JDK `com.sun.net.httpserver.HttpServer`, property
  `process-model.engine.base-url=http://127.0.0.1:{port}`): кейсы
  рев. 1 без изменений (200 + точное тело `{"step":{"id","name"}}`;
  первый по `startedAt` при двух ветках; 404; 400; 409×3 (включая
  self-healing: после 404-движка `state.id` актуализируется событиями /
  повторный клик — 409 без вызова движка; 503; 502) + **новый кейс**:
  после `COMPLETED(A)` из двух веток `state = {B,…}` → клик → в теле
  движка `step.id == "stepB"`.

**Обновление существующих IT (ожидаемое следствие DEC-005, НЕ регрессия
AC-06; R13)** — JSON `state` теперь объект; ассерты
`get("state").asText()` → `get("state").get("name").asText()`, где
нужен id — `get("state").get("id")`; (рев. 3, DEC-006) JSON-поле
флага задачи `launchable` → `acknoledged` (ассерты ①②④⑤;
PersistenceIT флага не использует — проверено):

| # | IT | Что менять |
|---|---|---|
| ① | `TaskApiIT` | все `state.asText()` → `state.name`; `PUT /state` — новое тело `{"state":{"name":"В РАБОТЕ"}}` (и кейс с `id`); 400-кейс валидации — под новое DTO; флаг `launchable` → `acknoledged` (ассерты, DisplayName, кейс «не участвует на входе») |
| ② | `TaskListIT` | `currentState.state` → `state.name` (ассерты полей записи: `state` — объект с `id`/`name`); `get("launchable")`/`hasNonNull("launchable")` → `acknoledged` |
| ③ | `PersistenceIT` | то же: `state.name` (флаг не используется — проверено, изменений по нему нет) |
| ④ | `TaskProcessLinkIT` | то же (ассерты «СОЗДАНА» → `state.name`); флаг `launchable` → `acknoledged` (ассерты + имена методов/DisplayName) |
| ⑤ | `TaskEventConsumerIT` | хелперы `awaitState`/`assertState`/`assertHistoryState` → `state.name`; все ожидаемые тексты — без изменений (маппинг display-совместим, ADR-006 §3); **+ новые кейсы**: `COMPLETED` при остаточной ветке → `state.id` остаточного шага (новое поведение DEC-005); `STARTED` → `state.id == taskDefinitionKey`; флаг `launchable` → `acknoledged` |

Бodies тестов, не зависящие от формы `state`, — без изменений.

**DoD**: новые IT + обновлённые IT зелёные (`mvn -pl process-model -B
verify`); покрытие AC-01..AC-05 зафиксировано в репорте.

### T-08. Финальная регрессия и вердикт (AC-05, AC-06, NFR-01..06)

Без изменений относительно рев. 1 + рев. 2:

- `./mvnw -B verify` (все модули) — BUILD SUCCESS;
- `npx tsc --noEmit` + `npm run build` — без ошибок;
- git diff `process-engine/**`, `process-gateway/**` — **пустые**;
- существующие IT process-model — зелёные **в обновлённом** виде (①..⑤,
  T-07); IT process-engine (TASK-012 «закончить шаг») — без изменений;
- git diff `pom.xml`* / `package.json` — 0 новых зависимостей;
- `docker-compose.yml` — ровно 1 строка (T-05, DEC-004);
- **DoD/вердикт**: тест-репорт с покрытием AC-01..06; дефекты —
  `DEF-…` в `03-testing`.

---

## Round-03 (DELIVERY_REWORK, **DEC-011**: «каждый шаг — wait-state, ждёт клик»; ADR-008, design рев. 5)

Зона round-03: **process-engine** (main + unit), артефакты. process-model,
process-ui, process-gateway, `pom.xml` — **0 изменений**.

Зависимости: `T-09 ──► T-10` (код → unit), `T-09/T-10 ──► T-11` (IT),
`T-11 ──► T-08-обновлённый` (финальная регрессия round-03).

### T-09. Расширение `StepNormalizationService` на ВСЕ task-узлы (developer, ADR-008)

- `process-engine/src/main/java/net/tyt/process/engine/service/
  StepNormalizationService.java`:
  - единый проход по семейству `bpmn:Task`: `model.getModelElementsByType(
    Task.class)` (moddle — **с подтипами**; если семантика API окажется
    другой — `getModelElements()` + `getType().isA("bpmn:task")`);
    отбор — **кроме `UserTask`**: `Task` (plain), `ServiceTask`,
    `ScriptTask`, `BusinessRuleTask`, `SendTask`, `ManualTask`,
    `ReceiveTask`;
  - `replaceWithUserTask` — **обобщить с `ServiceTask` на `Task`**
    (общий код, не копипаст ветки; тело использует только
    `getId/getName/Documentation/parentElement` — всё на `Task`);
  - **не трогать**: `UserTask`; `CallActivity`, `SubProcess`,
    `AdHocSubProcess`, `ImplicitSubProcess`, `Transaction`,
    события/шлюзы/потоки (шаги **внутри** контейнеров — тем же
    проходом по всей модели);
  - camunda-атрибуты реализаций, BPMN-атрибуты (`script`,
    `messageRef`, …) и extension-элементы узла — **не переносятся**
    (правило DEC-001 TASK-012 — без изменений);
  - **условие байтовой идемпотентности расширить**: `serviceTasks.
    isEmpty() && listenersAdded == 0` → `tasksToConvert.isEmpty() &&
    listenersAdded == 0` (модель без task-узлов, требующих конверсии,
    и со всеми process-level listener'ами → исходные байты);
  - DEBUG-лог: счётчик конвертированных узлов (по типам, напр.
    «конвертировано task-узлов: task=1, receiveTask=1») + добавленных
    listener'ов (без PII);
  - javadoc класса/метода — под ADR-008 (перечень, граничные случаи).
- **DoD**: компиляция; поведение `serviceTask` — без изменений
  (нерегрессия TASK-012); обе точки деплоя работают через общий
  `normalize` (без изменений в `ProcessService`/`EngineDeployer`).

### T-10. Unit-тесты расширения нормализации (developer, ADR-008)

`process-engine/src/test/java/.../service/StepNormalizationServiceTest.java`
(+`ProcessServiceTest` при необходимости):

- **каждый тип перечня** конвертируется в `userTask` с тем же
  id/name/documentation, in/out flows + boundary переключены (кейсы:
  plain `Task`, `ScriptTask`, `BusinessRuleTask`, `SendTask`,
  `ManualTask`, `ReceiveTask`; `ServiceTask` — существующие кейсы,
  нерегрессия);
- camunda-атрибуты/extension-элементы **не переносятся** (расширить
  существующий кейс на `ScriptTask` с `script`-содержимым);
- **`UserTask` — не меняется** (id/name/атрибуты intact);
- **`CallActivity`/`SubProcess` — не трогаются**; task-узел **внутри
  subprocess** — конвертируется;
- `ReceiveTask` → `userTask` (решение ADR-008; `messageRef` — не
  переносится);
- **байтовая идемпотентность**: модель только с `userTask` (и
  listener'ами) → исходные байты (`isSameAs`); модель с plain
  `task`/`scriptTask` → пересериализация; повторная нормализация —
  детерминизм (`serializationIsDeterministic` — расширить на
  несколько типов);
- фиксация семантики `getModelElementsByType(Task.class)` (все
  подтипы видны) — явный кейс с 7 типами в одной модели.
- **DoD**: `./mvnw -B -pl process-engine -am test` — зелёный;
  serviceTask-кейсы TASK-012 без изменений и зелёные.

### T-11. IT: все task-типы — wait-state + клик (тестировщик, ADR-008)

Зона: `*IT.java` (process-engine). Расширение существующих IT
(`ProcessCompletionListenerGuaranteeIT`, `StandardStepDeploymentIT`)
или новые IT-классы (на усмотрение, конвенции существующих IT):

- модели с **plain `task`**, `scriptTask`, `businessRuleTask`,
  `sendTask`, `manualTask`, `receiveTask` (по одному узлу на модель
  или комбинированно) → после деплоя: `userTask` (GET bpmn —
  `serviceTask: 0`/`scriptTask: 0`/… + `userTask: N`), **каждый шаг
  ждёт клик** (автозавершения нет), `POST /tasks/{id}/complete-step`
  по каждому → 200 → … → `PROCESS_COMPLETED` → `{completed,
  «ЗАВЕРШЕНО»}` (сквозно, как в round-02);
- `userTask` — без изменений (существующий кейс);
- **нерегрессия TASK-012 — ОБЯЗАТЕЛЬНА**: serviceTask-кейсы
  (`StandardStepDeploymentIT` и др., 15 IT-классов round-02) — без
  изменений, зелёные;
- ручное/демо на стенде — по модели «как из UI» с **plain `task`**
  (кейс пользователя) → «ЗАВЕРШЕНО».
- **DoD**: `./mvnw -B verify` — BUILD SUCCESS (все модули);
  матрица типов в тест-репорте; дефекты — `DEF-…` в `03-testing`.

### T-08 (round-03). Финальная регрессия и вердикт (тестировщик)

T-08 round-02 с уточнениями рев. 5: diff `process-engine/**` — только
файлы DEC-010/DEC-011 (ADR-007/008); нерегрессия IT process-engine
(TASK-012) — **обязательна**; AC-01/AC-02 — в формулировке рев. 5
(§14); ручной сценарий DELIVERY round-03 — по **отредеплоенным**
процессам (R18: включая plain-шаги).

---

## Критерии готовности задачи (сводно)

- `./mvnw -B verify` — BUILD SUCCESS (NFR-01/AC-05);
- `npx tsc --noEmit`, `npm run build` — без ошибок (AC-05);
- git diff: `process-engine/**` — 0; `process-gateway/**` — 0;
  `pom.xml`* / `package.json` — 0 новых зависимостей;
- `docker-compose.yml` — 1 строка (T-05);
- сущность/таблица трекера — `ProcessStep` / `process_step` (DEC-005
  п.1); состояние задачи — `ProcessStep{id, name}` во всех DTO
  (DEC-005 п.2); кликабельность — из состояния (DEC-005 п.3); флаг `acknoledged` (переименован из `launchable`,
  DEC-006 — чистое переименование, логика и кнопка «Запуск» без
  изменений);
- клик UI → движок получает конкретный `step.id`/`step.name` для `pi`
  (AC-02); после успешного клика — не кликабельно (DEC-003);
- артефакты раундов development/frontend/testing заполнены.
