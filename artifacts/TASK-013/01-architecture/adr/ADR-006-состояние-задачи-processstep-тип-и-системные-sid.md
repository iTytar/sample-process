# ADR-006 (TASK-013): состояние задачи — единый тип `ProcessStep{id, name}` (не `String`): шаг процесса для in-process-состояний, системные id для не-шаговых; `launchable` — по `state.id`; кликабельность выводится из состояния (supersedes ADR-004)

- Статус: принято (2026-12-20, основание DEC-005 п.2/п.3 — правки
  пользователя при ARCHITECTURE_APPROVAL, итерация 1/3)
- Ревизии: 1 — 2026-12-20 (действующая)
- Связь: FR-01, FR-04, DEC-001, DEC-003, **DEC-005**, ADR-002/003/005,
  design.md §5, §10; supersedes: ADR-004 (поле `hasActiveStep`);
  суперседирует правило «COMPLETED → всегда «НЕ ОПРЕДЕЛЕНО»» (DEC-020
  TASK-008) для in-process-состояний

## Контекст

DEC-005 п.2: «у задачи есть состояние; вместо строкового `state` оно
должно быть `ProcessStep` (id + имя текущего шага)»; п.3: «клик-
кабельность — из состояния: задача кликабельна, если процесс запущен И
состояние = текущий ожидающий шаг». Пользователь прямо указал пример
формы (единый тип `ProcessStep` на всех этапах) и предвидел затруднение:
«если единый тип ломает что-то существенное (например, initial-state не
является «шагом») — оформи решение с обоснованием (ADR) и пометь, что
это следование намерению DEC-005».

Текущая state-машина process-model (что встраивается):

- `task_state` — append-only: `state` VARCHAR(100) (строка),
  `startedAt`, `seq`, `source_event_id`; запись = одно состояние;
- начальное состояние — конфиг `process-model.task.initial-state`
  (строка, дефолт «СОЗДАНА»);
- маппинг событий: `STARTED`(+имя) → имя; `PROCESS_COMPLETED` →
  «ЗАВЕРШЕНО»; `COMPLETED` → «НЕ ОПРЕДЕЛЕНО» (DEC-020); прочие →
  «! <taskDefinitionKey>»;
- `launchable = (state == initial-state) && processInstanceId == null`
  (DEC-008/ADR-007 TASK-008);
- `PUT /api/v1/tasks/{id}/state` — ручная смена (тело `{"state": "…"}`);
- UI: `TaskEntry.currentState.state` (строка) рендерится в ячейке.

Проблема: не-шаговые состояния («СОЗДАНА», «НЕ ОПРЕДЕЛЕНО»,
«ЗАВЕРШЕНО», fallback «! key») **не являются шагами** — у них нет
BPMN-activity id. Решение: единый тип + **системные id** для не-шаговых
состояний (обоснование ниже).

## Варианты

- **A — единый `ProcessStep{id, name}` на всех этапах; не-шаговые
  состояния — системные id** (выбран, далее по тексту):
  - `initial` — начальное состояние (до запуска): `name` = значение
    конфига `process-model.task.initial-state` (дефолт «СОЗДАНА»),
    `id` = системная константа `"initial"`;
  - `undefined` — «между шагами» (после `COMPLETED`, если других
    активных шагов нет; и в коротком окне до `STARTED` следующего):
    `id = "undefined"`, `name = «НЕ ОПРЕДЕЛЕНО»`;
  - `completed` — процесс завершён: `id = "completed"`,
    `name = «ЗАВЕРШЕНО»`;
  - `unknown` — fallback (`STARTED` без имени / `TASK_*`-события):
    `id = "unknown"`, `name = "! " + taskDefinitionKey` (текст
    отображения **как сейчас**);
  - процессный шаг (в процессе): `id` = `taskDefinitionKey`,
    `name` = `taskName` (или `! key` fallback).
  - Кликабельность = `pi != null && state.id != null &&
    state.id ∉ {initial, undefined, completed, unknown}` — ровно
    DEC-001/DEC-005 п.3 («состояние = текущий ожидающий шаг»);
  - `launchable = (state.id == "initial") && pi == null` — эквивалентно
    старому правилу (см. «launchable» ниже);
  - UI рендерит `state.name` — **отображение без изменений** во всех
    существующих случаях (таблица маппинга ниже).
- **B — `ProcessStep | null` + отдельный `status: string`** для
  не-шаговых. Отклонено: два поля состояния вместо одного — против
  намерения DEC-005 («вместо строки оно должно быть ProcessStep» —
  единое состояние); UI-логика дробится; контракт истории
  усложняется.
- **C — `ProcessStep` только в процессе, `String` до/после**.
  Отклонено: смешанный тип (`state: string | {id,name}`) — хрупкий
  контракт, UI-ветвление; `launchable`/маппинг — по двум схемам.
- **D — расширить `ProcessStep` флагом `system`**. Отклонено:
  отходит от DTO движка `ProcessStep{id, name}` (DEC-005 п.1 «в
  унисон»); лишний член, который UI всё равно должен проверять.

**О «initial-state не является шагом»** (предвидение пользователя):
да, «СОЗДАНА» — не BPMN-узел. Это закрыто в варианте A: id
`"initial"` — **системный**, не activity id; конфиг
`process-model.task.initial-state` сохраняет значение (имя
состояния); намерение DEC-005 соблюдено — состояние задачи стало
однотипным `ProcessStep`, а «не-шаговость» выражается системным id
(обосновано, задокументировано).

**Системные id и коллизии с activity id**: теоретически activity id в
моделлере может совпасть с системным (`"initial"`, `"completed"`, …) —
такой шаг будет отображаться как системное состояние (не кликабелен).
Низкое влияние (демо-контур), зафиксировано как риск R12.

## Решение

**A**.

### 1. Тип и DTO

- Новый `dto/ProcessStep` (record): `String id` (nullable, 1..255 —
  на входе `PUT /state` опционален), `String name`
  (`@NotBlank @Size(max=100)` — на входе; в выходном всегда непусто).
  Имя в унисон с DTO движка (DEC-005 п.1).
- `dto/TaskState`: `state` — **`ProcessStep`** (было `String`):
  `(UUID id, UUID taskId, ProcessStep state, Instant startedAt, Long
  seq)`. JSON:
  ```json
  { "id": "<uuid записи>", "taskId": "<uuid>",
    "state": { "id": "stepA", "name": "Шаг А" },
    "startedAt": "…", "seq": 1 }
  ```
  (`state.id` — `null` для legacy-записей/ручной смены без id, §4.)

### 2. Хранение (`task_state`)

- Колонка `state` (VARCHAR(100), существующая) — теперь хранит
  **`name`** состояния (ProcessStep.name); длина/тримминг — без
  изменений (100, как сейчас).
- **Новая колонка** `state_id` (VARCHAR(255), nullable) —
  **`id`** состояния (ProcessStep.id). Сущность `TaskState` `+
  String stateId`.
- Миграций нет: Hibernate `ddl-auto=update` добавляет колонку
  (конвенция ADR-007/DEC-014). Legacy-строки (существующая `.data/`
  H2): `state_id = null` → JSON `"id": null` → не кликабельны и не
  launchable (безопасно; dev-данные, R12).

### 3. State-машина (маппинг событий → `ProcessStep`)

`TaskEventService.applyProcessEvent` (одна транзакция: трекер ADR-002 +
append состояния; путь дедупликации — без изменений):

| Событие | Трекер (ADR-002) | Новое состояние `ProcessStep` |
|---|---|---|
| создание задачи | — | `{initial, <initial-state из конфига>}` (дефолт «СОЗДАНА») |
| `STARTED` (node, непустой `taskDefinitionKey`) | `recordStarted(pi, key, taskName, now)` | `{key, taskName ?? "! " + key}` |
| `COMPLETED` (node, непустой `key`) | `recordCompleted(pi, key)` | **первый оставшийся активный** (`startedAt ASC`): `{stepId, stepName ?? "! " + stepId}`; **иначе** `{undefined, «НЕ ОПРЕДЕЛЕНО»}` |
| `PROCESS_COMPLETED` | `clearProcess(pi)` | `{completed, «ЗАВЕРШЕНО»}` |
| `TASK_CREATED`/`TASK_COMPLETED`/прочие | не меняет | `{unknown, "! " + key}` |
| `PUT /state` (ручная смена) | не меняет | из тела: `{id?, name}` (name обязателен; id опционален) |
| повтор (`sourceEventId` — дедупликация) | **не повторяет** | **не добавляет** (early return, как сейчас) |

- Отображение (`state.name`) **во всех существующих случаях совпадает
  со старым текстом**: «СОЗДАНА» / имя шага / «! key» / «НЕ
  ОПРЕДЕЛЕНО» / «ЗАВЕРШЕНО». Единственное изменение поведения —
  `COMPLETED` при **остаточных активных шагах** → состояние = остаточный
  шаг, а не «НЕ ОПРЕДЕЛЕНО» (суперседирует DEC-020 для in-process;
  одиночная цепочка — без изменений: остаточных нет → «НЕ
  ОПРЕДЕЛЕНО» до `STARTED` следующего).
- Порядок операций при `COMPLETED`: сначала `recordCompleted`, затем
  чтение остаточного (та же транзакция) → append.

### 4. `launchable`

- Старое: `state == <initial-state> && pi == null` (сравнение строк).
- Новое: **`state.id == "initial" && pi == null`** (системная
  константа; имя из конфига на расчёт не влияет).
- Эквивалентность: новое/изменённое состояние с id ≠ "initial" →
  `launchable=false` (как и старое при ином тексте); начальная запись
  создания → `launchable=true` (как сейчас). Ручная смена
  `PUT /state` с `id="initial"` → `launchable=true` (крайний случай,
  допустим: dev-функция).

### 5. Кликабельность (supersedes ADR-004)

- **`processInstanceId != null && state.id != null &&
  state.id ∉ {initial, undefined, completed, unknown}`** — т.е.
  запущен процесс И состояние = процессный шаг (DEC-001, DEC-005 п.3).
- Отдельного поля `hasActiveStep` **нет** (ADR-004 — superseded):
  источник — состояние; трекер `ProcessStep` (ADR-002) остаётся
  внутренним (цель клика — ADR-005; расхождения окно/гонка — 409 +
  самоисцеление, ADR-003, design §8).
- UI: константа `SYSTEM_STATE_IDS = ['initial', 'undefined',
  'completed', 'unknown']` (зафиксирована в `types/task.ts` со
  ссылкой на design §5).

### 6. Контракт `PUT /api/v1/tasks/{id}/state`

- Тело: `{"state": {"id": "…"(опц.), "name": "…"(обяз., 1..100)}}`
  (было `{"state": "…"}`); ответ 200 — `TaskState` (новая форма);
  400 — валидация (`name` blank / >100; `id` >255; невалидный JSON);
  404 — задача. Запись — append (append-only, `seq = max+1`), трекер не
  меняется.
- Во фронтенде `changeState` **не вызывается** (проверено по коду) —
  правка только типа `StateChangeRequest` (T-06).

### 7. UI-контракт (детали — design §10)

- `types/task.ts`: `interface ProcessStep { id: string | null; name:
  string }`; `TaskState.state: ProcessStep` (было `string`);
  `StateChangeRequest.state: ProcessStep`; константа
  `SYSTEM_STATE_IDS`.
- Отображение: ячейка рендерит **`currentState.state.name`** (как
  сейчас — строка состояния); аффорданс/клик — по п.5.
- `Task` (DTO) — **без новых полей** (план `hasActiveStep` из рев. 1
  снят); `TaskEntry` — без изменений.
- Нерегрессия process-ui: единственные потребители `state` —
  `TaskListView`/`LaunchControl` (ячейка) и `types/task.ts`
  (проверено grep'ом: `changeState` определён, но не вызывается;
  процессная страница `state` не использует).

## Последствия

- Каскад (обязательные обновления, зоны ролей):
  - **developer** (unit, T-02/T-04): `TaskStateDtoTest`,
    `TaskEventServiceTest` (новая state-машина + COMPLETED-остаточный),
    `TaskServiceTest` (launchable по id, createTask {initial}),
    `GlobalExceptionHandlerTest`, `TaskControllerTest` (PUT /state).
  - **tester** (IT, T-07/T-08): **обновление существующих IT** —
    `TaskApiIT`, `TaskListIT`, `PersistenceIT`, `TaskProcessLinkIT`,
    `TaskEventConsumerIT`: JSON-ассерты `state.asText()` →
    `state.name.asText()` + новые кейсы (COMPLETED → остаточный шаг,
    PUT /state новая форма, launchable). Это **ожидаемое следствие
    DEC-005, не регрессия** (аналогично R3 TASK-012).
  - **frontend** (T-06): типы + рендер + кликабельность (п.5, п.7).
- Контракты `task-events` и движка — без изменений (NFR-04).
- AC-01/AC-03 проверяются по новому сигналу (design §14).
