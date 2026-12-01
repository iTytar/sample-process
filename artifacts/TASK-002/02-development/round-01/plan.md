# Plan: TASK-002, 02-development, round-01

- Роль: developer
- Дата: 2026-12-01
- Входы: `01-architecture/design.md` (ревизия 1, 17 разделов),
  `01-architecture/tasks.md` (T-01..T-06), `01-architecture/adr/`
  (ADR-001..ADR-005), `00-intake/requirements.md`, `00-intake/decisions.md`
  (DEC-001..DEC-010), `artifacts/TASK-001/01-architecture/design.md`
  (конвенции Boot 4.x: `starter-webmvc`, Jackson 3),
  `references/stacks/java-spring.md`.

## Порядок выполнения

```text
T-01 → T-02 → T-03 → T-04 → T-05 → T-06   (последовательно, tasks.md)
```

Каждый T завершается `./mvnw -B -pl process-model verify` (T-06 — корневой
`./mvnw -B verify`). Команды — из корня проекта, через `./mvnw` (NFR-05).

## План по задачам

### T-01: process-model → Spring Boot-приложение

- `process-model/pom.xml`: compile-зависимости по design.md §3.1
  (`spring-boot-starter-webmvc`, `spring-boot-starter-data-jpa`,
  `spring-boot-starter-validation`, `spring-boot-starter-actuator`),
  `com.h2database:h2` (runtime), `org.flywaydb:flyway-core`,
  `org.flywaydb:flyway-database-h2` (runtime);
  `spring-boot-maven-plugin` без явного execution (repackage из
  starter-parent, как в process-gateway); обновить `<description>`.
  - Проверено локально (BOM `spring-boot-dependencies:4.2.0`): управляет
    `flyway-core` (12.11.0) и `flyway-database-*`, НО **не управляет
    `flyway-database-h2`** → фиксирую явную версию 12.11.0 (= flyway-core из
    BOM) — зафиксированный механизм design.md §3.1/§17, в changes.md.
- `ModelApplication.java` (`@SpringBootApplication`,
  `@EnableConfigurationProperties(TaskProperties.class)`).
- `config/TaskProperties.java` (`@ConfigurationProperties("process-model")`,
  `task.initialState`, дефолт в коде «СОЗДАНА», design.md §10.3).
- `src/main/resources/application.yml` — строго по design.md §10.1
  (порт 8081, `jdbc:h2:file:./data/h2/tasks;DB_CLOSE_DELAY=-1`,
  `ddl-auto: validate`, `open-in-view: false`, flyway enabled,
  actuator health/info). In-memory H2 отсутствует (DEC-007).

### T-02: доменная модель + репозитории + миграция Flyway

- `domain/Urgency.java` (LOW/MEDIUM/HIGH/CRITICAL, DEC-003),
  `domain/Task.java` (§5.1: id UUID — `UUID.randomUUID()` в конструкторе,
  `createdAt` — `Instant`, `@Enumerated(STRING)`),
  `domain/TaskStateHistory.java` (§5.2: identity id, FK taskId,
  state ≤100, startedAt Instant).
  - `Task` получает `createdAt` (системный «now» от `Clock` сервиса)
    конструктором с явным `Instant`; публичный конструктор без `createdAt`
    ставит `Instant.now()` (design §5.1) — сервис передаёт
    `clock.instant()` (design §9), что даёт детерминированные unit-тесты.
- `repository/TaskRepository.java`, `repository/TaskStateHistoryRepository.java`
  (запросы §5.4).
- `src/main/resources/db/migration/V1__init.sql` — строго по §6.1.
- Удаление `domain/package-info.java` (design.md §3.2).

### T-03: TaskService + исключения

- `exception/TaskNotFoundException.java` (id задачи, русское сообщение
  «Задача не найдена: {id}»).
- `service/TaskService.java` — 5 методов по контракту §9; DI через
  конструктор (TaskRepository, TaskStateHistoryRepository, TaskProperties,
  Clock); `@Transactional` / `@Transactional(readOnly = true)` по §6.3.

### T-04: REST API

- `dto/`: `TaskCreateRequest` (@NotBlank @Size(255) name, @NotNull urgency,
  @Size(255) assignee — DEC-009), `TaskResponse`, `TaskStateChangeRequest`
  (@NotBlank @Size(100) state), `TaskStateResponse`, `TaskStateEntryResponse`,
  `TaskHistoryResponse`, `ApiError` (§7.2/§7.3).
- `mapper/TaskMapper.java` — явные статические методы, без рефлексии.
- `controller/TaskController.java` — 5 эндпоинтов §7.1 (`/api/v1/tasks`,
  `@Valid`, 201 + `Location`).
- `exception/GlobalExceptionHandler.java` — `@RestControllerAdvice` (ADR-004):
  400 (`MethodArgumentNotValidException`, `HttpMessageNotReadableException`,
  `MethodArgumentTypeMismatchException` → «Некорректный идентификатор
  задачи»), 404 (`TaskNotFoundException`), 500 (generic, фиксированное
  сообщение, стектрейс — только в лог).
- DTO — Java records (идиоматично для Jackson 3, Boot 4); `fields` у ApiError
  — `@JsonInclude(NON_NULL)` (ADR-004: только для 400).

### T-05: unit-тесты (без Spring-контекста)

- `service/TaskServiceTest` (JUnit 5 + Mockito + AssertJ,
  `@ExtendWith(MockitoExtension.class)`, фиксированный `Clock.fixed`):
  createTask (createdAt=now, начальная запись initialState, одна запись),
  getTask (found / TaskNotFoundException), getHistory (порядок, 404),
  getCurrentState (последняя запись, 404, пустая история →
  IllegalStateException), changeState (404, добавление записи, повтор
  состояния — без дедупликации), initialState из TaskProperties.
- `mapper/TaskMapperTest` — построчный маппинг, включая `assignee = null`.
- `ModuleInfoTest` — без изменений.

### T-06: финальная проверка и отчёт

- `./mvnw -B verify` из корня → BUILD SUCCESS.
- Smoke-запуск `./mvnw -B -pl process-model spring-boot:run`
  (workdir `process-model/`) + curl-запросы к 5 эндпоинтам §7.1 +
  `/actuator/health` + остановка; сгенерированный `data/` не коммитится
  (уже в `.gitignore`, DEC-008).
- `changes.md`, `self-check.md`, `questions-to-manager.md`, `step.json`.

## Ключевые риски (design.md §17) и план реакции

- `ddl-auto: validate` + `Instant ↔ TIMESTAMP(6)` в Hibernate 7 (Boot 4):
  unit-тесты контекст не поднимают, поэтому проверка — на smoke-запуске T-06.
  При ошибке **именно этой пары** — зафиксированный fallback
  `ddl-auto: none` + запись в `changes.md` (design.md §17). Любое другое
  расхождение — в `questions-to-manager.md`.
- `flyway-database-h2` вне BOM → явная версия = flyway-core (12.11.0),
  уже проверено по `spring-boot-dependencies-4.2.0.pom` (см. T-01).
- Сериализация `Instant` → ISO-8601 c `Z` в Jackson 3: проверить на
  smoke-запуске по фактическому телу ответа (контракт §7.1 — ISO-8601 UTC c `Z`).

## Ограничения раунда

- Не писать: `*IT.java`, `src/test/resources/**`, корневой `.gitignore`,
  другие модули, root pom, `01-architecture/**`, `03-testing/**`.
- git-коммиты — менеджер.
- Секретов в коде/конфигурации нет (NFR-04).

## Статус по итогам раунда

| Задача | Статус | Примечание |
|---|---|---|
| T-01 process-model → Boot-приложение | ✅ | `verify` — SUCCESS, boot-jar; flyway: `flyway-database-h2` не существует (Q-DEV-01), добавлен `spring-boot-starter-flyway` (Q-DEV-02), бин `Clock` (ClockConfiguration) |
| T-02 доменная модель + репозитории + миграция | ✅ | `verify` — SUCCESS; `V1__init.sql` дословно §6.1; `package-info.java` удалён |
| T-03 TaskService + DTO + маппер + исключения | ✅ | `verify` — SUCCESS; DTO/маппер созданы на этом этапе (контракт §9), см. changes.md |
| T-04 REST API | ✅ | `verify` — SUCCESS; 5 эндпоинтов, `@RestControllerAdvice`, единый формат ошибок |
| T-05 unit-тесты | ✅ | 19 тестов зелёные (12 сервис + 6 маппер + ModuleInfoTest) |
| T-06 финальная проверка и отчёт | ✅ | корневой `verify` — BUILD SUCCESS; smoke-запуск — все 11 проверок OK (self-check.md §6.2) |
