# Changes: TASK-002, 02-development, round-02

- Роль: developer
- Дата: 2026-12-01
- Основание: DEC-014 (правки пользователя), DESIGN_CHANGE; design.md **ревизия 2**,
  ADR-006/007/008; задачи T-07..T-12 (`tasks-round-02.md`).

## Таблица изменений

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `process-model/pom.xml` | Удалены зависимости `spring-boot-starter-flyway`, `flyway-core` (и комментарии round-01 DEC-011/DEC-012 — для round-02 неприменимы) | ADR-007 (DEC-014): схема БД — через Hibernate `ddl-auto=update`, Flyway удалён | T-07 |
| `process-model/src/main/resources/db/migration/V1__init.sql` | **Удалён** (вместе с каталогом `db/migration/`) | ADR-007: SQL-миграции больше нет; схема создаётся из сущностей | T-07 |
| `process-model/src/main/resources/application.yml` | Удалён блок `spring.flyway`; `ddl-auto: validate` → `ddl-auto: update` | ADR-007 (design §10.1): создание+обновление схемы через Hibernate | T-07 |
| `process-model/src/main/java/net/tyt/process/model/domain/TaskState.java` | **Создан** (ex `TaskStateHistory`, переименован, DEC-014): `@Table("task_state", uniqueConstraints = uq_task_state_task_seq (task_id, seq))`; `id UUID` PK app-generated (`UUID.randomUUID()`, без `@GeneratedValue`); `task @ManyToOne(LAZY, optional=false)` + `@JoinColumn(task_id)` + `@OnDelete(action = OnDeleteAction.CASCADE)`; `state VARCHAR(100) NOT NULL`; `started_at TIMESTAMP(6) NOT NULL`; `seq BIGINT NOT NULL`; конструктор `(Task, String, Instant, Long)` + protected no-arg; `toDto()` / `static fromDto(dto.TaskState)` (ADR-008) | ADR-006/ADR-008 (design §5.2): все id — UUID, порядок записей — `seq` на задачу, `UNIQUE (task_id, seq)`, FK CASCADE; 2 DTO по паттерну референса | T-08, T-09 |
| `process-model/src/main/java/net/tyt/process/model/domain/TaskStateHistory.java` | **Удалён** | Переименование в `TaskState` (DEC-014) | T-08 |
| `process-model/src/main/java/net/tyt/process/model/domain/Task.java` | Добавлен пакетно-приватный конструктор `(UUID id, ...)` (служебный: для `fromDto` и отсоединённой ссылки в `TaskState.fromDto`); `public Task(name, urgency, assignee, createdAt)` делегирует ему с `UUID.randomUUID()`; добавлены `toDto()` / `static fromDto(dto.Task)` (полный зеркальный маппинг 5 полей, `fromDto(null) → null`, FQCN `dto.Task` — simple-name конфликт); Javadoc: `TaskStateHistoryRepository` → `TaskStateRepository` | ADR-008 (design §5.1, §7.2, §14.1): «id/createdAt зеркально», «отсоединённая ссылка Task с заданным только id» | T-09 |
| `process-model/src/main/java/net/tyt/process/model/repository/TaskStateRepository.java` | **Создан** (ex `TaskStateHistoryRepository`): `JpaRepository<TaskState, UUID>`; `findByTaskIdOrderBySeqAsc(UUID)`, `findFirstByTaskIdOrderBySeqDesc(UUID)` | design §5.4 (ADR-006): история по `seq ASC`, текущее — `max(seq)` | T-08 |
| `process-model/src/main/java/net/tyt/process/model/repository/TaskStateHistoryRepository.java` | **Удалён** | Переименование (DEC-014) + смена порядка с `startedAt,id` на `seq` (ADR-006) | T-08 |
| `process-model/src/main/java/net/tyt/process/model/repository/TaskRepository.java` | Без изменений | design §5.4 | T-08 |
| `process-model/src/main/java/net/tyt/process/model/dto/Task.java` | **Создан** (record): `id UUID, name, urgency, assignee, createdAt`; валидация: `@NotBlank @Size(255)` — name, `@NotNull` — urgency, `@Size(255)` — assignee; id/createdAt — без ограничений (системные) | ADR-008 (design §7.2): ровно 2 DTO, поля как у сущности | T-09 |
| `process-model/src/main/java/net/tyt/process/model/dto/TaskState.java` | **Создан** (record): `id UUID, taskId UUID, state, startedAt, seq`; валидация: `@NotBlank @Size(100)` — state; остальные — без ограничений (системные) | ADR-008 (design §7.2) | T-09 |
| `process-model/src/main/java/net/tyt/process/model/dto/TaskCreateRequest.java` | **Удалён** | ADR-008: 7 DTO ревизии 1 → ровно 2; роль входа `dto.Task` | T-09 |
| `process-model/src/main/java/net/tyt/process/model/dto/TaskResponse.java` | **Удалён** | ADR-008: роль выхода `dto.Task` | T-09 |
| `process-model/src/main/java/net/tyt/process/model/dto/TaskStateChangeRequest.java` | **Удалён** | ADR-008: роль входа `dto.TaskState` | T-09 |
| `process-model/src/main/java/net/tyt/process/model/dto/TaskStateResponse.java` | **Удалён** | ADR-008: роль выхода `dto.TaskState` | T-09 |
| `process-model/src/main/java/net/tyt/process/model/dto/TaskStateEntryResponse.java` | **Удалён** | ADR-008: роль выхода `dto.TaskState` | T-09 |
| `process-model/src/main/java/net/tyt/process/model/dto/TaskHistoryResponse.java` | **Удалён** | ADR-008: история — JSON-массив `TaskState[]` (design §7.1, эндпоинт 3) | T-09 |
| `process-model/src/main/java/net/tyt/process/model/dto/ApiError.java` | Без изменений | ADR-004/ADR-008: служебный DTO ошибок остаётся | T-09 |
| `process-model/src/main/java/net/tyt/process/model/mapper/TaskMapper.java` | **Удалён** (пакет `mapper/` целиком) | ADR-008: маппер упразднён, маппинг — `toDto()/fromDto()` в сущностях | T-09 |
| `process-model/src/main/java/net/tyt/process/model/service/TaskService.java` | Переписан под контракт design §9: `Task createTask(Task)`, `Task getTask(UUID)`, `List<TaskState> getHistory(UUID)`, `TaskState getCurrentState(UUID)`, `TaskState changeState(UUID, TaskState)` (simple-name `dto.*`, сущности — FQCN `domain.*`); `createTask` — начальная запись `seq = 1`; `changeState` — `findById` (сущность для FK) + `seq = max(seq)+1`, системные поля из тела игнорируются; `@Transactional`/`@Transactional(readOnly = true)` по §6.3 | REV-2 (design §9, §6.3): новый REST-контракт на 2 DTO, порядок по `seq` | T-10 |
| `process-model/src/main/java/net/tyt/process/model/controller/TaskController.java` | Переписан: 5 эндпоинтов §7.1 — POST 201+Location (тело `dto.Task`), GET `/{id}` → `Task`, GET `/{id}/history` → JSON-массив `List<TaskState>`, GET `/{id}/state` → `TaskState` (max seq), PUT `/{id}/state` (тело `dto.TaskState`, зачётно `state`); `@Valid` на телах | REV-2 (design §7.1, ADR-008): история — массив `TaskState[]`, тела — ровно 2 DTO | T-10 |
| `process-model/src/main/java/net/tyt/process/model/exception/GlobalExceptionHandler.java` | Без изменений (проверен) | design §7.3: `DataIntegrityViolationException` покрывается generic `@ExceptionHandler(Exception.class)` → 500 «Внутренняя ошибка сервера» + ERROR-лог | T-10 |
| `process-model/src/main/java/net/tyt/process/model/exception/TaskNotFoundException.java` | Без изменений | design §7.3 (404) | T-10 |
| `process-model/src/main/java/net/tyt/process/model/config/TaskProperties.java` | Без изменений | design §10.3 | T-10 |
| `process-model/src/main/java/net/tyt/process/model/config/ClockConfiguration.java` | Без изменений | design §9 (инжектируемый `Clock`) | T-10 |
| `process-model/src/main/java/net/tyt/process/model/ModelApplication.java` | Без изменений | — | — |
| `process-model/src/main/java/net/tyt/process/model/ModuleInfo.java` | Без изменений | design §3.2: скелет сохраняется | T-08 |
| `process-model/src/test/java/net/tyt/process/model/service/TaskServiceTest.java` | Переписан под контракт §9/§14.1 (обновлён в рабочем цикле T-08..T-10 — тестовые источники должны компилироваться для гейта T-10): `createTask` — `seq = 1`, `createdAt = now`, системные поля из тела запроса игнорируются (id/createdAt ≠ из тела); `getHistory` — порядок `seq ASC`; `getCurrentState` — запись `max(seq)`; `changeState` — `seq = max+1`, системные поля из тела игнорируются (id/startedAt/seq ≠ из тела), повтор состояния — без дедупликации, конфликт `UNIQUE (task_id, seq)` (`DataIntegrityViolationException` от `save`) → пробрасывается | design §14.1 (T-11): сценарии ревизии 2 | T-10 (цикл), T-11 |
| `process-model/src/test/java/net/tyt/process/model/domain/TaskDtoTest.java` | **Создан** (6 тестов): round-trip `Task → dto → Task` (все 5 полей, `id`/`createdAt` зеркально), `assignee = null`, все значения `Urgency`, `fromDto(null) → null` | design §14.1 (T-11): конвертация `toDto()/fromDto()` (ADR-008) | T-11 |
| `process-model/src/test/java/net/tyt/process/model/domain/TaskStateDtoTest.java` | **Создан** (5 тестов): round-trip всех полей (вкл. `seq`), `fromDto(null) → null`, `fromDto` → отсоединённый `Task` с тем же `taskId` (остальные поля null), `toDto` выводит `taskId` без инициализации ссылки | design §14.1 (T-11) | T-11 |
| `process-model/src/test/java/net/tyt/process/model/mapper/TaskMapperTest.java` | **Удалён** (пакет `mapper/` в тестах целиком) | ADR-008: маппер упразднён | T-09 |
| `process-model/src/test/java/net/tyt/process/model/ModuleInfoTest.java` | Без изменений | design §14.1 | T-11 |
| `process-model/data/` | **Удалён локально** (остаток round-01: таблицы `task_state_history`, `flyway_schema_history` — `update` их не дропнет, §6.2) | design §6.2 (T-12): smoke на чистом файле H2 | T-12 |

## Отклонения/адаптации реализации (Boot 4.2.0 / JPA 3.2)

1. **`@OnDelete` — `org.hibernate.annotations.OnDelete`** (а не `jakarta.persistence`):
   в `jakarta.persistence-api 3.2.0` (из BOM Boot 4.2.0) аннотации `OnDelete`/
   `OnDeleteAction` **нет** (проверено содержимым jar); в Hibernate 7.4.15 —
   `org.hibernate.annotations.OnDelete` + `OnDeleteAction`. Семантика дизайна
   («`@OnDelete(OnDeleteAction.CASCADE)` — FK `ON DELETE CASCADE»») сохранена
   в полной мере; элемент аннотации — `action =` (у Hibernate-аннотации нет
   `value()`). Зафиксировано в questions-to-manager.md (Q-DEV-01).
2. `Task.fromDto` / отсоединённая ссылка `Task` в `TaskState.fromDto` —
   реализованы через служебный пакетно-приватный конструктор `Task(UUID, ...)`
   (референс `activity-analizer` использует no-arg + setters; в process-model
   сущности без setters, конструкторный путь — аналогично «явный, без
   рефлексии»); `fromDto` в `TaskState` присваивает поля через protected
   no-arg-конструктор (то же, что в референсе: no-arg + заполнение построчно).
