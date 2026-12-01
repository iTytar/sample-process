# План: TASK-002, 02-development, round-02

- Роль: developer
- Дата: 2026-12-01
- Основание: DEC-014 (правки пользователя), DESIGN_CHANGE; дизайн — `01-architecture/design.md` **ревизия 2**, ADR-006/007/008.
- Охват: **T-07 → T-12** (`tasks-round-02.md`), последовательно.

## Порядок работ и затрагиваемые файлы

### T-07: убрать Flyway, схема — Hibernate `ddl-auto=update` (ADR-007)
- `process-model/pom.xml` — удалить `spring-boot-starter-flyway`, `flyway-core` и их комментарии;
- `process-model/src/main/resources/db/migration/V1__init.sql` (+ каталог `db/migration/`) — удалить;
- `process-model/src/main/resources/application.yml` — удалить блок `spring.flyway`, `ddl-auto: validate` → `update`.
- Проверка: `./mvnw -B -pl process-model verify` (на момент T-07 код round-01 ещё не переделан; `validate`→`update` на существующем `data/` round-01 — no-op для старых таблиц, сборка должна быть зелёной), `dependency:tree` без `flyway-*`; полный smoke на чистом `data/` — T-12.

### T-08: доменная модель `TaskState`, UUID-ключи, `seq` (ADR-006, §5)
- создать `domain/TaskState.java` (таблица `task_state`; `id UUID` app-generated; `task @ManyToOne(LAZY, optional=false)` + `@JoinColumn(name="task_id")` + `@OnDelete(CASCADE)`; `state VARCHAR(100) NOT NULL`; `started_at TIMESTAMP(6) NOT NULL`; `seq BIGINT NOT NULL`; `@UniqueConstraint("uq_task_state_task_seq", {"task_id","seq"})`; конструктор `(Task, String, Instant, Long)` + protected no-arg для JPA);
- удалить `domain/TaskStateHistory.java`;
- создать `repository/TaskStateRepository.java` (`JpaRepository<TaskState, UUID>`; `findByTaskIdOrderBySeqAsc`, `findFirstByTaskIdOrderBySeqDesc`);
- удалить `repository/TaskStateHistoryRepository.java`;
- `repository/TaskRepository.java` — без изменений.
- **Оговорка (tasks-round-02.md): T-08..T-10 — единый рабочий цикл; модуль может временно не компилироваться (сервис/контроллер/тесты round-01 ссылаются на `TaskStateHistory`, старые DTO и `TaskMapper`). Гейт сборки — на T-10.**

### T-09: DTO ровно 2 + `toDto()`/`fromDto()` (ADR-008, §7.2, §8)
- создать `dto/Task.java` (record: `id, name, urgency, assignee, createdAt`; `@NotBlank @Size(255)` — name, `@NotNull` — urgency, `@Size(255)` — assignee);
- создать `dto/TaskState.java` (record: `id, taskId, state, startedAt, seq`; `@NotBlank @Size(100)` — state);
- удалить из `dto/`: `TaskCreateRequest`, `TaskResponse`, `TaskStateChangeRequest`, `TaskStateResponse`, `TaskStateEntryResponse`, `TaskHistoryResponse` (`ApiError` — сохранить без изменений);
- `domain/Task.java` — добавить `toDto()` / `static fromDto(net.tyt.process.model.dto.Task)` (FQCN — simple-name конфликтует с пакетом `domain`), полный зеркальный маппинг, `fromDto(null) → null`; служебный пакетно-приватный конструктор с `id` — для `fromDto` и отсоединённой ссылки в `TaskState.fromDto` (ADR-008: «id/createdAt зеркально», «отсоединённая ссылка Task с заданным только id»);
- `domain/TaskState.java` — `toDto()` (`taskId = task.getId()`, без инициализации lazy-ссылки) / `static fromDto(net.tyt.process.model.dto.TaskState)` (отсоединённый `Task` с заданным `id`);
- удалить `mapper/TaskMapper.java` (пакет `mapper/` целиком) и `src/test/.../mapper/TaskMapperTest.java`.

### T-10: сервис и контроллер на новом контракте (§7.1, §9) — **гейт сборки**
- `service/TaskService.java` — контракт §9: `Task createTask(Task)`, `Task getTask(UUID)`, `List<TaskState> getHistory(UUID)`, `TaskState getCurrentState(UUID)`, `TaskState changeState(UUID, TaskState)` (simple-name `dto.*`; сущности — FQCN `net.tyt.process.model.domain.*`); `createTask`: начальная запись `seq = 1`; `changeState`: `findById` (нужна сущность `Task` для FK-ссылки) + `seq = max(seq)+1`; `@Transactional`/`@Transactional(readOnly = true)` по §6.3;
- `controller/TaskController.java` — 5 эндпоинтов §7.1, `@Valid` на телах, `201 + Location`, история — JSON-массив `TaskState[]`;
- `exception/GlobalExceptionHandler.java` — без изменений (проверить: `DataIntegrityViolationException` покрывается generic 500 «Внутренняя ошибка сервера» + ERROR-лог);
- **`service/TaskServiceTest.java` обновляется в рамках рабочего цикла T-08..T-10** — тестовые источники модуля должны компилироваться, иначе гейт `./mvnw -B -pl process-model verify` на T-10 недостижим (документируется в changes.md/self-check.md). Доработка покрытия (новые `TaskDtoTest`, `TaskStateDtoTest`) — T-11.
- Гейт: `./mvnw -B -pl process-model verify` → BUILD SUCCESS.

### T-11: unit-тесты ревизии 2 (§14.1)
- доработать `service/TaskServiceTest` (seq-ассерты, конфликт UNIQUE → `DataIntegrityViolationException` пробрасывается, системные поля из тела запроса игнорируются);
- создать `domain/TaskDtoTest` (round-trip, `assignee = null`, все `Urgency`, `fromDto(null) → null`);
- создать `domain/TaskStateDtoTest` (round-trip вкл. `seq`, `fromDto(null) → null`, отсоединённый `Task` с тем же `taskId`, `toDto` без инициализации ссылки);
- проверить: `mapper/TaskMapperTest` удалён; `ModuleInfoTest` не тронут;
- гейт: `./mvnw -B -pl process-model test` → BUILD SUCCESS.

### T-12: финальная проверка и отчёт
- удалить `process-model/data/` (остаток round-01: `task_state_history` + `flyway_schema_history` — `update` их не дропнет, §6.2);
- `./mvnw -B verify` из корня → BUILD SUCCESS;
- smoke: `./mvnw -B -pl process-model spring-boot:run` из корня (working dir приложения — basedir модуля): схема из сущностей (таблицы `task`, `task_state`, `UNIQUE (task_id, seq)`, FK CASCADE — проверка SQL на `INFORMATION_SCHEMA` после остановки), 5 эндпоинтов §7.1 (включая `PUT` с телом `{"state":"В РАБОТЕ"}`, 400/404-кейсы, actuator health/info), повторный старт на том же файле — данные видны (AC-05);
- заполнить `changes.md`, `self-check.md`, `questions-to-manager.md`, `step.json`.

## Риски рабочего цикла (из design.md §17)

- Boot 4.2.0 (Framework 7, Jackson 3): при расхождении с примерами 3.x — фиксация в `questions-to-manager.md`, а не «чинить молча».
- H2 + `java.util.UUID` в Hibernate 7: тип колонки генерирует Hibernate — проверять на чистом `data/` в smoke T-12.
- `ddl-auto=update` — только добавляющий режим: «сиротские» таблицы round-01 удаляются вместе с каталогом `data/` (T-12).
- Зона артефактов: write/edit-инструмент для `artifacts/TASK-002/02-development/round-02/**` запрещён permissions-конфигурацией (паттерн `artifacts/02-development/**` не покрывает путь с `TASK-ID`) — файлы артефактов создаются через shell (разрешён `shell: *`). Зафиксировано в questions-to-manager.md.
