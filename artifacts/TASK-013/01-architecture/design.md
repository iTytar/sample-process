# Design: TASK-013 — кликабельное состояние задачи: завершение текущего шага процесса по клику (UI → model → engine)

- Роль: architect
- Раунд: 01 (рев. 5 — DESIGN_REVISION по DEC-011, DELIVERY_REWORK
  round-03)
- Ревизия: **5** (2026-12-20; действующая)
- Входы: `00-intake/requirements.md` (FR-01..05, NFR-01..06, AC-01..06),
  `00-intake/decisions.md` (DEC-001..003 — обязательны; **DEC-004** —
  Q-ARCH-01 закрыт: строка env — devops-шаг; **DEC-005** — правки
  пользователя при согласовании, итерация 1/3; **DEC-006** — правка
  пользователя при согласовании, итерация 2/3: переименование флага
  задачи `launchable` → `acknoledged`; **DEC-009** — замечания
  пользователя DELIVERY round-01 (DELIVERY_REWORK); **DEC-010** —
  решение менеджера по Q-DEV-01 round-02, вариант B: нормализатор
  process-engine гарантирует process-level end-listener'а),
  `01-architecture/approval.md` (CHANGES_REQUESTED, итерации 1 и 2),
  `01-architecture/design.md` рев. 1 + ADR-001..005, контекст TASK-012
  (`artifacts/TASK-012/01-architecture/design.md` рев. 2:
  `POST /api/v1/processes/{pi}/steps/complete` → 204/400/404, топик
  `step-completions`, wait-state-нормализация, `task-events`
  `STARTED`/`COMPLETED`/`PROCESS_COMPLETED` с `processInstanceId`/
  `taskDefinitionKey`/`taskName`), код `process-model`
  (`kafka/TaskEventConsumer`, `service/TaskEventService`,
  `service/TaskService`, `controller/TaskController`, `domain/Task`,
  `domain/TaskState`, `dto/Task`, `dto/TaskState`, `dto/TaskEntry`,
  `exception/GlobalExceptionHandler`, `TaskProperties`,
  `application.yml`, IT), `process-engine` (`dto/ProcessStep`,
  `service/StepCompletionService`, `controller/ProcessController`),
  `process-ui/frontend` (`components/TaskListView.tsx`,
  `components/LaunchControl.tsx`, `types/task.ts`, `api/tasksApi.ts`,
  `App.tsx`), `process-gateway` (`gateway-routes.yml`),
  `docker-compose.yml`, `references/stacks/java-spring.md`,
  `references/stacks/frontend-react.md`, `project-rules`
- Статус: **SYNCED** — синхронизация рев. 4 по итогам ARCHITECTURE_REVIEW
  round-02 (APPROVED, `round-02/review.md`): DEC-009 (терминальный guard
  state-машины) + DEC-010 (process-engine в scope — гарантия
  process-level завершающего listener'а в нормализации, ADR-007)

## История ревизий

- **Ревизия 1** (2026-12-20): исходный дизайн (DEC-001..003). ADR-001..
  005: трекер `ActiveProcessStep`, сигнал `hasActiveStep` в DTO задачи,
  клик → `POST /api/v1/tasks/{id}/complete-step` → REST движка.
  Согласование (итерация 1): **запрошены изменения** (DEC-005).
- **Ревизия 2** (2026-12-20, основание **DEC-005**):
  1. Сущность трекера переименована `ActiveProcessStep` →
     **`ProcessStep`**, таблица `active_process_step` →
     `process_step` (ADR-002 рев. 2; в унисон с DTO
     `ProcessStep{id, name}` движка, DEC-005 п.1).
  2. **Состояние задачи — не `String`, а `ProcessStep{id, name}`**
     (ADR-006, новый): единый тип состояния на всех этапах;
     не-шаговые состояния — системные id
     (`initial`/`undefined`/`completed`/`unknown`), имена — как текущие
     тексты (UI-отображение без изменений); новая state-машина
     (таблица §5.3), `COMPLETED` → «НЕ ОПРЕДЕЛЕНО» только при
     отсутствии остаточных активных шагов, иначе → оставшийся активный
     шаг; `launchable = state.id=="initial" && pi==null`;
     `PUT /state` — тело `{"state":{"id?","name"}}`.
  3. **Кликабельность — из состояния** (ADR-006 п.5):
     `pi != null && state.id != null && state.id ∉ системных` —
     **отдельное поле `hasActiveStep` не вводится** (ADR-004 —
     superseded); `Task` (DTO) — без новых полей.
  4. ADR-003 рев. 2 (контракт `complete-step` без изменений, имена/
     сообщения приведены), ADR-005 рев. 2 (правило выбора без изменений,
     проверка совместимости с новой формой), tasks.md — под рев. 2
     (включая **обязательное обновление существующих IT** process-model
     под новый формат `state`).
  Без изменений: ADR-001 (канал REST модель→движок), процесс-engine и
  process-gateway — 0 изменений (NFR-03/04).
- **Ревизия 3** (2026-12-20, основание **DEC-006**):
  1. Флаг задачи **`launchable` → `acknoledged`** — **чистое
     переименование** (уточнение пользователя: логика вычисления БЕЗ
     изменений — начальное состояние + процесс не запущен, т.е. по
     рев. 2: `state.id == "initial" && processInstanceId == null`;
     UI-кнопка «Запуск» и её поведение — БЕЗ изменений).
  2. Затронуто: process-model (DTO `Task` — JSON-поле `acknoledged`,
     `TaskService.isAcknoledged`, `Task.toDto(acknoledged)`, unit-тесты),
     frontend (`types/task.ts` — `Task.acknoledged`;
     `components/LaunchControl.tsx` — проп `acknoledged`;
     `components/TaskListView.tsx` — передача пропа; `App.tsx` —
     использования флага нет — проверено по коду), IT process-model —
     ассерты по полю флага (`TaskApiIT`, `TaskListIT`,
     `TaskProcessLinkIT`, `TaskEventConsumerIT`; PersistenceIT — без
     флага — проверено).
  Всё остальное — без изменений относительно рев. 2 (состояние =
  `ProcessStep`, ADR-001..006, API `complete-step`, канал REST).
- **Ревизия 4** (2026-12-20, основание **DEC-009** + **DEC-010**;
  синхронизация в рамках ARCHITECTURE_REVIEW round-02, DELIVERY_REWORK):
  1. **DEC-009 — терминальный guard state-машины** (§5.3, §8):
     `COMPLETED` (с ключом или без) и повторный `PROCESS_COMPLETED`,
     пришедшие ПОСЛЕ применения `PROCESS_COMPLETED` (последняя запись
     append-only истории задачи — `stateId == "completed"`), → **no-op**:
     без записи в трекер, без append в историю, без резервной записи
     `pi` (в духе дедуп-early-return, до всех записей) — «ЗАВЕРШЕНО» не
     затирается «НЕ ОПРЕДЕЛЕНО» при reorder/ретрансляции. Обоснование
     маркера и остаточное ограничение (двойной reorder — поздний
     `STARTED`, затем поздний `COMPLETED` того же шага; R14) — §5.3/§15.
  2. **DEC-010 — process-engine теперь В SCOPE** (изменение scope,
     решение менеджера по Q-DEV-01 round-02, вариант B; **ADR-007**,
     новый): `StepNormalizationService.normalize` гарантирует на каждом
     `<process>` `camunda:executionListener event="end"`
     `delegateExpression="${processCompletionListener}"` (конвенция
     `sample-process.bpmn`) — публикация `PROCESS_COMPLETED` становится
     свойством любого деплоя (REST `ProcessService.deployProcess` +
     classpath-автодеплой `EngineDeployer` — общая точка
     нормализации); идемпотентно (идентичный listener — без дубля;
     чужие listener'ы не мешают); идемпотентность «исходные байты»
     расширена: без `serviceTask` **и** со всеми process-level
     listener'ами. `process-engine/pom.xml` — 0 изменений (moddle-API —
     существующая зависимость).
  3. **NFR-04/AC-06 уточнены**: process-engine — с изменениями
     (аддитивные, контракт TASK-012 наружу — без изменений);
     **нерегрессия IT process-engine (TASK-012) — ОБЯЗАТЕЛЬНА**
     (TESTING round-02); process-gateway — 0 изменений (без изменений).
  4. Риски: +R14 (остаточный двойной reorder — принят), +R15
     (операционно: определениям, задеплоенным до нормализации
     TASK-012/DEC-010, нужен редеплой через UI/API), +R16 (DEC-010
     меняет нормализованные байты моделей без listener'а → новая версия
     определения при редеплое; дублей версий нет —
     `enableDuplicateFiltering`).
  Без изменений относительно рев. 3: ADR-001..006 (суперседирующих
  правок нет — ADR-007 новый), API `complete-step`, состояние =
  `ProcessStep`, канал REST, UI.
- **Ревизия 5** (2026-12-20, основание **DEC-011** — замечания
  пользователя DELIVERY round-02, итерация 2/3; DESIGN_REVISION,
  следующая DELIVERY-итерация (round-03) — финальная):
  1. **DEC-011 — «каждый шаг должен останавливаться и ожидать
     продолжения по клику на состояние»**: нормализация
     (TASK-012/DEC-010) конвертировала **только `serviceTask`** →
     `userTask`; прочие task-узлы (plain `bpmn:task` из палитры
     bpmn.io, `scriptTask`, `businessRuleTask`, `sendTask`,
     `manualTask`, …) Camunda **автозавершает** — такие шаги
     «проскакивают» started→completed без ожидания клика (диагноз —
     `02-development/round-02/plan.md`, корень B′). Решение
     (**ADR-008**, новый): **расширить нормализацию на ВСЕ task-
     подобные узлы** — любой элемент семейства `bpmn:Task`, **кроме
     `userTask`** → `userTask` (id/name/documentation, in/out
     flows, boundary — та же механика, что для `serviceTask`; camunda-
     атрибуты реализаций и extension-элементы не переносятся — как
     сейчас). **Точный перечень** (BPMN 2.0, наследники `bpmn:task`
     в camunda moddle): конвертируются `Task` (plain), `ServiceTask`
     (уже TASK-012 — нерегрессия), `ScriptTask`, `BusinessRuleTask`,
     `SendTask`, `ManualTask`, `ReceiveTask` (**решение: конвертируется**
     — в движке нет message-инфраструктуры, клик работает только
     через tasklist `taskService.complete`; иначе процесс зависнет
     на ожидающем-сообщение шаге навсегда — ADR-008 «Граничные
     случаи»); **остаётся как есть**: `UserTask` (нативный wait-state
     + задача в tasklist — единственный тип, который завершает
     `StepCompletionService`). **Не трогать (не task-узлы)**:
     `CallActivity` (нативный wait-state на вызываемый процесс),
     `SubProcess`/`AdHocSubProcess`/`ImplicitSubProcess`/`Transaction`
     (контейнеры; шаги **внутри** контейнеров нормализуются тем же
     проходом — `getModelElementsByType` по всей модели),
     события/шлюзы/потoki.
  2. **Механика** (§3/§4.3): общий код (не копипаст
     serviceTask-ветки) — единый проход по элементам семейства
     `Task` (moddle — с подтипами), `replaceWithUserTask`
     обобщён с `ServiceTask` на `Task`; **байтовая идемпотентность
     расширена**: модель без task-узлов, требующих конверсии, **и**
     со всеми process-level listener'ами → исходные байты (условие
     `serviceTasks.isEmpty()` → `tasksToConvert.isEmpty()`).
  3. **Последствия**: (а) UI-редактор — **без изменений**
     (пользователь рисует любые task-типы, бэк нормализует); (б) demo
     `sampleProcess` — без изменений (`serviceTask` уже в перечне);
     (в) IT — расширение `ProcessCompletionListenerGuaranteeIT`/
     `StandardStepDeploymentIT` (модели с plain task/`scriptTask`/…
     → нормализованы + ждут клик + `PROCESS_COMPLETED`; T-11);
     (г) **нерегрессия TASK-012 (serviceTask-кейсы) — обязательна**;
     (д) **операционно (повторно)**: ВСЕМ определениям с
     non-userTask task-узлами нужен редеплой — **включая
     отредеплоенные в round-02 с plain-шагами** (R18).
  4. **AC-01/AC-02 уточнены** (§14): ЛЮБОЙ task-узел задеплоенной
     модели → wait-state (`userTask`) → клик по состоянию
     продолжается; AC-06 — diff engine: только файлы
     DEC-010/DEC-011. Риски: +R17 (семантика `receiveTask`), +R18
     (повторный редеплой round-03).
  Без изменений относительно рев. 4: process-model (state-машина,
  терминальный guard DEC-009), API `complete-step`, ADR-001..007,
  UI, gateway.

---

## 1. Контекст и цели

Текущее состояние (после TASK-012, DONE) — без изменений относительно
рев. 1 §1, дополнительно для рев. 2:

- **Состояние задачи** в process-model — строка `task_state.state`
  (VARCHAR(100)), append-only история; маппинг событий: `STARTED` → имя
  шага, `COMPLETED` → «НЕ ОПРЕДЕЛЕНО» (DEC-020), `PROCESS_COMPLETED` →
  «ЗАВЕРШЕНО», прочие → «! <key>»; начальное состояние — конфиг
  `process-model.task.initial-state` («СОЗДАНА»);
  `acknoledged = state==initial && pi==null (флаг переименован из
   `launchable` в рамках этой задачи, DEC-006 — чистое переименование)`; UI рендерит строку.
- **DEC-005** требует: (1) трекер — `ProcessStep`; (2) состояние задачи
  — `ProcessStep{id, name}` (шаг, а не произвольная строка); (3)
  кликабельность — из состояния.

Цели (FR-01..05, DEC-001..003, DEC-005, DEC-006):

1. Ячейка «Состояние» кликабельна **только** у задач с
   `processInstanceId != null` **и** состоянием = текущий ожидающий шаг
   (DEC-001 + DEC-005 п.3).
2. По клику модель завершает у движка **конкретный** активный шаг
   (`processInstanceId` + `step.id`/`step.name`; UI id шага не знает —
   DEC-002).
3. Модель отслеживает активные шаги по `task-events`, идемпотентно
   (NFR-06); **состояние задачи = текущий шаг** (`ProcessStep`,
   DEC-005 п.2).
4. После успешного клика — не кликабельно: в полёте — блокировка;
   после обновления — только если процесс ждёт на шаге (DEC-003).
5. Ошибки — видимы в UI (FR-05).

---

## 2. Границы решения и что вне scope

Входит:

- `process-model/src/main/**` (зона разработчика):
  - `domain/ProcessStep` (новая сущность, таблица `process_step`) +
    `repository/ProcessStepRepository`;
  - `service/ProcessStepService` (операции трекера);
  - `service/TaskEventService` — новая state-машина `ProcessStep`
    (ADR-006 §3) + хук трекера в `applyProcessEvent`;
  - `domain/TaskState` — `+ stateId` (колонка `state_id`, nullable);
    `state` (колонка, VARCHAR(100)) — теперь **name** состояния;
  - `dto/ProcessStep` (новый record `{id, name}`), `dto/TaskState`
    (`state: ProcessStep`), `dto/Task` — **без изменений** (поле
    `hasActiveStep` из рев. 1 **снято**);
  - `service/TaskService` — `acknoledged` по `stateId == "initial"`
    (ADR-006 §4), `createTask` → `{initial, <config>}`, `changeState`
    (новое тело), маппинг `toDto`;
  - `service/CompleteStepService` (новый) + `client/ProcessEngineClient`
    (новый, ADR-001) + `TaskProperties.Engine` (рев. 1 — без изменений);
  - `controller/TaskController` — `+ POST /{id}/complete-step`
    (ADR-003); `PUT /{id}/state` — новое тело (ADR-006 §6);
  - `exception/` — +4 exception + обработчики (409/409/502/503),
    валидация `PUT /state` по новому DTO;
  - `resources/application.yml` — блок `process-model.engine.*`
    (рев. 1 — без изменений).
- `process-model/src/test/**` (кроме `*IT.java`): unit-тесты (T-02..T-04,
  T-06 — см. tasks.md) + **round-02 (DEC-009)**: `TaskEventServiceTest`
  (+4 кейса терминального guard'а — 19→23).
- **`process-engine` (round-02, **DEC-010** — изменение scope, ранее
  «0 изменений»):**
  - `service/StepNormalizationService` — гарантия process-level
    завершающего listener'а на каждом `<process>` (ADR-007, рев. 4);
  - `src/test/**`: `StepNormalizationServiceTest` (+5 кейсов DEC-010 —
    9→14; 1 идемпотентный кейс расширен), `ProcessServiceTest` (1 кейс
    дополнен вшитым listener'ом — расширенная идемпотентность);
  - `pom.xml` — **0 изменений** (moddle-API — существующая зависимость).
- **`process-engine` (round-03, **DEC-011** — расширение
  нормализации, ADR-008):**
  - `service/StepNormalizationService` — конверсия **всех** task-
    узлов, кроме `userTask`, в `userTask` (перечень и граничные
    случаи — ADR-008, §3/§4.3 ниже); обобщение `replaceWithUserTask`
    на `Task`; расширение условия байтовой идемпотентности;
  - `src/test/**`: `StepNormalizationServiceTest` (+кейсы на все типы
    перечня, `userTask`/`callActivity`/`subProcess` — не трогаются,
    идемпотентность — T-09/T-10), `ProcessServiceTest` при
    необходимости (T-09);
  - `pom.xml` — **0 изменений**.
- `process-ui/frontend` (зона frontend): `types/task.ts`
  (`ProcessStep`, `TaskState.state: ProcessStep`, `StateChangeRequest`,
  `SYSTEM_STATE_IDS`, **`Task.acknoledged`** — переименование из
  `Task.launchable`, DEC-006), `api/tasksApi.ts` (`completeStep`, тип
  `changeState`), `components/LaunchControl.tsx` (+`TaskListView.tsx` —
  кликабельная ячейка по `state.id`, рендер `state.name`, `App.tsx`
  (busy/ошибки/ожидание/обновление), `styles.css`.
- Зона тестировщика: **новые** IT process-model + **обязательное
  обновление существующих IT** под новый формат `state` (T-07/T-08,
  список — tasks.md).
- `docker-compose.yml` — 1 строка env (T-05, **devops** — DEC-004).

**Не меняется (0 изменений):**

- **process-gateway** — 0 изменений (путь `complete-step` под
  существующим `Path=/api/v1/**` → model);
- контракты TASK-012 наружу (REST API, `task-events`) — без изменений
  (NFR-04 в части контракта; см. ниже — DEC-010);
- контракты `task-events` и TASK-012;
- CRUD задач, детали задачи, BPMN-визуализация (вне scope intake);
- канал модель→движок (ADR-001, REST) и правило выбора шага (ADR-005,
  первый по `startedAt ASC`) — без изменений по DEC-005.

Вне scope: state-машина **сверх** перетипизации состояния (события
по-прежнему единственные источники состояний; клик запись состояния не
добавляет); комментарии/история кликов.

---

## 3. Архитектурные соображения

- **Состояние задачи = шаг** (DEC-005, ADR-006): единый тип
  `ProcessStep{id, name}` на всех этапах жизненного цикла; не-шаговые
  состояния — системные id с текущими именами (отображение UI — без
  изменений). Состояние и «цель клика» сходятся: после каждого события
  отображённый шаг = первый остаточный по `startedAt ASC` = цель
  следующего клика (ADR-005 рев. 2).
- **Кликабельность — функция состояния** (ADR-006 п.5): никакого
  дополнительного флага — `pi != null && state.id ∉ системных`;
  трекер `ProcessStep` (ADR-002) остаётся внутренним механизмом
  (выбор цели клика + самоисцеление).
- **Модель — единый «мозг» шага процесса задачи** (DEC-002): UI шлёт
  команду без параметров; модель знает `pi` и активный шаг.
- **Канал модель→движок — существующий REST TASK-012** (ADR-001):
  синхронный, детализированные ошибки (FR-05), 0 новых зависимостей;
  **рев. 4 (DEC-010)**: движок меняется **аддитивно** — только
  механизм нормализации (см. следующий пункт), REST-контракт наружу —
  без изменений.
- **Гарантия `PROCESS_COMPLETED` для любого деплоя** (DEC-010,
  ADR-007, рев. 4): `PROCESS_COMPLETED` публикуется process-level
  `camunda:executionListener event="end"` `${processCompletionListener}`
  на `<process>`; ранее listener регистрировался **только** вшитым в
  XML → определения без него (в т.ч. созданные в UI и старые
  до-нормализационные) никогда не публиковали `PROCESS_COMPLETED`
  (корневая причина дефекта DELIVERY round-01, B′). Нормализатор теперь
  **гарантирует** listener на каждом `<process>` при любом деплое
  (общая точка `normalize` для REST и classpath-автодеплоя) — финал
  «ЗАВЕРШЕНО» гарантирован движком, ручное вшивание XML не требуется.
- **Все task-узлы — единый wait-state, «каждый шаг ждёт клик»**
  (DEC-011, **ADR-008**, рев. 5): механизм «закончить шаг»
  (`StepCompletionService`, TASK-012) завершает шаг только как
  **задачу tasklist** (`taskService.complete`) — это работает
  исключительно для `userTask`. Camunda **автозавершает** прочие
  task-узлы (plain `bpmn:task`, `scriptTask`, `businessRuleTask`,
  `sendTask`, `manualTask`), а `receiveTask` ждёт **сообщение**,
  которого в движке нет (message-API отсутствует). Поэтому
  нормализатор при любом деплое конвертирует **любой элемент
  семейства `bpmn:Task` кроме `userTask`** → `userTask` (id/name/
  documentation, in/out flows, boundary — та же механика, что для
  `serviceTask` в TASK-012; camunda-атрибуты реализаций и
  extension-элементы — не переносятся). Единый проход (moddle
  `getModelElementsByType(Task.class)` — с подтипами), один
  `replaceWithUserTask(model, Task)`; **не трогать**: `UserTask`
  (нативный wait-state), `CallActivity`/`SubProcess`/
  `AdHocSubProcess`/`ImplicitSubProcess`/`Transaction` (не task-
  узлы; шаги **внутри** контейнеров — тем же проходом),
  события/шлюзы/потоки. Перечень конвертируемых типов (BPMN 2.0,
  наследники `bpmn:task`): **`Task` (plain), `ServiceTask`,
  `ScriptTask`, `BusinessRuleTask`, `SendTask`, `ManualTask`,
  `ReceiveTask`** (решение по `ReceiveTask` — ADR-008: конвертируется,
  т.к. без message-инфраструктуры и tasklist-задачи клик по такому
  шагу невозможен — 404 `ActiveStepNotFound`, процесс зависнет).
  UI-редактор — без изменений (рисует любые task-типы, бэк
  нормализует); demo `sampleProcess` — без изменений.
  **Байтовая идемпотентность**: без task-узлов, требующих конверсии,
  **и** со всеми process-level listener'ами → исходные байты.
- **Минимум новых элементов**: `RestClient` (spring-web),
  `@ConfigurationProperties`, `GlobalExceptionHandler`/`ApiError`,
  H2+Hibernate (`ddl-auto=update` — без SQL-миграций: новая таблица
  `process_step` и новая колонка `task_state.state_id` создаются
  автоматически).

---

## 4. Компоненты и их ответственность

### 4.1 process-model (main)

| Компонент | Ответственность | Изменения |
|---|---|---|
| `domain/ProcessStep` (новый) | Строка трекера активного шага: `id` (UUID, система), `processInstanceId` (64), `stepId` (255, = `taskDefinitionKey`), `stepName` (255, NULL), `activeCount` (int ≥1), `startedAt` (первый `STARTED`), `updatedAt`; `UNIQUE(process_instance_id, step_id)`, индекс по `process_instance_id` (ADR-002 рев. 2) | **новый** (T-01) |
| `repository/ProcessStepRepository` (новый) | `findFirstByProcessInstanceIdOrderByStartedAtAscIdAsc(pi)`; `findByProcessInstanceIdAndStepId`; атомарные `@Modifying` JPQL `activeCount ± 1`; `deleteByProcessInstanceIdAndStepId`; `deleteAllByProcessInstanceId` | **новый** (T-01) |
| `service/ProcessStepService` (новый) | `recordStarted(pi, stepId, stepName, now)`, `recordCompleted(pi, stepId)`, `clearProcess(pi)` (ADR-002; `@Transactional` REQUIRED — в транзакции вызывающего) | **новый** (T-02) |
| `service/TaskEventService` | **Новая state-машина `ProcessStep`** (ADR-006 §3, таблица): append состояния `{id, name}` + операции трекера в одной транзакции; `COMPLETED` → остаточный активный шаг / «НЕ ОПРЕДЕЛЕНО»; дедупликация по `sourceEventId` — без изменений (early return до записей) | **правка** (T-02) |
| `domain/TaskState` | `+ String stateId` (колонка `state_id` VARCHAR(255), nullable) — **id** состояния; `state` (существующая колонка VARCHAR(100)) — **name** состояния (ProcessStep.name, тримминг 100 — как сейчас); `toDto`/`fromDto` — под `ProcessStep` | правка (T-04) |
| `dto/ProcessStep` (новый) | `record(String id, String name)` — в унисон с DTO движка (DEC-005 п.1): `id` — nullable (на входе `PUT /state` опционален, 1..255), `name` — `@NotBlank @Size(max=100)` на входе | **новый** (T-04) |
| `dto/TaskState` | `state: ProcessStep` (было `String`); JSON: `{"id","taskId","state":{"id","name"},"startedAt","seq"}` | правка (T-04) |
| `dto/Task` | **переименование** поля `launchable` → **`acknoledged`** (DEC-006: чистое переименование, логика без изменений, ADR-006 §4; JSON-поле `acknoledged`, boxed `Boolean` по конвенции DEC-009); поле `hasActiveStep` из рев. 1 не вводится (ADR-004 superseded) | переименование (T-04) |
| `service/TaskService` | `isAcknoledged` — **`stateId == "initial" && pi == null`** (ADR-006 §4); `createTask` → состояние `{initial, <initial-state>}`; `changeState` — новое тело `{id?, name}` (append, `seq=max+1`, трекер не трогает); `Task.toDto(acknoledged)` — параметр переименован (DEC-006), `hasActiveStep` не вводится | правка (T-04) |
| `service/CompleteStepService` (новый) | Оркестрация клика (ADR-003): задача → guard `pi` → первый активный шаг (ADR-005, трекер `ProcessStep`) → `ProcessEngineClient` → маппинг исходов + самоисцеление трекера по 404 (состояние самоисцелением **не** правится — append-only; актуализируется событиями) | **новый** (T-04) |
| `client/ProcessEngineClient` (новый) | REST-вызов движку `POST {base}/api/v1/processes/{pi}/steps/complete` (тело `{"step":{"id","name"}}`); исход: `OK`/`INSTANCE_NOT_FOUND`/`STEP_NOT_FOUND`/`ENGINE_ERROR`/`UNAVAILABLE` (ADR-001, без изменений) | **новый** (T-03) |
| `TaskProperties` | подгруппа `Engine` (base-url/таймауты — рев. 1, без изменений); **системные id состояний** — константы: `"initial"`, `"undefined"`, `"completed"`, `"unknown"` (ADR-006 §1; не конфигурируются) | +константы (T-02) |
| `controller/TaskController` | `+ POST /{id}/complete-step` (без тела) → 200 `Task`; `PUT /{id}/state` — новое тело; 7 существующих путей — без изменений | правка (T-04) |
| `exception/*` | `+TaskNotInProcessException` (409), `+TaskHasNoActiveStepException` (409), `+EngineUnavailableException` (503), `+EngineResponseException` (502) + обработчики (без изменений с рев. 1); валидация `PUT /state` — по `ProcessStep` | расширение (T-04) |
| `resources/application.yml` | `process-model.engine.*` (рев. 1, без изменений); `process-model.task.initial-state` — **сохраняет значение** (имя начального состояния; id — системная константа `"initial"`, ADR-006 §1) | 0 |

### 4.2 process-ui/frontend

| Компонент | Изменения |
|---|---|
| `types/task.ts` | `+ interface ProcessStep { id: string | null; name: string }`; `TaskState.state: ProcessStep` (было `string`); `StateChangeRequest.state: ProcessStep`; `+ const SYSTEM_STATE_IDS: readonly string[] = ['initial','undefined','completed','unknown']` (зафиксировано ADR-006 §5); `Task.launchable` → **`Task.acknoledged`** (чистое переименование, DEC-006) | (T-06) |
| `api/tasksApi.ts` | `+ completeStep(id): Promise<Task>` (без тела, рев. 1); `changeState` — тип тела `StateChangeRequest` с `state: ProcessStep` (функция в UI не вызывается — проверено) | (T-06) |
| `components/LaunchControl.tsx` (+`TaskListView.tsx`) | Ячейка «Состояние»: текст — **`currentState.state.name`**; кликабельна (`<button class="state-action">`, курсор/hover, `title="Закончить текущий шаг процесса"`) при **`task.processInstanceId !== null && state.id !== null && !SYSTEM_STATE_IDS.includes(state.id)`** && не busy; иначе — `<span>` (как сейчас). Busy — `disabled` + приглушение. Иконка «Запуск» — без изменений (взаимно исключается: `acknoledged` требует `pi == null`; проп `launchable` → `acknoledged` (чистое переименование, DEC-006), аналогично передача в `TaskListView.tsx` (`acknoledged={entry.task.acknoledged}`); поведение кнопки без изменений) | (T-06) |
| `App.tsx` | `completingTaskId` (busy); `onCompleteStep`: запомнить `prevState` (`state.id`+`state.name`) строки → `completeStep(id)` → при успехе — ожидание смены состояния (≤10 × 1 s по `listTasks`: `currentState.state.id`/`.name` отличаются от запомненных) → refresh; при ошибке — `setError(msg)` (существующий error-блок), refresh **не** сбрасывать; `finally` — сброс busy | (T-06) |
| `styles.css` | `+ .state-action` (курсор/hover-аффорданс) + `:disabled` | (T-06) |

### 4.3 process-engine / process-gateway / docker-compose

- **process-engine (рев. 4, DEC-010 — В SCOPE, ADR-007; рев. 5,
  DEC-011 — расширение нормализации, ADR-008):**

| Компонент | Ответственность | Изменения |
|---|---|---|
| `service/StepNormalizationService` | Нормализация BPMN перед деплоем: **(рев. 5, DEC-011, ADR-008) конверсия ВСЕХ task-узлов, кроме `userTask`, в `userTask`** — единый проход по семейству `bpmn:Task` (moddle `getModelElementsByType(Task.class)` — с подтипами): `Task` (plain), `ServiceTask`, `ScriptTask`, `BusinessRuleTask`, `SendTask`, `ManualTask`, `ReceiveTask` → `userTask` с тем же id; копируются `name` и `documentation`; in/out `sequenceFlow` и boundary-события переключаются; camunda-атрибуты реализаций и extension-элементы узла **не переносятся** (DEC-001 TASK-012 — правило без изменений); `replaceWithUserTask` обобщён с `ServiceTask` на `Task` (общий код, не копипаст); `UserTask`, `CallActivity`, `SubProcess`/`AdHocSubProcess`/`ImplicitSubProcess`/`Transaction` — **не трогать**; **+ гарантия process-level завершающего listener'а на каждом `<process>` (DEC-010, ADR-007)**: `ensureProcessCompletionListeners`/`hasProcessCompletionListener` (без дубля, чужие не мешают); идемпотентность байтов: без task-узлов, требующих конверсии, **и** со всеми listener'ами → исходные байты (расширено в рев. 5); DEBUG-лог: счётчик конвертированных узлов (по типам) + добавленных listener'ов | правка (round-02) + правка (round-03, T-09) |
| `ProcessService.deployProcess` / `EngineDeployer` (classpath-автодеплой) | — (обе точки деплоя вызывают общий `normalize` — **без изменений**) | 0 |
| `pom.xml` | moddle-API (`org.camunda.bpm.model.bpmn`) — уже в зависимостях (TASK-012) | 0 |

- **process-gateway — 0 изменений** (NFR-03).
- **`docker-compose.yml`** — 1 строка env `PROCESS_MODEL_ENGINE_BASE_URL:
  http://process-engine:8082` у `process-model` — **выполняет devops**
  (DEC-004, T-05).

---

## 5. API-контракт

### 5.1 Новый эндпоинт «завершить текущий шаг задачи» (ADR-003, без изменений с рев. 1)

`POST /api/v1/tasks/{id}/complete-step` — **без тела**.

| Ситуация | Код | Сообщение |
|---|---|---|
| Задача с id не найдена | 404 | существующий |
| Некорректный UUID в пути | 400 | существующий |
| `task.processInstanceId == null` | 409 | «У задачи нет запущенного процесса» |
| Трекер `ProcessStep` пуст по `pi` | 409 | «Активный (ожидающий) шаг не найден: задача {id}» |
| Движок: нет инстанса (404) — после самоисцеления | 409 | «Процесс уже завершён или удалён: {pi}» |
| Движок: нет шага с `id` (404) — после самоисцеления | 409 | «Шаг уже завершён: {pi}» |
| Движок прочие 4xx/5xx | 502 | «Движок процессов вернул ошибку (код {status})» |
| Движок недоступен (соединение/таймаут) | 503 | «Движок процессов временно недоступен» |

Успех — **200** + `Task`. Повторный вызов законен (FR-05); двойной
эффект исключён (§8).

### 5.2 Состояние задачи в DTO (ADR-006) — **изменено в рев. 2**

`TaskState` (ответы `GET /api/v1/tasks` (`TaskEntry.currentState`),
`GET /{id}/state`, `GET /{id}/history`, `PUT /{id}/state`):

```json
{ "id": "…", "taskId": "…",
  "state": { "id": "stepA", "name": "Шаг А" },
  "startedAt": "…", "seq": 1 }
```

- `state.id` — activity id (`taskDefinitionKey`) для процессных шагов;
  системные id для не-шаговых (`initial`/`undefined`/`completed`/
  `unknown`); **`null`** — legacy-записи (старые строки `task_state`
  без колонки `state_id`) и ручная смена `PUT /state` без `id`.
- `state.name` — текст отображения (1..100).
- `Task` (DTO) — **переименование поля** `launchable` → `acknoledged` (DEC-006, чистое переименование, логика — ADR-006 §4); id/name шага наружу **только** через
  состояние; отдельного `hasActiveStep` нет — ADR-004 superseded).

### 5.3 State-машина (ADR-006 §3) — **изменено в рев. 2**

| Событие/действие | Новое состояние `ProcessStep` | Отображение (`name`) |
|---|---|---|
| создание задачи | `{initial, <initial-state>}` | «СОЗДАНА» (как сейчас) |
| `STARTED` (node, `key`) | `{key, taskName ?? "! " + key}` | имя шага / «! key» (как сейчас) |
| `COMPLETED` (node, `key`) | остаточный активный шаг (первый по `startedAt ASC`): `{stepId, stepName ?? "! " + stepId}`; **иначе** `{undefined, «НЕ ОПРЕДЕЛЕНО»}` | имя остаточного шага / «НЕ ОПРЕДЕЛЕНО» (одиночная цепочка — как сейчас; параллельные ветки — **новое**: ранее «НЕ ОПРЕДЕЛЕНО») |
| `PROCESS_COMPLETED` | `{completed, «ЗАВЕРШЕНО»}` | «ЗАВЕРШЕНО» (как сейчас) |
| `TASK_*`/прочие | `{unknown, "! " + key}` | «! key» (как сейчас) |
| `PUT /state` | `{id?, name}` из тела | `name` |
| дедупликация (`sourceEventId`) | не добавляется | — (как сейчас) |
| **терминальный guard** (рев. 4, **DEC-009**): `COMPLETED` (с ключом или без) либо повторный `PROCESS_COMPLETED`, если **последняя запись append-only истории задачи — `stateId == "completed"`** (процесс уже завершён) | **no-op**: состояние остаётся `{completed, «ЗАВЕРШЕНО»}`; **запись в историю не добавляется**, трекер и резервная запись `pi` не меняются | — |

`COMPLETED` → «НЕ ОПРЕДЕЛЕНО» всегда (DEC-020 TASK-008) —
**суперседировано** для in-process-состояний (DEC-005): одиночная
цепочка — поведение идентично; параллельные ветки — состояние =
остаточный ожидающий шаг (исправление потенциального нарушения
DEC-001 рев. 1: процесс ждал, а «НЕ ОПРЕДЕЛЕНО» было не кликабельно).

**Терминальный guard (рев. 4, DEC-009)** — правило robustness,
введённое после DELIVERY round-01 (корневая причина дефекта — B′:
`PROCESS_COMPLETED` отсутствовал у старых определений; закрыт DEC-010;
guard закрывает класс сценариев reorder/ретрансляции независимо):

- **Позиция**: в `applyProcessEvent` — **после** дедуп-блока (по
  `sourceEventId` — первая линия), **до** вычисления перехода и всех
  записей (в духе дедуп-early-return): без append в историю, без
  операции трекера, без резервной записи `pi`; возврат — DTO последней
  записи.
- **Маркер завершённости** — «последняя запись истории
  `stateId == "completed"`» (читается в той же транзакции).
  Обоснование: без новой сущности/колонки; `stateId == "completed"`
  пишется только `PROCESS_COMPLETED`/ручным `PUT /state`; при
  применении `PROCESS_COMPLETED` уже выполнен `clearProcess(pi)` —
  остаточного активного шага по этому pi быть не может (задача ↔
  процесс 1:1).
- **Не ломает** штатные переходы: незавершённый процесс → `COMPLETED`
  без остаточного шага по-прежнему append'ит `{undefined, «НЕ
  ОПРЕДЕЛЕНО»}` (unit-кейс негативной границы); новый запуск
  (повторный `STARTED` после `{completed,…}`) не блокируется.
- **Ограничение (принято, R14)**: двойной reorder — поздний `STARTED`
  (записал шаг-состояние поверх «ЗАВЕРШЕНО»), затем поздний `COMPLETED`
  того шага — guard не срабатывает (последнее состояние уже не
  «completed») → финал «НЕ ОПРЕДЕЛЕНО». Вероятность низка (два
  последовательных нарушения порядка в одной партиции); при
  необходимости — отдельный completion-трекер (новая ревизия).

### 5.4 `PUT /api/v1/tasks/{id}/state` (ADR-006 §6) — **изменено в рев. 2**

Тело: `{"state": {"id": "…"(опц., 1..255), "name": "…"(обяз., 1..100)}}`
(было `{"state": "…"}`); 200 — `TaskState` (новая форма); 400 —
валидация; 404 — задача. Append-only (`seq = max+1`), трекер не
изменяется. Во фронтенде `changeState` не вызывается (проверено) —
правка типа только.

### 5.5 Без изменений

`POST /api/v1/tasks` (201), `GET /api/v1/tasks` (200, `TaskPage`),
`GET /{id}` (200), `GET /{id}/history` (200), `GET /{id}/state` (200),
`POST /{id}/process` (200/404/409). Контракты движка TASK-012 — без
изменений (NFR-04). Выходной вызов model→engine — ADR-001 (без
изменений).

---

## 6. Модель данных, миграции, транзакционные границы

- **Новая таблица** `process_step` (process-model, H2): `id` UUID PK;
  `process_instance_id` VARCHAR(64) NOT NULL (индекс); `step_id`
  VARCHAR(255) NOT NULL; `step_name` VARCHAR(255) NULL; `active_count`
  INT NOT NULL (≥1); `started_at`/`updated_at` TIMESTAMP(9) NOT NULL;
  `UNIQUE (process_instance_id, step_id)`.
- **Изменение таблицы** `task_state`: **новая колонка** `state_id`
  VARCHAR(255), nullable (id состояния); существующая колонка `state`
  VARCHAR(100) — **сохраняется** и теперь хранит **name** состояния.
- **Миграций/скриптов БД нет** (конвенция ADR-007/DEC-014): Hibernate
  `ddl-auto=update` создаёт `process_step` и добавляет `state_id` при
  старте (в т.ч. на существующей файловой H2 из `.data/`). Legacy-
  строки: `state_id = null` → JSON `"id": null` → не кликабельны, не
  acknoledged (R12).
- **Транзакционные границы**: `applyProcessEvent` — одна транзакция
  (задача + dedup + операции трекера + append состояния + резервная
  запись `pi`); `CompleteStepService` — readOnly-чтение → HTTP вне
  транзакции → self-heal write-транзакция при 404; engine —
  `taskService.complete()` (без изменений).
- **Concurrent-доступ** к трекеру: атомарные JPQL-инкременты (защита от
  lost update, ADR-002).

---

## 7. Последовательность по сценариям

Примечание (рев. 5, DEC-011, ADR-008): в задеплоенной модели **любой
task-узел** (plain `task`, `serviceTask`, `scriptTask`,
`businessRuleTask`, `sendTask`, `manualTask`, `receiveTask`) —
`userTask` (wait-state) после нормализации; шаг всегда представлен
задачей tasklist, клик — `taskService.complete` (механика §7.1
независима от исходного типа узла).

### 7.1 Основной: клик → шаг завершён → процесс продолжается

```text
UI (кнопка «Состояние», state = {stepA, «Шаг А»})     process-model          process-engine         Kafka
      |  POST /api/v1/tasks/{id}/complete-step (без тела)        |                |                 |
      |  [cell disabled, busy]                                   |                |                 |
      |  1. задача (pi)  2. первый активный ProcessStep (startedAt ASC)          |                 |
      |  3. POST /api/v1/processes/{pi}/steps/complete {"step":{"id","name"}} -->|                |
      |                                                          |                | taskService.complete()
      |                                                          |                | publish: COMPLETED(A)
      |<--- 200 Task --------------------------------------------|<--- 204 ------|   (+ STARTED(B) / PROCESS_COMPLETED)
      |  [UI: ожидание смены currentState.state (≤10×1s)]        |     publish --->|                 |
      |                                                          |<-- consumer: COMPLETED(A) → трекер −A,
      |                                                          |    state: остаточный шаг (B) / «НЕ ОПРЕДЕЛЕНО»
      |                                                          |<-- consumer: STARTED(B) → state {B, «…»} /
      |<--- listTasks: currentState.state = {B,…} или {completed,…}              |                 |
      |  [UI: cell кликабельна, только если pi != null && state.id не системный] |                 |
```

### 7.2 Ошибка: движок недоступен — 503, error-блок, повторный клик
(как в рев. 1 §7.2).

### 7.3 Гонка: процесс уже завершён внешним REST/топиком TASK-012 —
409 + самоисцеление трекера; события `COMPLETED`/`PROCESS_COMPLETED`
актуализируют состояние (`{completed, «ЗАВЕРШЕНО»}`) → cell не
кликабельна (как в рев. 1 §7.3; состояние — по ADR-006).

---

## 8. Идемпотентность, дедупликация и гонки (NFR-06)

Таблица рев. 1 §8 сохраняется с двумя уточнениями рев. 2:

- **Дедупликация Kafka** — без изменений: early return по
  `sourceEventId` **до** операций трекера **и** до append состояния
  (счётчик и история не дублируются).
- **Терминальный guard** (рев. 4, DEC-009): после дедупа —
  `COMPLETED`/повторный `PROCESS_COMPLETED` при последнем состоянии
  `stateId == "completed"` → no-op (правило и обоснование — §5.3);
  дедупликация по `sourceEventId` остаётся первой линией, guard ловит
  reorder/ретрансляцию с **новым** `sourceEventId`.
- **Окно «состояние-шаг, но трекер пуст»** (события ещё не пришли /
  потеря `STARTED`): клик → 409 «Активный шаг не найден» (+ при 404
  движка — самоисцеление); состояние актуализируется событиями; UI —
  видимая ошибка + обновление (FR-05). Состояние **append-only** —
  самоисцелением не правится (ADR-003).
- Прочие сценарии (двойной клик, multi-instance, цикл, `COMPLETED`
  раньше `STARTED`, каскадное удаление инстанса, restart модели) —
  как в рев. 1 §8 (без изменений); отображение — через `state.name`.

**Самоисцеление** при 404 движка (без изменений с рев. 1):
`INSTANCE_NOT_FOUND` → `deleteAllByProcessInstanceId(pi)`;
`STEP_NOT_FOUND` → `deleteByProcessInstanceIdAndStepId(pi, stepId)`;
WARN-лог.

---

## 9. Безопасность и разграничение доступа

- Аутентификация — вне scope. Секретов нет (base-url — служебный
  адрес, ADR-001).
- Валидация: UUID в пути (400, существующий); `PUT /state` —
  `ProcessStep` (`name` `@NotBlank @Size(100)`; `id` опц.
  `@Size(255)`); `complete-step` — без тела.
- Ошибки наружу — без стектрейсов (существующий
  `GlobalExceptionHandler`).
- Логи — без PII/секретов (taskId, pi, stepId, stepName, статусы).

---

## 10. UI-состояния (process-ui)

| Состояние | Рендер | Переходы |
|---|---|---|
| Не кликабельно (`pi == null` или `state.id == null` или `state.id` системный) | `<span class="state-text">{state.name}</span>` + иконка «Запуск» по `acknoledged` | — |
| Кликабельно (`pi != null && state.id != null && !SYSTEM_STATE_IDS.includes(state.id)`) | `<button class="state-action">{state.name}</button>` (курсор/hover, `title="Закончить текущий шаг процесса"`) | клик → «В полёте» |
| **В полёте** (`completingTaskId === task.id`) | та же кнопка `disabled` + приглушение (только эта строка) | 200 → «Ожидание»; 4xx/5xx → «Ошибка» |
| **Ожидание событий** (после 200) | busy: опрос текущей страницы (`listTasks`) ≤10 × 1 s, пока `currentState.state.id` **и** `.name` совпадают с записанными до клика | смена → refresh → «Обновлено»; тайм-аут → refresh как есть |
| **Ошибка** (409/502/503/сеть) | `setError(ApiError.message)` (существующий error-блок); строка не меняется, cell кликабельна (FR-05) | клик → «В полёте» |
| **Обновлено** | по данным: `{completed,…}` → текст (DEC-003); остаточный/следующий шаг → кнопка (AC-03); «НЕ ОПРЕДЕЛЕНО» → текст | — |

Примечания: polling — 1 запрос на тик (текущая страница); пер-задача
busy; новых npm-зависимостей и тест-раннера нет (NFR-02; проверки —
`tsc`/`build`/ручной сценарий).

---

## 11. Конфигурация и зависимости

### 11.1 `application.yml` (process-model)

```yaml
process-model:
  kafka:
    topic: task-events          # без изменений
  task:
    initial-state: СОЗДАНА      # без изменений (имя начального состояния,
                                # ADR-006 §1: id = "initial" — константа)
  engine:                       # НОВОЕ (ADR-001, рев. 1 — без изменений)
    base-url: ${PROCESS_MODEL_ENGINE_BASE_URL:http://localhost:8082}
    connect-timeout: 5s
    read-timeout: 10s
```

### 11.2 `docker-compose.yml` — 1 строка (T-05, **devops** — DEC-004)

```yaml
process-model:
  environment:
    PROCESS_MODEL_ENGINE_BASE_URL: http://process-engine:8082
```

### 11.3 Зависимости (NFR-02) — без изменений с рев. 1: 0 новых Maven/
npm-зависимостей (`process-model/pom.xml`, `package.json` — без
изменений).

---

## 12. Наблюдаемость

Без изменений с рев. 1 §12 (логи `CompleteStepService`,
`ProcessStepService` (DEBUG), `ProcessEngineClient`, существующие логи
consumer/service), с именем сервиса `ActiveStepService` →
`ProcessStepService`. Метрики/health — без изменений.

---

## 13. Нефункциональные требования — как достигаются

| NFR | Механизм | Проверка |
|---|---|---|
| NFR-01 | unit — dev (T-02..T-04), IT — tester (T-07/T-08), UI — fe (T-06) | `./mvnw -B verify`, `npx tsc --noEmit`, `npm run build` |
| NFR-02 | §11.3: 0 новых | git diff `pom.xml`*, `package.json` |
| NFR-03 | gateway 0 изменений; путь `complete-step` под `/api/v1/**`; UI — relative | git diff `process-gateway/**` |
| NFR-04 | контракт TASK-012/`task-events` наружу не меняется; **рев. 4 (DEC-010)**: process-engine — с **аддитивными** изменениями механизма нормализации (ADR-007); **рев. 5 (DEC-011)**: расширение нормализации на все task-узлы (ADR-008); **нерегрессия IT process-engine (TASK-012) — ОБЯЗАТЕЛЬНА** (TESTING round-03) | git diff `process-engine/**` (только `StepNormalizationService` + unit-классы DEC-010/DEC-011); `mvn verify` process-engine (TASK-012 IT) |
| NFR-05 | зоны: dev — `process-model/src/**`; fe — `process-ui/**`; tester — `*IT.java`; docker-compose — devops (DEC-004) | git diff по зонам |
| NFR-06 | §8: dedup `sourceEventId` (до записей), атомарные счётчики, идемпотентные delete | unit (T-02), IT (T-07) |

---

## 14. Критерии приёмки — способ проверки

| AC | Способ проверки (рев. 2) |
|---|---|
| AC-01 (кликабельна только `pi != null` + активный шаг; иначе текст; **рев. 5, DEC-011: ЛЮБОЙ task-узел задеплоенной модели → wait-state** — после `STARTED` **любого** шага, включая plain `task`/`scriptTask`/…, состояние = кликабельный шаг) | IT `ProcessStepStateIT`: `state = {stepA, «…»}` после `STARTED` → кликабельный сигнал (`state.id` не системный); задача без процесса / `{initial,…}` / `{completed,…}` / `{undefined,…}` → `state.id` системный/null → текст. UI: код условия (T-06) + ручной (курсор/hover). **round-03 (T-11)**: модель с plain `task`/`scriptTask`/… → шаг **ожидает клик** (не проскакивает) → `state` кликабелен |
| AC-02 (клик → модель шлёт движку именно текущий шаг; процесс продолжается; **рев. 5: для ЛЮБОГО исходного типа task-узла**) | IT `TaskCompleteStepApiIT`: фейковый движок фиксирует `step.id`/`step.name` == `STARTED` (первый по `startedAt` при ветках, ADR-005); продолжение — поведение движка TASK-012 (нерегрессия). **round-03 (T-11)**: `StandardStepDeploymentIT`/`ProcessCompletionListenerGuaranteeIT` — модели с plain `task`/`scriptTask`/`businessRuleTask`/`sendTask`/`manualTask`/`receiveTask` → нормализованы в `userTask`, каждый шаг ждёт клик, процесс доходит до `PROCESS_COMPLETED` → `{completed, «ЗАВЕРШЕНО»}` |
| AC-03 (после клика не кликабельно: в полёте и в обновлённом; конец — нет; следующий шаг — да, следующий клик — следующий шаг) | UI: busy + polling (T-06); IT: после `PROCESS_COMPLETED` — `state = {completed,…}` (текст); `COMPLETED(A)` при ветке B — `state = {B,…}` (кликабельно); следующий клик — `step.id == B` |
| AC-04 (ошибки — видимы; бездействие молча отсутствует) | IT: 409×3 / 404 / 400 / 503 / 502 + `ApiError.message`; UI: error-блок (T-06) |
| AC-05 (сборка) | TESTING (T-08) |
| AC-06 (нерегрессия: запуск из UI, task-events, завершение TASK-012) | git diff `process-gateway/**` — пустой; diff `process-engine/**` — **только** файлы DEC-010/DEC-011 (ADR-007/ADR-008: `StepNormalizationService` + unit-классы — рев. 4/5); **нерегрессия IT process-engine (TASK-012) — ОБЯЗАТЕЛЬНА и без изменений** (в т.ч. serviceTask-кейсы нормализации/деплоя — зелёные; TESTING round-03); существующие IT process-model **обновлены под новый формат `state`** (T-07, список) и зелёные; `Task` (DTO) — без изменений, кроме переименования флага `launchable` → `acknoledged` (DEC-006) |

---

## 15. Риски и снижение (рев. 2)

| # | Риск | Влияние | Снижение |
|---|---|---|---|
| R1 | Окно между 200 клика и событиями: UI-состояние устарело (cell кликабельна «на старом шаге») | Лишний клик → 409 + видимая ошибка + самоисцеление | UI-polling ≤10 s (§10); self-healing (§8); IT 409-семантика |
| R2 | Инстанс удалён каскадно без `PROCESS_COMPLETED` | Cell кликабельна, клик → 409 | Self-healing `INSTANCE_NOT_FOUND` → deleteAll; после refresh — `state` актуализируется (при событиях) либо остаётся до следующего (R1) |
| R3 | Допущение порядка событий (1 партиция + 1 потребитель) | Out-of-order → no-op до сближения | Зафиксировано (ADR-002); DEBUG-лог |
| R4 | Multi-instance одного `stepId` | Зависший активный шаг | `activeCount` (ADR-002); IT-кейс |
| R5 | Строка env в docker-compose вне зоны dev | Стенд: клики 503 | **DEC-004**: devops-шаг T-05 (закрыто) |
| R6 | Смена сигнатур `TaskState.toDto`/`TaskService` | Каскад unit-тестов | Запланировано (T-02/T-04) |
| R7 | Параллельность consumer + клик к строке трекера | Lost update | Атомарные JPQL (ADR-002) |
| R8 | Node без label (`taskName` пуст) | `stepName=null` в трекере; сверка имени в движке не работает (завершение по `id` — корректно); отображение — «! key» fallback (как сейчас) | Принято (ADR-002/006) |
| R9 | Синхронный HTTP-вызов в рамках клика | Задержка клика ≤ 10 s | Таймауты 5 s/10 s; 503 — видимая ошибка |
| R10 | Разбор 404 движка по тексту `ApiError.message` | Нераспознанный 404 | Robust: любой 404 → `STEP_NOT_FOUND`-обработка (безопасно) |
| **R11** (рев. 2) | Параллельные ветки: отображаемый шаг (последний `STARTED`) ≠ цель клика (первый по `startedAt ASC`, ADR-005 неизменен по DEC-005) — краткое UX-расхождение | Пользователь видит «B», клик завершает «A» (A начался раньше) | После `COMPLETED(A)` состояние = первый остаточный (B) → отображение и цель сходятся (ADR-005 рев. 2); документировано; правило выбора зафиксировано пользователем |
| **R12** (рев. 2) | (а) Legacy-строки `task_state` (`.data/`): `state_id = null` → не кликабельны/не acknoledged; (б) activity id может совпасть с системным (`"initial"`/`"completed"`/…) → шаг отображается как системное состояние | (а) старые dev-задачи теряют acknoledged/кликабельность; (б) такой шаг не кликабелен через UI | (а) dev-контур — допустимо (`.data/` чистится по необходимости); (б) зафиксировано; при жалобе — префиксирование системных id (новая ревизия) |
| **R13** (рев. 2) | **Каскад обновления существующих IT** process-model (5 классов) под `state: {id, name}` + новые кейсы machine | `mvn verify` упадёт без обновлений | **Ожидаемое следствие DEC-005, не регрессия** (аналог R3 TASK-012); полный список — tasks.md T-07; фиксация в testing-репорте |
| **R14** (рев. 4, DEC-009) | **Остаточный двойной reorder**: поздний `STARTED` (после `{completed,…}`) записал шаг-состояние, затем поздний `COMPLETED` того шага → guard не сработает (последнее состояние уже не «completed») | Финал «НЕ ОПРЕДЕЛЕНО» вместо «ЗАВЕРШЕНО» в узком сценарии (два последовательных нарушения порядка одной партиции) | **Принято** (документировано, §5.3): вероятность низкая; основная причина дефекта (отсутствие `PROCESS_COMPLETED`) устранена DEC-010; при необходимости — отдельный completion-трекер (новая ревизия) |
| **R15** (рев. 4, DEC-009/DEC-010) | **Операционное**: определения, задеплоенные до нормализации TASK-012/DEC-010 (plain `task`, без listener'а), в текущей версии не ждут «закончить шаг» и (до DEC-010) не публикуют `PROCESS_COMPLETED` | Задачи по старым определениям: автозавершение шагов; финал «НЕ ОПРЕДЕЛЕНО» (до редеплоя) | Документация: **редеплой через UI/API** (`GET …/processes/{key}/bpmn` → `POST …/processes`) — новая версия нормализуется движком (wait-state + гарантированный listener, ADR-007); ручной сценарий DELIVERY round-02 — по отредеплоенным процессам |
| **R16** (рев. 4, DEC-010) | DEC-010 меняет нормализованные байты моделей без вшитого listener'а (появляется `extensionElements` с listener'ом) — при редеплое «такого же» XML без listener'а создается **новая версия** определения | Версии определений растут при повторных редеплоях; автозапуск всегда берёт актуальную версию (создание новой версии — штатная семантика Camunda) | `enableDuplicateFiltering` — дублей **одинаковых** версий нет (нормализованные байты детерминированы, unit `serializationIsDeterministic`); документировано; для пользовательских процессов — осознанный trade-off (listener гарантируется, поведение улучшается) |
| **R17** (рев. 5, DEC-011) | **Семантика `receiveTask` меняется**: был нативный wait-state «ждёт сообщение» (в этом движке — зависание навсегда: message-API нет, tasklist-задачи нет → клик 404 `ActiveStepNotFound`), после нормализации — «ждёт клик» | Для моделей, где `receiveTask` использовался как «точка входа по сообщению» (в движке такого механизма и не было), поведение — только улучшение (шаг теперь завершим кликом); `messageRef`/camunda-атрибуты не переносятся (правило DEC-001 TASK-012) | **Решено (ADR-008)**: конвертируется в `userTask` — единственная семантика, при которой «каждый шаг ждёт клик» (DEC-011); зафиксировано в ADR-008 + delivery-report round-03 (информация для пользователя) |
| **R18** (рев. 5, DEC-011) | **Повторный редеплой (операционно)**: ВСЕ определения с non-userTask task-узлами (plain `task` из палитры bpmn.io, `scriptTask`, …) — **включая отредеплоенные в round-02** (например, `Process_1` с plain-шагами, `sampleProcess` v10 с extra-plain-узлом) — автозавершают такие шаги **до** редеплоя round-03 | Шаги не-`serviceTask`-типов «проскакивают» в старых версиях (тот же симптом DELIVERY round-02) | Документация в delivery-report round-03: **ещё один раз** перезагрузить процессы через UI («Редактировать» → «Загрузить в систему») — новая версия: ВСЕ шаги wait-state + listener (ADR-007/008); R15 остаётся действующим |
| **R19** (рев. 5, DEC-011) | Конверсия всех task-узлов **теряет camunda-атрибуты реализаций и extension-элементы** (в т.ч. `camunda:multiInstanceLoopCharacteristics`, `messageRef` у send/receive) — правило DEC-001 TASK-012, теперь для всего семейства | Multi-instance/специфичные атрибуты не применяются (было то же самое для `serviceTask`); единая стандартная реализация шага — намеренная семантика продукта | Принято (ADR-008): «ручные» реализации не используются (DEC-001 TASK-012); документировано; IT T-11 покрывает основные типы |

---

## 16. Трассировка требований

| Требование | Где | Задачи |
|---|---|---|
| FR-01 | §5.2/§10, ADR-006 §5 | T-02, T-04, T-06, T-07 |
| FR-02 | §5.1/§7, ADR-001/003/005 | T-02..T-04, T-07 |
| FR-03 | §4/§6, ADR-002/006 | T-01, T-02, T-04, T-07 |
| FR-04 | §10/§8, ADR-006 §5 | T-06, T-07 |
| FR-05 | §5.1/§8/§10 | T-04, T-06, T-07 |
| DEC-001 | §5.2/§10, ADR-006 | T-04, T-06, T-07 |
| DEC-002 | §3/§4/§5.2, ADR-002/006 | T-01..T-04, T-06 |
| DEC-003 | §8/§10, ADR-006 | T-02, T-04, T-06, T-07 |
| **DEC-005 п.1** (`ProcessStep`) | ADR-002 рев. 2; §4.1 | T-01, T-02 |
| **DEC-005 п.2** (состояние = `ProcessStep`) | ADR-006; §5.2/§5.3/§6 | T-02, T-04, T-06, T-07 |
| **DEC-005 п.3** (кликабельность из состояния) | ADR-006 §5 (ADR-004 superseded); §10 | T-04, T-06, T-07 |
| **DEC-006** (флаг `launchable` → `acknoledged`) | §4.1/§4.2/§10, ADR-006 §4 (рев. 3) | T-04, T-06, T-07 |
| **DEC-009** (п.1: терминальный guard — «ЗАВЕРШЕНО» не затирается) | §5.3 (строка таблицы + правило), §8; ADR-006 §3 без изменений (guard — расширение, не замена); R14 | round-02: `TaskEventService` + 4 unit-кейса; IT process-model — кейс no-op после `PROCESS_COMPLETED` (TESTING round-02) |
| **DEC-010** (гарантия process-level listener'а в нормализации) | §2 (scope), §3, §4.3, §13 NFR-04, §14 AC-06, §15 R15/R16; **ADR-007** (новый, рев. 4) | round-02: `StepNormalizationService` + 5 unit-кейсов + адаптация 2 идемпотентных кейсов; **IT process-engine (TASK-012) — нерегрессия ОБЯЗАТЕЛЬНА** (TESTING round-02) |
| **DEC-011** («каждый шаг — wait-state, ждёт клик») | §2 (scope), §3, §4.3, §7 (примечание), §13 NFR-04, §14 AC-01/AC-02/AC-06, §15 R17/R18/R19; **ADR-008** (новый, рев. 5) | round-03: T-09 (расширение `StepNormalizationService` на все task-узлы), T-10 (unit: все типы перечня, `userTask`/`callActivity`/`subProcess` — не трогаются, идемпотентность), T-11 (IT: plain task/`scriptTask`/… → `userTask` + ждут клик + `PROCESS_COMPLETED`; **нерегрессия TASK-012 serviceTask-кейсов — обязательна**) |
| NFR-01..06 | §13 | T-01..T-08 |
| AC-01..06 | §14 | T-01..T-08 |

---

## 17. Открытые вопросы

- Q-ARCH-01 — **закрыт DEC-004** (devops-шаг T-05).
- Новых вопросов нет: форма «состояние = `ProcessStep`» выбрана и
  обоснована (ADR-006), включая предвиденное пользователем затруднение
  «initial-state — не шаг» (системные id, ADR-006 «Варианты»).
