# Changes: TASK-002, 02-development, round-01

- Роль: developer
- Дата: 2026-12-01
- Охват: T-01..T-06 (раунд завершён).
- Зона: `process-model/**`, `artifacts/TASK-002/02-development/round-01/**`.

## Примечание по порядку T-03/T-04

Контракт сервиса (design.md §9) использует DTO и `TaskMapper`, поэтому
`dto/*` (6 классов, без `ApiError`) и `mapper/TaskMapper.java` созданы
**на этапе T-03** (иначе T-03 не компилируется и его критерий «verify →
BUILD SUCCESS» невыполним). T-04 — API-поверхность: `ApiError`,
`TaskController`, `GlobalExceptionHandler`. В tasks.md DTO отнесены к T-04 —
фактически расстановка этапов, дизайн и содержимое не изменены.

## T-01: process-model → Spring Boot-приложение

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `process-model/pom.xml` | изменён: compile-зависимости `spring-boot-starter-webmvc`, `spring-boot-starter-data-jpa`, `spring-boot-starter-validation`, `spring-boot-starter-actuator`; `com.h2database:h2` (runtime); `org.flywaydb:flyway-core`; `spring-boot-maven-plugin` (без явного execution — repackage из starter-parent, как в process-gateway); `<description>` — «скелет» → «сервис» | design.md §3, §3.1, ADR-005 | T-01 |
| `process-model/pom.xml` | **расхождение**: зависимость `org.flywaydb:flyway-database-h2` из design.md §3.1 **не добавлена** — артефакта нет в Maven Central (maven-metadata.xml → 404; в каталоге `org/flywaydb/` нет `flyway-database-h2` для ни одной версии). В Flyway 12.11.0 (версия `flyway-core` из BOM Boot 4.2.0) поддержка H2 **входит в `flyway-core`** (проверено: классы `org.flywaydb.core.internal.database.h2.*` внутри `flyway-core-12.11.0.jar`). См. Q-DEV-01 | Flyway 12.11.0: H2 — в core | T-01 |
| `process-model/pom.xml` | **расхождение**: добавлен `org.springframework.boot:spring-boot-starter-flyway` (версия из BOM) — в Boot 4.x автоконфигурация Flyway вынесена в модуль `spring-boot-flyway`; `flyway-core` в classpath её не активирует (предположение design.md §6.1 «по умолчанию при наличии flyway-core» — поведение Boot 3.x). Без стартера приложение не стартует: `SchemaManagementException: Schema validation: missing table [task]` (Q-DEV-02, self-check.md §6.1) | Boot 4.x: Flyway-автоконфигурация в отдельном модуле | T-01 |
| `process-model/src/main/java/net/tyt/process/model/ModelApplication.java` | создан: `@SpringBootApplication` + `@EnableConfigurationProperties(TaskProperties.class)` | design.md §3, §8, §10.3 | T-01 |
| `process-model/src/main/java/net/tyt/process/model/config/TaskProperties.java` | создан: `@ConfigurationProperties("process-model")`, `task.initialState`, дефолт в коде «СОЗДАНА» (DEC-005) | design.md §10.3 | T-01 |
| `process-model/src/main/java/net/tyt/process/model/config/ClockConfiguration.java` | создан: `@Configuration`, `@Bean Clock` — `Clock.systemUTC()` (ADR-003): сервис принимает `Clock` конструктором (design.md §9), в контексте бин должен быть определён; обнаружено на smoke-запуске (self-check.md §6.1) | design.md §9, ADR-003 | T-01 |
| `process-model/src/main/resources/application.yml` | создан: строго по design.md §10.1 — порт 8081 (DEC-006), `jdbc:h2:file:./data/h2/tasks;DB_CLOSE_DELAY=-1` (DEC-002/DEC-007, in-memory отсутствует), `ddl-auto: validate` (ADR-001), `open-in-view: false`, flyway enabled, actuator `health,info` (DEC-010) | design.md §10.1 | T-01 |

## T-02: доменная модель + репозитории + миграция

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `.../domain/Urgency.java` | создан: enum `LOW/MEDIUM/HIGH/CRITICAL` | FR-01, DEC-003, design.md §5.1 | T-02 |
| `.../domain/Task.java` | создан: id `UUID` — `UUID.randomUUID()` в конструкторе (ADR-002), `@Enumerated(STRING) urgency`, `assignee` nullable (DEC-009), `createdAt Instant` NOT NULL; конструктор с явным `Instant createdAt` (передаёт сервис из `Clock`, §9) + конструктор по умолчанию `Instant.now()` (§5.1) | design.md §5.1, ADR-002, ADR-003 | T-02 |
| `.../domain/TaskStateHistory.java` | создан: `@GeneratedValue(IDENTITY) Long id`, `taskId UUID`, `state VARCHAR(100)`, `startedAt Instant` | design.md §5.2, ADR-002 | T-02 |
| `.../repository/TaskRepository.java` | создан: `JpaRepository<Task, UUID>` | design.md §5.4 | T-02 |
| `.../repository/TaskStateHistoryRepository.java` | создан: `JpaRepository<TaskStateHistory, Long>` + `findByTaskIdOrderByStartedAtAscIdAsc`, `findFirstByTaskIdOrderByStartedAtDescIdDesc` | design.md §5.4, §5.3 | T-02 |
| `process-model/src/main/resources/db/migration/V1__init.sql` | создан: строго по design.md §6.1 (таблицы `task`, `task_state_history`, FK `ON DELETE CASCADE`, индекс `(task_id, id)`) | ADR-001, design.md §6.1 | T-02 |
| `.../domain/package-info.java` | **удалён**: пакет `domain/` наполнен реальными классами | design.md §3.2 | T-02 |

## T-03: TaskService + DTO + маппер + исключения

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `.../service/TaskService.java` | создан: 5 публичных методов по контракту §9; DI через конструктор (репозитории, `TaskProperties`, `Clock`); `@Transactional` (write: `createTask`, `changeState`) / `@Transactional(readOnly = true)` (остальные) по §6.3; `createTask` — задача + начальная запись `initialState` одной транзакцией (AC-02) | design.md §9, §6.3 | T-03 |
| `.../exception/TaskNotFoundException.java` | создан: `RuntimeException`, id задачи в поле и сообщении («Задача не найдена: {id}») | design.md §7.3, ADR-004 | T-03 |
| `.../dto/TaskCreateRequest.java` | создан: record; `@NotBlank @Size(max=255) name`, `@NotNull urgency` (enum, невалидное значение → 400 через `HttpMessageNotReadableException`), `@Size(max=255) assignee` (null допустим, DEC-009) | design.md §7.2 | T-03* |
| `.../dto/TaskResponse.java` | создан: record `{id, name, urgency, assignee, createdAt}` | design.md §7.2 | T-03* |
| `.../dto/TaskStateChangeRequest.java` | создан: record; `@NotBlank @Size(max=100) state` | design.md §7.2 | T-03* |
| `.../dto/TaskStateResponse.java` | создан: record `{state, startedAt}` | design.md §7.2 | T-03* |
| `.../dto/TaskStateEntryResponse.java` | создан: record `{state, startedAt}` (внутренний id истории наружу не выводится) | design.md §7.2 | T-03* |
| `.../dto/TaskHistoryResponse.java` | создан: record `{taskId, states[]}` (по возрастанию начала) | design.md §7.2 | T-03* |
| `.../mapper/TaskMapper.java` | создан: явные статические методы `toEntity(request, now)`, `toResponse`, `toEntry`, `toState` — без рефлексии (NFR-05) | design.md §8 | T-03* |

\* — см. «Примечание по порядку T-03/T-04» выше.

## T-04: REST API (контроллер, обработчик ошибок, ApiError)

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `.../dto/ApiError.java` | создан: record `{timestamp, status, error, message, fields[]}`; `fields` — `@JsonInclude(NON_NULL)` (только для 400, ADR-004). **Зафиксированный факт стека**: в Boot 4.2.0 (Jackson 3.1.8 из BOM) core-аннотации Jackson поставляются артефактом `com.fasterxml.jackson.core:jackson-annotations:2.21`, пакет — `com.fasterxml.jackson.annotation` (проверено `dependency:list` + содержимым jar); пакет `tools.jackson.annotation` на classpath отсутствует — использован `com.fasterxml.jackson.annotation.JsonInclude` | design.md §7.3, ADR-004 | T-04 |
| `.../controller/TaskController.java` | создан: 5 эндпоинтов по §7.1 (`/api/v1/tasks`), `@Valid` на телах, `201` + `Location` при создании; DI через конструктор; без бизнес-логики | design.md §7.1, §8 | T-04 |
| `.../exception/GlobalExceptionHandler.java` | создан: `@RestControllerAdvice`; 400 — `MethodArgumentNotValidException` (с `fields`), `HttpMessageNotReadableException` (невалидный JSON/enum), `MethodArgumentTypeMismatchException` (→ «Некорректный идентификатор задачи»); 404 — `TaskNotFoundException`; 500 — generic, фиксированное «Внутренняя ошибка сервера», стектрейс только в лог (WARN/ERROR) | design.md §7.3, ADR-004 | T-04 |

## T-05: unit-тесты

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `src/test/.../service/TaskServiceTest.java` | создан: 12 тестов, JUnit 5 + Mockito + AssertJ, без Spring-контекста, фиксированный `Clock.fixed(2026-12-01T10:00:00Z, UTC)`: createTask (createdAt=now, ровно одна начальная запись `СОЗДАНА`, `initialState` из `TaskProperties`), getTask (found/404), getHistory (порядок, 404), getCurrentState (последняя запись, 404, пустая история → `IllegalStateException`), changeState (404, запись с `startedAt=now`, повтор состояния — без дедупликации) | design.md §14.1 | T-05 |
| `src/test/.../mapper/TaskMapperTest.java` | создан: 6 тестов — построчный маппинг `Task→TaskResponse` (включая `assignee = null`), `DTO→Task` (id/createdAt — система, уникальные id), `TaskStateHistory→TaskStateEntryResponse/TaskStateResponse` | design.md §14.1 | T-05 |
| `src/test/.../ModuleInfoTest.java` | **не изменён** (остался зелёным) | design.md §14.1 | T-05 |

## T-06: финальная проверка

| Действие | Результат | Задача |
|---|---|---|
| `./mvnw -B verify` из корня | BUILD SUCCESS (5 модулей; 24 unit-теста + 2 IT gateway'я — см. self-check.md) | T-06 |
| smoke-запуск `./mvnw -B -pl process-model spring-boot:run` | см. self-check.md (раздел 6) | T-06 |

## Расхождения с дизайном (сводка)

1. **flyway-database-h2** — см. T-01 и Q-DEV-01 (артефакт не существует; H2
   уже в `flyway-core` 12.11.0). Зафиксировано, не блокирует.
2. **Пакет аннотаций Jackson** — `com.fasterxml.jackson.annotation`, а не
   `tools.jackson.annotation` (факт стека Jackson 3.1.8/BOM 4.2.0; семантика
   `@JsonInclude` идентична). Зафиксировано в строке T-04; решения не требует.
3. Исполнение `spring-boot:run` из корня (`./mvnw -B -pl process-model
   spring-boot:run`), а не из каталога `process-model/` (там нет `./mvnw`);
   working directory приложения — basedir модуля (по умолчанию у
   spring-boot:run), поэтому `./data/h2` создаётся в `process-model/` —
   поведение равно «запуску из process-model/» (design.md §3).
