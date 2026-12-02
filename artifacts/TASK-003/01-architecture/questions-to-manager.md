# Вопросы менеджеру — TASK-003, 01-architecture (round-02, ревизия 6, DEC-018)

Все вопросы Q-ARCH-01..07 **закрыты** решениями пользователя на
ARCHITECTURE_APPROVAL (итерации 1–3), решением по БЛОКЕРУ (DEC-017), проверкой
в round-01 (Q-ARCH-06 закрыта фактически: `spring-framework` = 7.0.6, движок
`taskEngine` стартует — см. design §16) и **решением по Q-DEV-02/Q-ARCH-07 —
`DEC-018` (гибрид + расширение событий)**.

Один **открытый уточняющий вопрос — Q-ARCH-08** (имя-суффикс task-событий).
Он **не блокирует** дизайн/разработку (в дизайне зафиксирована рекомендация и
решение по умолчанию), но `type`/`eventType` — часть контракта AC-05 (зона
согласования пользователя), поэтому выносится на подтверждение.

## Ответ менеджера (заполнил менеджер по ответам пользователя 2026-12-02)

- **Q-ARCH-01 → DEC-010**: подтверждена интеграция Camunda 7 с **понижением
  `process-engine` до Spring Boot 4.0.x / Jackson 3.1.x** (отклонение от NFR-02
  применительно к модулю); остальные модули остаются на 4.2.0. В ревизии 2 была
  выбрана интеграция через **Boot-стартер**; в ревизии 5 пересмотрена (см. ниже).
- **Q-ARCH-02 → DEC-011**: `POST /api/v1/processes/{processKey}/start` →
  **202 Accepted** (тело `StartProcessResponse`); 400/404.
- **Q-ARCH-03 → DEC-012**, **затем пересмотрен DEC-018**: `data.taskId` для события
  **COMPLETED допускал null**, для **STARTED — гарантирован**. **Пересмотр (DEC-018):
  двухуровневая семантика** — node (`STARTED`/`COMPLETED`): `null`; task
  (`TASK_CREATED`/`TASK_COMPLETED`): **не-null**.
- **Q-ARCH-04 → DEC-013** (правка пользователя на согласовании ревизии 2):
  события переименованы — **ENTERED → STARTED**, **EXITED → COMPLETED**;
  `type` = `net.tyt.process.task.started` / `.completed`; `data.eventType` = `STARTED` | `COMPLETED`.
  **В ревизии 6 расширено (DEC-018):** добавлены `TASK_CREATED`/`TASK_COMPLETED`.
- **Q-ARCH-05 → DEC-014** (правка пользователя на согласовании ревизии 3):
  префикс события `type` исправлен **`com.tyt` → `net.tyt`**: `type` =
  **`net.tyt.process.task.started` / `.completed`**; `process-engine.kafka.type-prefix` =
  **`net.tyt.process.task`**.
- **Q-DEV-01 → DEC-015**: BOM-понижение — `spring-boot-dependencies:**4.0.4**`
  (корректный Jackson 3.1.x; `4.0.0` даёт 3.0.x).
- **Q-DEV-02 → DEC-016**: в `KafkaTaskEventPublisher` ловится
  `tools.jackson.core.JacksonException` (вместо удалённого в Jackson 3
  `JsonProcessingException`) → `IllegalStateException`.
- **Q-DEV-03 → DEC-017 (БЛОКЕР)**: интеграция Camunda 7 переведена на
  **standalone-ядро** — `camunda-engine` + `camunda-engine-spring-6` (7.24.0),
  ручная конфигурация через `SpringProcessEngineConfiguration` в `config/ProcessEngineConfig`;
  **Boot-стартер `camunda-bpm-spring-boot-starter` отменён** (автоконфигурация 7.24.0
  ссылается на `org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration` —
  класс, удалённый в Boot 4.0.x → контекст не стартует). Модуль остаётся на
  Boot 4.0.x / Jackson 3.1.x. **Пересмотр DEC-010/ADR-001 (вариант B → A).**
- **Q-DEV-02 (round-02, БЛОКЕР) → Q-ARCH-07 → DEC-018**: `data.taskId` в событии
  **STARTED** невозможно получить через `ExecutionListener start` для user-task
  (задача создаётся ПОСЛЕ старта узла; диагностика: `start` size=0, `end` size=1).
  Решение пользователя — **ГИБРИД (вариант C) + расширение списка событий**:
  node-события (`STARTED`/`COMPLETED`, `taskId=null`) + task-события
  (`TASK_CREATED`/`TASK_COMPLETED`, `taskId` не-null). **Пересмотр DEC-012/AC-05.**

## Открытый вопрос к менеджеру — Q-ARCH-06 (проверка совместимости standalone-ядра ↔ Spring-линия Boot 4.0.x)

### Q-ARCH-06
- **Контекст:** DEC-017 переводит `process-engine` на **standalone-ядро**
  `camunda-engine` + `camunda-engine-spring-6` (7.24.0), сборку — на
  **Boot 4.0.x / Jackson 3.1.x** (DEC-010/DEC-015). `camunda-engine-spring-6`
  ориентировано на **Spring Framework 6**, тогда как Boot 4.0.x построен на
  **Spring Framework 7.0.x** (по аудиту `dependency:tree` из Q-DEV-03:
  `spring-framework` резолвится в 7.0.6). Потенциальная бинарная несовместимость
  Spring-интеграции ядра с базовой Spring-версией модуля.
- **Почему блокирует:** решение (standalone-ядро) уже принято (DEC-017) — проектирование
  не блокируется. Но если Spring-интеграция фактически несовместима, движок не
  поднимется (AC-02) и сломается весь контур (AC-03/04/05/06, NFR-05). Требуется
  проверка на фактическом `dependency:tree`/smoke в первом раунде разработки.
- **Варианты:**
  - A) Выровнять Spring-версии под `camunda-engine-spring-6` (выбрать линию Spring 6
    для модуля / исключить конфликтующие Spring-транзитивы) — проверить на `dependency:tree`.
  - B) `camunda-engine` + собственная Spring-инициализация **без**
    `camunda-engine-spring-6` (минимизировать Spring-код интеграции).
  - C) Иная интеграция/версия (например, CIB seven 3.x) — отдельное решение.
- **Рекомендация:** A (проверка/выравнивание Spring-версий) как первый шаг — он
  наименее инвазивен; при фактической несовместимости — B. Рекомендуется выполнить
  проверку в T-02 (`dependency:tree` + smoke `contextLoads`) и, при подтверждении
  проблемы, вернуться вопросом менеджеру (не «чинить молча»).
- **Влияние:** потенциально на `process-engine/pom.xml` (выравнивание Spring-версий),
  на `config/ProcessEngineConfig` (если откажемся от `camunda-engine-spring-6`),
  на фактическую совместимость в `mvn verify`; на наружные артефакты (design §0/§4/§16,
  ADR-001) — только при подтверждённой проблеме.
- **Статус:** **ЗАКРЫТА** (round-01, проверка фактом): фактический резолв
  `spring-framework` = **7.0.6**, `camunda-engine-spring-6` тянет
  `spring-context`/`spring-beans`/`spring-tx` = 7.0.6; бинарная совместимость
  подтверждена эмпирически — smoke `EngineApplicationTests.contextLoads` стартует
  контекст и создаёт движок `taskEngine`. Риск снят для текущей сборки.

## Вопрос к менеджеру — Q-ARCH-07 (конфликт ADR-002 ↔ DEC-012: `data.taskId` в STARTED) — ЗАКРЫТ

### Q-ARCH-07
- **Контекст:** Модуль `process-engine` публикует STARTED/COMPLETED через
  `ExecutionListener` (`start`/`end`) на task-узле (ADR-002). DEC-012/AC-05
  требуют **не-null** `data.taskId` в событии **STARTED** и допускают `null` в
  **COMPLETED** (решение пользователя на Q-ARCH-03/ARCHITECTURE_APPROVAL).
  Диагностика в round-02 (Q-DEV-02, и фиксация `TaskEventPublishingListener.resolveTaskId`)
  показала для **user-task** фактический порядок Camunda 7.24:
  `eventName=start → taskService.createTaskQuery()...list() = size 0` (задача ещё НЕ
  создана), `eventName=end → size 1`. То есть **в слушателе `start` Camunda-задача
  (`Task`) ещё не существует** → `taskId` получить нельзя; в `end` задача ещё
  существует → `taskId` доступен. Для **service-task** camunda-задачи нет вовсе.
  Итог: **DEC-012 (не-null `taskId` в STARTED) невыполним** при механизме, выбранном
  по FR-04 (`ExecutionListener` start/end, покрывает и user, и service). IT
  `ProcessLifecycleEventsIT` падает именно на пустом `taskId` в STARTED (AC-05).
- **Почему блокирует:** внутреннее противоречие ADR-002 ↔ DEC-012. Без решения
  IT-контур (AC-03/04/05) не зелёный, `mvn verify` падает, Testing gate не закрыт.
  Менять семантику `taskId` — это пересмотр утверждённого пользователем DEC-012
  и AC-05 (зона менеджера/пользователя), а не «чинка» в зоне разработчика.
- **Варианты:**
  - **A) Переход на `TaskListener` (`create`/`complete`) вместо `ExecutionListener`
    (`start`/`end`).** `create` даёт готовый `Task` → не-null `taskId` в STARTED;
    `complete` → COMPLETED. **Минус:** `TaskListener` работает **только** для
    user/external task — **не покрывает service-task** → нарушает FR-04 (вход/выход
    task-узла — и user, и service) и отменяет обоснование ADR-002/§9.1. Даже в
    минимальном BPMN (только userTask, FR-06/DEC-007) теряется заявленный
    контрактный смысл «узла» и возможность расширения на service. **Отклонён как
    полная замена механизма.**
  - **B) Ослабить DEC-012: `data.taskId` допускает `null` и в STARTED** (как в
    COMPLETED) — задача к моменту входа в узел может быть ещё не создана (user-task),
    а для service-task задачи нет вовсе. `ExecutionListener` остаётся (покрывает
    FR-02/FR-04 и user, и service; entry/exit = DEC-004). `taskId` заполняется
    там, где доступен (в `end` для user-task — не-null через `TaskService`); в
    `start` — `null`. Корреляция не теряется: `processInstanceId` +
    `taskDefinitionKey` + `subject` (`pi:taskKey`) стабильны и не зависят от `taskId`.
    **Минимальный, честный по отношению к платформе вариант.**
  - **C) Гибрид:** `ExecutionListener` для узла (STARTED/COMPLETED, оба типа задач) +
    `TaskListener(create)` на user-узле отдельно для получения `taskId` в STARTED.
    **Минус:** два источника событий STARTED (node `start` + task `create`) → риск
    дублирования/расхождения, сложнее контракт; для service-task `taskId` всё равно
    недоступен (не-null обещание не выполняется и здесь). **Отклонён — избыточен,
    риск дублирования.**
- **Рекомендация: B.** Обоснование: (1) FR-04 — связывающее требование — требует
  покрытия **и user, и service** узлов на входе/выходе; это обеспечивает только
  `ExecutionListener` (start/end), поэтому механизм менять нельзя (вариант A ломает
  FR-04, C — дублирует). (2) `taskId` — атрибут ресурса Camunda `Task`, который по
  своей природе существует только для user/external задач и только в окне «после
  создания — до снятия»; на событии «входа в узел» (start) его ещё нет, для
  service — нет вовсе. Гарантия не-null в STARTED — избыточное ограничение,
  невыполнимое для всего покрытия FR-04. (3) Вариант B минимален по scope и не
  меняет механизм; корреляция событий сохраняется (taskDefinitionKey + processInstanceId
  + subject). (4) Единственный риск требования: ослабляется один пункт уже
  согласованного контракта — поэтому требуется подтверждение пользователя
  (новая `DEC-...`, пересмотр DEC-012/AC-05).
- **Влияние на артефакты:** *(историческая справка по предполагавшемуся варианту B;
  фактически выбран вариант C — DEC-018).* Соседний вариант B потребовал бы
  design.md **ревизия 6** — §9.2 (`taskId` nullable в STARTED), §10, §12.2, §16, §17;
  ADR-002; tasks.md — T-04/T-06; DEC-012 → новая `DEC-...`. Смена механизма
  (**НЕ** рекомендуется) изменила бы §9.1/ADR-002/§5. — Итог: **выбран вариант C
  (DEC-018)**, поэтому §9.1/ADR-002/§5 переработаны на **гибрид**, а не на ослабление.
- **Статус:** **ЗАКРЫТА (DEC-018, ответ пользователя).** Пользователь выбрал
  **гибрид (вариант C) + расширение списка событий** — `ExecutionListener`
  (`start`/`end`) → node-события `STARTED`/`COMPLETED` (`taskId = null`);
  `TaskListener` (`create`/`complete`) → task-события `TASK_CREATED`/`TASK_COMPLETED`
  (`taskId` **не-null**). **DEC-012 пересмотрен**: не-null `taskId` — в task-событиях,
  в node-событиях — `null`. Решение отражено в design.md §9.1–9.2, §10, §12.1–12.2,
  §16, §17; ADR-002 (пересмотрен на гибрид); tasks.md (T-03..T-06).

## Открытый вопрос к менеджеру — Q-ARCH-08 (имя-суффикс task-событий и `data.eventType`)

### Q-ARCH-08
- **Контекст:** DEC-018 вводит **task-уровневые** события (`TaskListener` create/complete)
  в дополнение к node-уровневым (`ExecutionListener` start/end — STARTED/COMPLETED,
  DEC-013/DEC-014). Для них нужны однозначные значения `data.eventType` и `type`
  (CloudEvents), не коллидирующие с существующими `.started`/`.completed`.
- **Почему уточняю:** `type`/`eventType` — публичный контракт, входящий в **AC-05**
  (зона согласования пользователя; ранее имена менялись решениями пользователя
  — DEC-013, DEC-014). Дизайн зафиксировал **рекомендацию и решение по умолчанию**,
  но окончательное имя стоит подтвердить (мелкая правка контракта, механика не меняется).
- **Предлагаемое решение (в дизайне принято как default):**
  - `TASK_CREATED` → `data.eventType = TASK_CREATED`, `type = net.tyt.process.task.task-created`;
  - `TASK_COMPLETED` → `data.eventType = TASK_COMPLETED`, `type = net.tyt.process.task.task-completed`.
  Суффикс `task-` сигнализирует «жизненный цикл ресурса Camunda `Task`» и исключает
  коллизию с node-`.started`/`.completed`; префикс `net.tyt.process.task` — без изменений (DEC-014).
- **Варианты:**
  - **A) `.task-created` / `.task-completed`** (рекомендация; `eventType`
    `TASK_CREATED`/`TASK_COMPLETED`).
  - **B) `.created` / `.completed`** (короче, `eventType` `CREATED`/`COMPLETED`).
    **Отклонено:** `.completed` **коллизирует** с node-событием `net.tyt.process.task.completed`;
    без `task`-квалификатора не отделяет «создание узла» от «создания задачи».
  - **C) Иной разделитель/сегмент** (напр. `net.tyt.process.task.instance.created`)
    — вводит новый namespace-сегмент, необязательное усложнение контракта. Отклонено.
- **Рекомендация:** **A** (`.task-created`/`.task-completed`, `TASK_CREATED`/`TASK_COMPLETED`).
- **Влияние:** (при выборе B/C) измена только `typeSuffix()`/`eventType` в `TaskEvent`,
  соответствующее имя `type` в §9.2, тексты AC-05/ADR-002/tasks.md; механика гибрида,
  слушатели и порядок событий **не меняются**. При подтверждении A — правок не требуется
  (уже принято как default).
- **Статус:** **открыт** (не блокирует; дизайн/разработка готовы под вариант A).
