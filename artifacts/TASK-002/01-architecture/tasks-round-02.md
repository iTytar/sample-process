# Задачи разработки — TASK-002, round-02 (основание DEC-014)

- Основание: `design.md` **ревизия 2** (2026-12-01, основание DEC-014),
  ADR-006, ADR-007, ADR-008 (+ ADR-002/003/004/005 в актуальной редакции),
  `00-intake/decisions.md` (DEC-014).
- `tasks.md` (T-01..T-06) — состав **round-01**, исполнен; сохраняется для
  истории и не перезаписывается.
- Round-02 — **рефакторинг кода round-01 под ревизию 2**, а не новая
  реализация: переименование `TaskStateHistory` → `TaskState`, UUID-ключи +
  `seq`, удаление Flyway, DTO ровно 2 + `toDto()/fromDto()`, переделка
  сервиса/контроллера/тестов.
- Все команды — **из корня проекта** (NFR-05), через `./mvnw`.

## Зона записи разработчика (строго)

- `process-model/src/main/**`
- `process-model/src/test/**` — **кроме `*IT.java`** (IT — зона тестировщика)
- `process-model/pom.xml`
- `artifacts/TASK-002/02-development/**` (round-02)

Запрещено: `*IT.java`, `src/test/resources/**` (зона тестировщика),
корневой `.gitignore`, другие модули, root pom.
Отклонения от дизайна — только через `questions-to-manager.md` (не
«чинить молча», паттерн round-01).

Порядок: T-07 → T-08 → T-09 → T-10 → T-11 → T-12 (последовательный).

## T-07: Убрать Flyway, схема — Hibernate `ddl-auto=update` (ADR-007)

- Зависимости: — (можно первым)
- Действия (design.md §3.1, §6.1, §10.1):
  - `process-model/pom.xml`: **удалить** `org.springframework.boot:spring-boot-starter-flyway`
    и `org.flywaydb:flyway-core` (вместе с комментариями DEC-011/DEC-012 —
    для round-02 неприменимы);
  - **удалить** `process-model/src/main/resources/db/migration/V1__init.sql`
    (и каталог `db/migration/`, если пуст);
  - `application.yml`: **удалить** блок `spring.flyway`; `ddl-auto`:
    `validate` → **`update`**; остальное — без изменений (порт 8081,
    URL H2 `jdbc:h2:file:./data/h2/tasks;DB_CLOSE_DELAY=-1`,
    `open-in-view: false`, actuator `health,info`).
- Критерии готовности:
  - `./mvnw -B -pl process-model verify` → BUILD SUCCESS;
  - `./mvnw -B -pl process-model dependency:tree` — нет `flyway-*`;
  - каталог `db/migration/` отсутствует; `application.yml` без
    `spring.flyway`, `ddl-auto: update`;
  - приложение стартует на чистом `data/` и создаёт схему из сущностей
    (smoke — в T-12; здесь — заготовка).
- Ожидаемые тесты: `ModuleInfoTest` остаётся зелёным.
- AC: FR-04 (часть), NFR-05; механика AC-05.

## T-08: Доменная модель — `TaskState`, UUID-ключи, `seq` (ADR-006, §5)

- Зависимости: T-07
- Действия (design.md §5, §6.1):
  - **переименовать** `domain/TaskStateHistory.java` → `domain/TaskState.java`:
    - `@Table(name = "task_state")`;
    - `id` — `UUID` (PK), генерируется приложением: `UUID.randomUUID()` в
      конструкторе (без `@GeneratedValue`);
    - `task` — `@ManyToOne(fetch = LAZY, optional = false)`,
      `@JoinColumn(name = "task_id")`, `@OnDelete(OnDeleteAction.CASCADE)`
      (заменяет плоское поле `taskId` round-01; FK `ON DELETE CASCADE`);
    - `state` (VARCHAR(100) NOT NULL), `startedAt` (TIMESTAMP(6) NOT NULL) —
      без изменений;
    - `seq` — `Long`, колонка `seq BIGINT NOT NULL`;
      `@Table(..., uniqueConstraints = @UniqueConstraint(
        name = "uq_task_state_task_seq", columnNames = {"task_id", "seq"}))`;
    - конструктор `TaskState(Task task, String state, Instant startedAt,
      Long seq)` (id — `UUID.randomUUID()`) + protected no-arg для JPA;
  - `domain/Task.java` — поля без изменений (id UUID уже app-generated);
    `toDto()/fromDto()` — в T-09;
  - `repository/TaskStateHistoryRepository.java` →
    `repository/TaskStateRepository.java` (`JpaRepository<TaskState, UUID>`):
    `List<TaskState> findByTaskIdOrderBySeqAsc(UUID taskId);`
    `Optional<TaskState> findFirstByTaskIdOrderBySeqDesc(UUID taskId);`
  - `repository/TaskRepository.java` — без изменений.
- Критерии готовности:
  - **Оговорка о компиляции:** T-08..T-10 — единый рабочий цикл (один
    коммит): пока не переделаны сервис/контроллер (T-10), модуль
    `process-model` может временно не компилироваться (сервис round-01
    ссылается на `TaskStateHistory`, старые DTO и `TaskMapper`).
    Гейт сборки — на T-10.
  - схема при старте на чистом `data/`: таблицы `task`, `task_state`
    (колонки `id UUID`, `task_id UUID NOT NULL` FK CASCADE, `state`,
    `started_at TIMESTAMP(6)`, `seq BIGINT NOT NULL`,
    `UNIQUE (task_id, seq)`) — проверить в smoke T-12.
- Ожидаемые тесты: — (покрытие — unit T-11, IT тестировщика).
- AC: FR-02/FR-03 (схема, порядок), AC-03/AC-04 (механика).

## T-09: DTO ровно 2 + `toDto()`/`fromDto()`; маппер упраздняется (ADR-008, §7.2, §8)

- Зависимости: T-08
- Действия (design.md §7.2, §8, ADR-008):
  - **создать** `dto/Task.java` (record): `UUID id, String name,
    Urgency urgency, String assignee, Instant createdAt`;
    валидация: `@NotBlank @Size(max = 255)` — `name`, `@NotNull` —
    `urgency`, `@Size(max = 255)` — `assignee` (остальные компоненты —
    без ограничений);
  - **создать** `dto/TaskState.java` (record): `UUID id, UUID taskId,
    String state, Instant startedAt, Long seq`;
    валидация: `@NotBlank @Size(max = 100)` — `state` (остальные — без
    ограничений);
  - **удалить** из `dto/`: `TaskCreateRequest`, `TaskResponse`,
    `TaskStateChangeRequest`, `TaskStateResponse`, `TaskStateEntryResponse`,
    `TaskHistoryResponse` (`ApiError` — **оставить** без изменений);
  - **добавить** в `domain/Task`: `toDto()` (все 5 полей) и
    `static fromDto(dto.Task)` (полный зеркальный маппинг,
    `fromDto(null) → null`);
  - **добавить** в `domain/TaskState`: `toDto()` (`taskId = task.getId()`,
    все 5 полей) и `static fromDto(dto.TaskState)` (полный зеркальный
    маппинг; ссылку `Task` — отсоединённую с заданным только `id`;
    `fromDto(null) → null`);
  - **удалить** `mapper/TaskMapper.java` (пакет `mapper/` — целиком) и
    `src/test/.../mapper/TaskMapperTest.java`.
- Критерии готовности:
  - см. оговорку о компиляции T-08 (гейт сборки — на T-10);
  - в `dto/` ровно 3 класса: `Task`, `TaskState`, `ApiError`;
  - пакета `mapper/` нет; конвертация — только `toDto()/fromDto()`
    в сущностях, без рефлексии.
- Ожидаемые тесты: — (round-trip-тесты — T-11).
- AC: NFR-05; контракт AC-01..AC-04 (формы тел).

## T-10: Сервис и контроллер на новом контракте (design.md §7.1, §9)

- Зависимости: T-09
- Действия (design.md §9, §6.3, §7.1):
  - `service/TaskService.java` — контракт §9:
    `Task createTask(Task)`, `Task getTask(UUID)`,
    `List<TaskState> getHistory(UUID)`, `TaskState getCurrentState(UUID)`,
    `TaskState changeState(UUID, TaskState)` (типы `Task`/`TaskState` —
    из `dto.*`, simple-name; сущности `domain.*` — FQCN, конвенция §8);
    `createTask`: `new domain.Task(request.name(), request.urgency(),
    request.assignee(), now)` + начальная запись `seq = 1` одной
    транзакцией; `changeState`: `seq = max(seq)+1`
    (`findFirstByTaskIdOrderBySeqDesc`), системные поля из тела запроса
    игнорируются; `@Transactional`/`@Transactional(readOnly = true)` по §6.3;
  - `controller/TaskController.java` — 5 эндпоинтов §7.1: тела
    `dto.Task` (1) / `dto.TaskState` (5), `@Valid` на телах, `201` +
    `Location` при создании; история — возвращает `List<dto.TaskState>`
    (JSON-массив); без бизнес-логики;
  - `exception/GlobalExceptionHandler.java` — без изменений (проверить:
    `DataIntegrityViolationException` → generic 500 «Внутренняя ошибка
    сервера», ERROR-лог).
- Критерии готовности:
  - `./mvnw -B -pl process-model verify` → BUILD SUCCESS;
  - DI только через конструктор; в контроллере нет бизнес-логики;
  - конвенция импортов §8 соблюдена (simple-name `dto.*` в
    service/controller; FQCN `domain.*`);
  - нет `System.out.println`, нет закомментированного кода.
- Ожидаемые тесты: покрываются в T-11; остальное — IT.
- AC: AC-01..AC-04 (контракт и логика), NFR-05.

## T-11: Unit-тесты ревизии 2 (без Spring-контекста)

- Зависимости: T-10
- Действия (design.md §14.1):
  - **переделать** `service/TaskServiceTest` под контракт §9:
    сценарии round-01 + новые ассерты: начальная запись `seq = 1`;
    `changeState` → `seq = max + 1`; порядок `getHistory` по `seq ASC`;
    `getCurrentState` → запись с `max(seq)`; системные поля из тела
    запроса игнорируются (в сущности — id/createdAt/startedAt/seq
    системные); конфликт `UNIQUE (task_id, seq)`
    (`DataIntegrityViolationException` от `save`) → пробрасывается;
  - **создать** `domain/TaskDtoTest`: round-trip `toDto/fromDto`
    (все поля, `assignee = null`, все `Urgency`), `fromDto(null) → null`;
  - **создать** `domain/TaskStateDtoTest`: round-trip (все поля, включая
    `seq`), `fromDto(null) → null`, `fromDto` → отсоединённый `Task`
    с тем же `taskId`, `toDto` выводит `taskId` без инициализации ссылки;
  - **удалить** `mapper/TaskMapperTest` (выполнено в T-09 — проверить).
- Критерии готовности:
  - `./mvnw -B -pl process-model test` → BUILD SUCCESS, все unit-тесты
    зелёные;
  - все публичные методы `TaskService` покрыты (правило стека);
  - unit-тесты не поднимают Spring-контекст, не создают `./data/h2`,
    не зависят от сети.
- Ожидаемые тесты: сами тесты — `TaskServiceTest`, `TaskDtoTest`,
  `TaskStateDtoTest`; `ModuleInfoTest` не трогать.
- AC: AC-01..AC-04 (unit-уровень).

## T-12: Финальная проверка и отчёт round-02

- Зависимости: T-11
- Действия:
  - **удалить** локальный каталог `process-model/data/` (файлы round-01,
    включая «сиротскую» таблицу `task_state_history` — ADR-007, §6.2),
    чтобы smoke шёл на чистом файле;
  - `./mvnw -B verify` из корня → BUILD SUCCESS (4 модуля; surefire unit,
    failsafe — IT gateway'я; `*IT` process-model появятся на шаге TESTING);
  - (опционально, результат — в `self-check.md`) smoke-запуск
    `./mvnw -B -pl process-model spring-boot:run` из корня: схема создана
    Hibernate'ом (таблицы `task`, `task_state`, `UNIQUE (task_id, seq)`,
    FK CASCADE — проверить `INFORMATION_SCHEMA`/SQL-запросом или дампом
    схемы), 5 эндпоинтов по §7.1 (включая: история — массив `TaskState[]`
    с `seq`; `PUT` с телом `{"state":"В РАБОТЕ"}`; 400/404-кейсы;
    actuator health/info), остановка; персистентность — файл
    `tasks.mv.db` остался; повторный старт — данные видны
    (подтверждение `ddl-auto=update`, AC-05);
  - заполнить `02-development/round-02/changes.md`
    (файл → изменение → причина → задача T-NN, основание DEC-014) и
    `self-check.md` (команды + результаты, включая версии/расхождения,
    если находились).
- Критерии готовности:
  - корневой `./mvnw -B verify` → BUILD SUCCESS;
  - `changes.md` и `self-check.md` заполнены по шаблонам;
  - в git не попали файлы `data/**` и `target/**`;
  - в репозитории нет: `db/migration/**`, flyway-зависимостей,
    `mapper/`, 6 старых DTO, `TaskStateHistory*`.
- Ожидаемые тесты: — (сборочная проверка; IT будут в шаге TESTING).
- AC: AC-05 (smoke), AC-06 (частично — финальное подтверждение — тестировщик).

## Соответствие задач критериям приёмки (IT — зона тестировщика)

| AC | Дизайн (рев. 2) | Unit (T-11) | IT (тестировщик) |
|---|---|---|---|
| AC-01 | §7.1-1, §9 | createTask: createdAt, seq=1 | POST → 201, id/createdAt ≈ now, 400-кейсы |
| AC-02 | §5.2, §6.3 | createTask: первая запись | history = [«СОЗДАНА», seq=1, taskId] |
| AC-03 | §5.3, §7.1-5 | changeState + порядок по seq | PUT → 200 (seq=2), history [1,2], порядок |
| AC-04 | §5.3, §7.1-4 | getCurrentState = max(seq) | GET /state = последняя запись history |
| AC-05 | §6.1–6.2, §14.2 | — | два запуска на одном файловом H2 (@TempDir); update не дропнет схему |
| AC-06 | §13 | — | `./mvnw -B verify` → BUILD SUCCESS |
