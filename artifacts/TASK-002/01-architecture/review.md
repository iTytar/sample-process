# Review архитектуры: TASK-002, ARCHITECTURE_REVIEW, round-02

- Роль: architect
- Дата: 2026-12-01
- Основание: `design.md` **ревизия 2** (согласована, DEC-016), ADR-002/003/004/006/007/008
  (ADR-001 — superseded), `tasks-round-02.md` (T-07..T-12).
- Входы: `02-development/round-02/{plan,changes,self-check,questions-to-manager,step}.md|json`,
  код `process-model/**` (pom.xml, application.yml, domain/, repository/, dto/, service/,
  controller/, exception/, config/), тесты (`TaskServiceTest`, `TaskDtoTest`,
  `TaskStateDtoTest`, `ModuleInfoTest`).
- Окружение ревью: инструмент shell в сессии ревьюеру **недоступен** — `dependency:tree`
  повторно не запускался; отсутствие Flyway подтверждено прямым чтением `pom.xml`
  (зависимостей `*flyway*` нет) + `self-check.md` (команда выполнена разработчиком,
  совпадений `flyway-*` нет). Сборка/тесты/схема smoke — по зафиксированным в
  `self-check.md` результатам (BUILD SUCCESS корневой `verify`, 27 unit-тестов,
  схема `INFORMATION_SCHEMA`, персистентность при повторном старте).

## Вердикт: **APPROVED**

Блокирующих нарушений нет. Замечания — все non-blocking (NB-01..NB-04 ниже).

---

## Пункт 1. Доменная модель и схема (design §5, §6.1; ADR-002/003/006/007)

**Соответствует.**

- `domain/TaskState.java`: `@Table(name = "task_state", uniqueConstraints =
  @UniqueConstraint(name = "uq_task_state_task_seq", columnNames = {"task_id", "seq"}))`
  — как §5.2/§6.1 ✅. `id` — `UUID` PK, `UUID.randomUUID()` в публичном конструкторе
  (без `@GeneratedValue`) ✅ (ADR-006). `task` — `@ManyToOne(fetch = LAZY,
  optional = false)`, `@JoinColumn(name = "task_id")`, `@OnDelete(action =
  OnDeleteAction.CASCADE)` ✅ — FK `ON DELETE CASCADE`; источник аннотации
  `org.hibernate.annotations` — принято решением DEC-017 (ответ на Q-DEV-01
  round-02), семантика подтверждена smoke (`DELETE_RULE = CASCADE`) ✅.
  `state VARCHAR(100) NOT NULL`, `started_at TIMESTAMP(6) NOT NULL`,
  `seq BIGINT NOT NULL` ✅.
- `domain/Task.java`: `id UUID` app-generated, `name`/`urgency`/`assignee`/
  `createdAt` — как §5.1; `@Enumerated(STRING)` ✅; ADR-003 (Instant/UTC) ✅.
- `TaskStateHistory*` удалены; файловый список `process-model/src/**` проверен
  (glob) — только `Task`, `TaskState`, `Urgency` в `domain/` ✅.
- Flyway удалён: `pom.xml` без `spring-boot-starter-flyway`/`flyway-core` (в
  комментарии — факт удаления по ADR-007, не зависимость) ✅; `db/migration/`
  и `V1__init.sql` отсутствуют (glob) ✅; `application.yml` — `ddl-auto: update`,
  блока `spring.flyway` нет ✅ (ADR-007).
- Репозитории (§5.4): `TaskStateRepository extends JpaRepository<TaskState, UUID>`
  с `findByTaskIdOrderBySeqAsc`/`findFirstByTaskIdOrderBySeqDesc` ✅;
  `TaskRepository` — стандартный ✅.
- Smoke (self-check §5): схема из сущностей — `task`, `task_state`,
  `UQ_TASK_STATE_TASK_SEQ`, FK CASCADE, без «сиротских» таблиц round-01 ✅.
  Точные типы колонок (`TIMESTAMP(6) WITH TIME ZONE`, `ENUM` H2) — в пределах
  оговорки §6.1 «точный DDL — за Hibernate» ✅.

Замечания: NB-01, NB-02 (ниже).

## Пункт 2. REST-контракт (design §7.1/7.2; ADR-008)

**Соответствует.**

- 5 эндпоинтов §7.1 в `controller/TaskController.java`: POST `201` +
  `Location: /api/v1/tasks/{id}` (ResponseEntity.created) ✅; GET `/{id}` ✅;
  GET `/{id}/history` → `List<dto.TaskState>` — JSON-массив, по `seq ASC`
  (реализация — derived query, порядок подтверждён unit-тестом и smoke) ✅;
  GET `/{id}/state` → `TaskState` (max seq) ✅; PUT `/{id}/state` → `200`,
  новая запись ✅. Список задач `GET /api/v1/tasks` не предусмотрен ✅.
- Тела — ровно 2 DTO: `dto/Task` и `dto/TaskState`; 6 DTO ревизии 1 удалены
  (glob: в `dto/` — `Task`, `TaskState`, `ApiError` — ровно 3 класса, `ApiError`
  — служебный, ADR-004) ✅.
- Валидация: `@Valid` на телах POST/PUT ✅; `@NotBlank @Size(255)` name,
  `@NotNull` urgency, `@Size(255)` assignee; `@NotBlank @Size(100)` state;
  системные поля ограничений не имеют ✅ (§7.2).
- Игнорирование системных полей из тел — на уровне сервиса (`createTask`/
  `changeState` берут только `name`/`urgency`/`assignee` и `state`; id/createdAt/
  startedAt/seq/taskId генерируются доменом) ✅; подтверждено unit-тестами
  и smoke (PUT с `seq:99` → сохранено `seq=3`) ✅.
- Даты — ISO-8601 UTC с `Z` (smoke) ✅ (ADR-003).

Нарушений нет.

## Пункт 3. Слои и DI (design §8, ADR-008)

**Соответствует.**

- DI только через конструктор: `TaskService(4 аргумента)`, `TaskController(1)`;
  полей-инжектов нет ✅.
- `toDto()`/`static fromDto()` в сущностях `Task`/`TaskState` — полный
  зеркальный маппинг, `fromDto(null) → null`, без рефлексии ✅;
  `TaskState.toDto()` выводит `taskId = task.getId()` без инициализации
  lazy-ссылки ✅; `TaskState.fromDto` строит отсоединённую ссылку `Task`
  (только id) ✅ — как ADR-008.
- Пакет `mapper/` и `TaskMapper` удалены (glob) ✅; 6 старых DTO удалены ✅.
- Конвенция импортов §8 соблюдена: в `service/`/`controller/` — simple-name
  `dto.*`, сущности `domain.*` — FQCN; в `repository/`/`domain/` — simple-name
  сущностей (FQCN `dto.*` в domain-классах допустим и задокументирован в
  self-check — simple-name конфликтует с классом пакета) ✅; в `dto/` —
  simple-name `Urgency` ✅.
- Контроллер тонкий, бизнес-логики нет (5 строчных делегирований) ✅.
- `spring.jpa.open-in-view: false` ✅.
- Deviation (задокументирована в changes.md): служебный пакетно-приватный
  конструктор `Task(UUID, ...)` для `fromDto`/отсоединённой ссылки — механизм
  реализации требования ADR-008 («id зеркально», «отсоединённая ссылка с id»),
  допустим: явный, без рефлексии, не выходит за пределы пакета, сервисами
  напрямую не используется. Принято.

Замечания: NB-01 (всплывающий публичный 3-аргументный конструктор `Task`).

## Пункт 4. Транзакции (§6.3), границы; конфликт seq → 500

**Соответствует.**

- `createTask`/`changeState` — `@Transactional` (write) ✅; `getTask`/
  `getHistory`/`getCurrentState` — `@Transactional(readOnly = true)` ✅.
- `createTask`: вставка `Task` + начальная запись `seq = 1`, state —
  `TaskProperties.task.initialState` — в одной транзакции (AC-02) ✅.
- `changeState`: `findById` (404 при отсутствии) + `seq = max(seq)+1`
  (`findFirstByTaskIdOrderBySeqDesc`, `orElse(0L)+1` — начальная запись
  существует по инварианту) + вставка; `DataIntegrityViolationException`
  от `save` пробрасывается (unit-тест `changeStatePropagatesSeqUniqueConstraintConflict`)
  → generic-обработчик → 500 + ERROR-лог (§6.3, §17, ADR-006) ✅.
- `getCurrentState` при пустой истории — `IllegalStateException` → 500 (§9) ✅.

Нарушений нет.

## Пункт 5. Обработчик ошибок (ADR-004)

**Соответствует.**

- `GlobalExceptionHandler` (`@RestControllerAdvice`) без изменений от round-01:
  404 `TaskNotFoundException` («Задача не найдена: {id}») ✅; 400 —
  `MethodArgumentNotValidException` с `fields` ✅, `HttpMessageNotReadableException`
  (невалидный JSON/enum) ✅, `MethodArgumentTypeMismatchException`
  (некорректный UUID → «Некорректный идентификатор задачи») ✅;
  500 — generic `Exception.class`, фиксированное «Внутренняя ошибка сервера»,
  детали — только в лог (ERROR) ✅; стек-трейсы наружу не отдаются ✅;
  формат `ApiError` (timestamp/status/error/message/fields, `fields` только
  для 400) ✅ — все коды §7.3 подтверждены smoke (кейсы 8–12).
- `DataIntegrityViolationException` (конфликт `UNIQUE (task_id, seq)`)
  покрывается generic-веткой → 500 ✅ (требование пункта проверки).

Замечание: NB-03 (WARN-лог `ex.getMessage()` при нечитаемом теле).

## Пункт 6. `application.yml` (design §10.1 ревизии 2)

**Соответствует.**

- `server.port: 8081` ✅ (DEC-006); `spring.application.name: process-model` ✅.
- `spring.datasource.url: jdbc:h2:file:./data/h2/tasks;DB_CLOSE_DELAY=-1` ✅
  (DEC-002/DEC-007); `driver-class-name: org.h2.Driver`; `username: sa`,
  `password: ""` — пусто, не секрет (§10.2, NFR-04) ✅; **in-memory
  (`jdbc:h2:mem`) отсутствует** ✅ (NFR-03).
- `spring.jpa.hibernate.ddl-auto: update` ✅ (ADR-007); `open-in-view: false` ✅;
  блока `spring.flyway` **нет** ✅.
- `process-model.task.initial-state: СОЗДАНА` ✅ (DEC-005; бинд —
  `TaskProperties` `@ConfigurationProperties`, `@EnableConfigurationProperties`
  на `ModelApplication`; россыпи `@Value` нет ✅); `Clock` — `@Bean`
  (ClockConfiguration) ✅.
- actuator: `health,info` на основном порте ✅ (DEC-010); console H2 не
  включена ✅ (§11).
- Зависимости `pom.xml` — ровно набор §3.1 (webmvc, data-jpa, validation,
  actuator, h2 runtime, starter-test test) + `spring-boot-maven-plugin` без
  дублирующего execution `repackage` ✅.

Нарушений нет.

## Пункт 7. Unit-тесты (design §14.1)

**Соответствует.**

- `service/TaskServiceTest` (15 тестов): JUnit 5 + Mockito + AssertJ,
  фиксированный `Clock.fixed(NOW, UTC)` ✅, без Spring-контекста ✅.
  Покрытие всех 5 публичных методов сервиса (правило стека):
  - `createTask` — 3: `createdAt = now`, начальная запись
    `state = initialState`, `startedAt = now`, **`seq = 1`** (AC-02),
    игнорирование `request.id()/createdAt()` (id ≠ из тела, createdAt = now),
    `initialState` из `TaskProperties` ✅;
  - `getTask` — found (dto, assignee null) / not found → `TaskNotFoundException` ✅;
  - `getHistory` — порядок **seq ASC** (1,2,3) + `taskId` у всех (AC-03),
    not found → 404 ✅;
  - `getCurrentState` — запись **max(seq)** (AC-04), not found → 404,
    пустая история → `IllegalStateException` ✅;
  - `changeState` — **`seq = max+1`** (2 при max=1), игнорирование
    `id/startedAt/seq=99` из тела, not found → 404, повтор состояния —
    без дедупликации (2 save), конфликт `UNIQUE (task_id, seq)`
    (`DataIntegrityViolationException` от `save`) → пробрасывается ✅.
- `domain/TaskDtoTest` (6): round-trip всех 5 полей (`id`/`createdAt`
  зеркально), `assignee = null` (2 сценария), все 4 значения `Urgency`,
  `fromDto(null) → null` ✅.
- `domain/TaskStateDtoTest` (5): round-trip всех полей вкл. `seq`,
  `fromDto(null) → null`, отсоединённый `Task` с тем же `taskId` (остальные
  поля null), `toDto` выводит `taskId` без инициализации ссылки ✅.
- `mapper/TaskMapperTest` удалён (glob) ✅; `ModuleInfoTest` сохранён ✅;
  `*IT.java` в модуле нет (зона тестировщика) ✅.
- Unit-тесты не поднимают Spring-контекст, не создают `./data/h2`, сеть не
  используется ✅. Набор `./mvnw -B -pl process-model test` — 27 тестов,
  зелёные (self-check §3).

Нарушений нет.

## Пункт 8. Качество (java-spring.md)

**Соответствует** (с учётом ограничения инструмента).

- `System.out.println`/`System.err.println` в `process-model/` — нет
  (grep) ✅.
- Закомментированного кода, `TODO`/`FIXME` — нет (grep: 0 совпадений;
  комментарий в `pom.xml` — документация удаления Flyway по ADR-007,
  не закомментированный код) ✅.
- Секретов/реальных данных — нет: `password: ""` (документировано §10.2),
  в тестах — сгенерированные UUID и нейтральные строки ✅; файлы `data/`
  не в git (`.gitignore`, DEC-008; каталог `process-model/data/` удалён) ✅.
- surefire (`*IT` exclude) + failsafe (`*IT` include) — настроены в корневом
  `pom.xml` (проверено) ✅; родитель — `spring-boot-starter-parent` ✅.
- `dependency:tree`: **shell в сессии ревью недоступен — команда не
  перепроверялась**. Фиксация: отсутствие `flyway-*` подтверждено чтением
  `pom.xml` (зависимостей Flyway нет) + self-check.md (разработчик выполнил
  `dependency:tree | grep -i flyway` — совпадений нет). Итог: соответствует
  §3.1 ревизии 2, расхождений нет.
- Сборка: корневой `./mvnw -B verify` → BUILD SUCCESS (self-check §4:
  5 модулей; process-model — 27 unit) ✅ — на перепроверку не брался,
  зафиксированный результат принимается как артефакт шага.

## Замечания

### Блокирующие

Нет.

### Non-blocking

- **NB-01** — `domain/Task.java`, публичный 3-аргументный конструктор
  `Task(String, Urgency, String)` (строки 48–50) с `Instant.now()`: не
  зафиксирован в design §5.1 (дизайн — «createdAt присваивается системой,
  сервис передаёт момент из Clock»; конструкторы §5.1 — с `createdAt`).
  В main-коде сервисом не используется. Семантики не ломает (id — app-generated),
  но создаёт путь в обход `Clock`. Рекомендация: в следующей ревизии/задаче
  убрать (оставить 4-аргументный публичный + protected no-arg) либо
  зафиксировать в §5.1 как служебный.
- **NB-02** — `domain/TaskState.java` строка 40: `@JoinColumn(name = "task_id",
  nullable = false)` — дизайн §5.2 фиксирует `@JoinColumn(name = "task_id")`.
  `nullable = false` избыточно (следствие `optional = false`), семантики не
  меняет. Не блокирует.
- **NB-03** — `exception/GlobalExceptionHandler.java` строка 48:
  `log.warn("Нечитаемое тело запроса: {}", ex.getMessage())` — сообщение
  `HttpMessageNotReadableException` теоретически может содержать фрагмент
  тела запроса (`name`/`assignee`) — риск против §11 («name/assignee в логи
  не пишутся»). Код round-01, в design для рефакторинга не назначен; риск
  низкий (Jackson-сообщения обычно без полного тела). Рекомендация: в
  отдельной задаче — фиксированное сообщение без `ex.getMessage()` либо
  `log.warn(..., ex)` только для диагностики.
- **NB-04** (процессное) — в сессии ревью shell недоступен: `dependency:tree`
  и сборка перепроверялись по артефактам (`pom.xml` + `self-check.md`), не
  повторным запуском. Для следующего раунда рекомендуется менеджеру
  обеспечить разработчику/ревьюеру доступ к shell либо фиксировать вывод
  команд в артефакты с полным логом.

## Ответы на вопросы разработчика (round-02)

- **Q-DEV-01 (round-02)** — `@OnDelete` из `org.hibernate.annotations`:
  **закрыт решением DEC-017** (принято: Hibernate-аннотация, семантика
  `ON DELETE CASCADE` сохранена и подтверждена smoke). Реализация принята,
  повторный вопрос не требуется.
- Deviation по служебному пакетно-приватному конструктору `Task(UUID, ...)`
  (changes.md «Отклонения» п. 2) — соответствует намерению ADR-008
  (зеркальный `fromDto`, отсоединённая ссылка), механизм не предписан
  дизайном; **принято** как задокументированное отклонение.

## Вывод

Реализация round-02 соответствует дизайн-редакции 2 (8 пунктов регламента)
и ADR-006/007/008. Отклонений, нарушающих согласованный дизайн, нет.

**Вердикт: APPROVED.** Переход к шагу TESTING (IT — зона тестировщика).

---

# Review архитектуры: TASK-002, ARCHITECTURE_REVIEW, round-03

- Роль: architect
- Дата: 2026-12-01
- Основание: **DELIVERY_REWORK** (DEC-019 — замечания пользователя к
  DELIVERY round-02, итерация сдачи 1/3); `design.md` **ревизия 3**
  (актуализирована по DEC-019 в рамках данного ревью).
- Входы: `02-development/round-03/{plan,changes,self-check,questions-to-manager,step}.md|json`,
  код `process-model/**` (main: `ModelApplication`, `TaskProperties`,
  `domain/`, `repository/`, `dto/`, `service/`, `controller/`, `exception/`;
  test: `TaskServiceTest`, `TaskDtoTest`, `TaskStateDtoTest`; `*IT` —
  только чтение), `04-delivery/round-02/delivery-report.md`,
  `00-intake/decisions.md` (DEC-019, DEC-016, DEC-017).
- Окружение ревью: инструмент shell в сессии ревьюеру **недоступен** —
  повторный запуск сборки/тестов не выполнялся; принимаются результаты,
  зафиксированные в `self-check.md` round-03 (module `verify` — BUILD
  SUCCESS: 26 unit + 22 IT; корневой `verify` — BUILD SUCCESS, 5 модулей),
  а также результаты round-02 (27 unit + 22 IT на предыдущем раунде).
  Изменения проверялись прямым чтением кода.

## Вердикт: **APPROVED**

Блокирующих нарушений нет. Все пункты DEC-019 исполнены; поведение API и
схема БД не изменились. Замечания — non-blocking (NB-01..NB-04 round-03
ниже; NB-02/NB-03 из round-02 переносятся в круг как не закрытые).

## Целевые требования DEC-019 (что именно ревьюируем)

| Пункт DEC-019 | Требование | Проверка | Результат |
|---|---|---|---|
| DEC-019.1 | убрать пакет `config`; `TaskProperties` → корневой пакет (`@ConfigurationProperties` сохранить); бин `Clock` → `ModelApplication` | код | **выполнено** |
| DEC-019.2 | удалить `ModuleInfo` (+`ModuleInfoTest`) | у‑код/glob | **выполнено** |
| DEC-019.3 | аудит исходного кода на ненужные классы, убрать лишнее | `changes.md` «Аудит» + код | **выполнено** |

## Пункт 1. Доменная модель и схема (design §5, §6.1)

**Соответствует — без изменений относительно round-02.**

- `domain/Task.java`: сохранены `@Entity`, `@Table("task")`, поля и колонки
  без изменений. **Удалён** публичный 3-аргументный конструктор
  `Task(String, Urgency, String)` (NB-01 round-02): в main/test-коде не
  вызывался (grep — совпадений в `src/**` нет), `createdAt` задаётся
  только из `Clock` сервиса (design §5.1/§9). Остались: публичный
  4-аргументный `Task(String, Urgency, String, Instant)` (id — app-
  generated), `protected Task()` (JPA), пакетно-видимый `Task(UUID,…)`
  (ADR-008 — `fromDto`/отсоединённая ссылка). ✅
- `domain/TaskState.java`: сущность, колонки, `UNIQUE (task_id, seq)`,
  `@OnDelete(CASCADE)` (DEC-017), `seq`/`startedAt` — без изменений.
  Атрибут `@JoinColumn(..., nullable = false)` остаётся (NB-02 round-02;
  избыточен, семантики не меняет, — не класс, по DEC-019 не требовалось
  к удалению). Схема БД не менялась. ✅
- `ModuleInfo`/`ModuleInfoTest` удалены; в `src/**` ссылок на
  `config`, `ModuleInfo`, `ClockConfiguration`, `config/` **нет** (grep —
  0 совпадений). ✅

## Пункт 2. REST-контракт (design §7.1/7.2)

**Соответствует.** `TaskController`, DTO (`dto.Task`, `dto.TaskState`,
`dto.ApiError`), валидация, игнорирование системных полей сервисом — без
изменений. Поведение API не изменилось (подтверждено 22 зелёными IT в
`verify`). ✅

## Пункт 3. Слои и DI (design §8, ADR-008)

**Соответствует.**

- `TaskProperties` — **корневой пакет** `net.tyt.process.model`,
  `@ConfigurationProperties(prefix = "process-model")`, подгруппа
  `task.initialState`, дефолт «СОЗДАНА» — содержание идентично
  round-01/02 (перенос, не переписывание). ✅
- `ModelApplication`: `@SpringBootApplication` +
  `@EnableConfigurationProperties(TaskProperties.class)` (один пакет —
  импорт не требуется); объявлен `@Bean Clock clock()` →
  `Clock.systemUTC()` (UTC, ADR-003). 🔁
- Пакет `config/` отсутствует (glob main — нет каталога/файлов
  `config`); `config/ClockConfiguration` удалён. ✅
- `TaskService` — DI только через конструктор (4 аргумента, включая
  `TaskProperties` и `Clock`); импорт `TaskProperties` — из корневого
  пакета; конвенция импортов §8 соблюдена (`dto.*` simple-name, `domain.*`
  FQCN). ✅
- `ModuleInfo` удалён — скелет в логике не использовался (аудит
  `changes.md`). ✅

## Пункт 4. Транзакции (§6.3)

**Соответствует** — `TaskService` (методы, аннотации `@Transactional`/
`readOnly`, `seq = max+1`, проброс `DataIntegrityViolationException` → 500)
без изменений. ✅

## Пункт 5. Обработчик ошибок (ADR-004)

**Соответствует** — `GlobalExceptionHandler`/`TaskNotFoundException` без
изменений; коды 400/404/500 и единый формат сохранены (22 IT зелёные). ✅

## Пункт 6. `application.yml` / конфигурация (design §10.1/10.3)

**Соответствует.** `application.yml` не изменялся: `server.port: 8081`,
файловый H2 (`jdbc:h2:file:./data/h2/tasks;DB_CLOSE_DELAY=-1`, без
in-memory), `ddl-auto: update`, `open-in-view: false`, без `spring.flyway`,
actuator `health,info`, `process-model.task.initial-state: СОЗДАНА`
(ключ не тронут — биндинг перенесённого `TaskProperties` сохранён,
подтверждено unit-тестом `createTaskUsesInitialStateFromTaskProperties`). ✅

## Пункт 7. Unit-тесты (design §14.1)

**Соответствует.**

- `service/TaskServiceTest` — **15 тестов** (все 5 публичных методов,
  фиксированный `Clock`, `seq=1`/`max+1`, ASC-порядок, игнор системных
  полей, конфликт `UNIQUE`), без Spring-контекста. Изменён **только**
  импорт `TaskProperties` (корневой пакет) — сам набор тестов не менялся. ✅
- `domain/TaskDtoTest` — 6; `domain/TaskStateDtoTest` — 5. ✅
- `ModuleInfoTest` удалён (glob test — отсутствует). ✅
- Итог: 26 unit зелёные (`verify` — module), 22 IT зелёные (`verify` —
  module; корневой `verify` — 5 модулей BUILD SUCCESS). ✅

## Пункт 8. Качество (java-spring.md)

**Соответствует** (в рамках доступного инструмента).

- `System.out.println`/`System.err.println`, закомментированный код,
  `TODO`/`FIXME` — нет (grep). ✅
- Секретов/реальных данных — нет; `.gitkeep` удалён (каталог ресурсов не
  пуст). ✅
- `pom.xml` (корневой и модуля) — не изменялся; surefire/failsafe
  настроены ранее. ✅
- Аудит DEC-019.3 выполнен осмысленно: удалены только действительно
  неиспользуемые объекты (`ModuleInfo`, неиспользуемый конструктор,
  `.gitkeep`); все остальные классы обоснованы дизайном/требованиями
  (`changes.md` «Аудит», таблицы main-сохранено/test). ✅

## Замечания

### Блокирующие

Нет.

### Non-blocking

- **NB-01 (round-03)** — в `process-model/target/surefire-reports/`
  остаются устаревшие отчёты прошлых раундов (`TaskMapperTest`,
  `ModuleInfoTest`); файлы-остатки `target/` (не в git, не компилируются,
  классы удалены, на сборку не влияют). Документировано разработчиком в
  `self-check.md` §примечание. Рекомендация: `./mvnw clean` перед
  итоговой сдачей `verify`.
- **NB-02 (перенесён round-02)** — `domain/TaskState.java`,
  `@JoinColumn(name = "task_id", nullable = false)` избыточно
  (`optional = false`). Не класс — по DEC-019 не требовалось. Не
  блокирует.
- **NB-03 (перенесён round-02)** — `GlobalExceptionHandler`:
  `log.warn(..., ex.getMessage())` при нечитаемом теле теоретически
  может вывести фрагмент тела (риск PII, §11). Не класс; в круг
  round-03 не входил. Рекомендация — отдельная задача (диагностика/лог
  без `getMessage()`).
- **NB-04 (процессное)** — повторная сборка/`dependency:tree` не
  запускались (shell недоступен ревьюеру); приняты зафиксированные
  результаты `self-check.md` round-03. Для финальной сдачи рекомендуется
  менеджеру обеспечить выполнение `clean verify` (см. NB-01).

## Ответы на вопросы разработчика (round-03)

Вопросов нет (`questions-to-manager.md` — 0). Неблокирующее наблюдение из
round-03 о расхождении `design.md` §8/§10.3 с фактическим размещением
(пакет `config/`) — **закрыто** в рамках данного ревью ревизией 3
`design.md`.

## Вывод

Реализация round-03 соответствует дизайн-редакции 3 (после актуализации
по DEC-019) и закрывает все три пункта DEC-019 без изменений поведения
API и схемы БД. Отклонений, нарушающих согласованный дизайн
(DEC-016 + DEC-019), нет.

**Вердикт: APPROVED.** Переход к шагу TESTING (повтор; IT — зона
тестировщика).
