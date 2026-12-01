# Задачи разработки — TASK-002, round-01

> **Статус (ревизия 2 дизайна, 2026-12-01, основание DEC-014):**
> задачи T-01..T-06 **исполнены** (development round-01). Дизайн
> отредактирован по правкам пользователя (DEC-014) — `design.md`
> ревизия 2. Состав задач **round-02** — `tasks-round-02.md` (T-07..T-12).
> Данный файл сохраняется как запись round-01 и не перезаписывается.

Основа: `design.md` (разделы §3–§14), ADR-001..005, `00-intake/decisions.md`.
Все команды — **из корня проекта** (NFR-05), через `./mvnw`.

## Зона записи разработчика (строго)

- `process-model/src/main/**`
- `process-model/src/test/**` — **кроме `*IT.java`** (IT — зона тестировщика)
- `process-model/pom.xml`
- `artifacts/TASK-002/02-development/**`

Запрещено: `*IT.java`, `src/test/resources/**` (зона тестировщика),
корневой `.gitignore` (до ответа на Q-ARCH-01), другие модули, root pom.
Отклонения от дизайна — только через `questions-to-manager.md` (не
«чинить молча», паттерн TASK-001).

Порядок: T-01 → T-02 → T-03 → T-04 → T-05 → T-06 (последовательный).

## T-01: process-model → Spring Boot-приложение (pom, main class, конфигурация)

- Зависимости: —
- Действия (design.md §3, §10):
  - `process-model/pom.xml`: compile-зависимости по §3.1
    (`spring-boot-starter-webmvc`, `spring-boot-starter-data-jpa`,
    `spring-boot-starter-validation`, `spring-boot-starter-actuator`,
    `com.h2database:h2` runtime, `org.flywaydb:flyway-core`,
    `org.flywaydb:flyway-database-h2` runtime) — версии из BOM, без явного
    `<version>`; `spring-boot-maven-plugin` (без явного execution —
    `repackage` из starter-parent); обновить `<description>` модуля
    (скелет → сервис). Если BOM не даёт `flyway-database-h2` — §3.1/§17.
  - `ModelApplication.java` (`@SpringBootApplication`,
    `@EnableConfigurationProperties(TaskProperties.class)`).
  - `config/TaskProperties.java` (`@ConfigurationProperties("process-model")`,
    `task.initialState` — дефолт `СОЗДАНА`, design.md §10.3).
  - `src/main/resources/application.yml` — **строго** по design.md §10.1
    (порт 8081, URL H2 `jdbc:h2:file:./data/h2/tasks;DB_CLOSE_DELAY=-1`,
    `ddl-auto: validate`, `open-in-view: false`, flyway enabled,
    actuator health/info).
- Критерии готовности:
  - `./mvnw -B -pl process-model verify` → BUILD SUCCESS;
  - в `process-model/target/` исполняемый boot-jar
    (`process-model-0.0.1-SNAPSHOT.jar`, main class — Boot-лаунчер);
  - в `application.yml` нет `@Value`-альтернатив, секретов и in-memory H2.
- Ожидаемые тесты: `ModuleInfoTest` остаётся зелёным (unit, surefire).
- AC: NFR-02, FR-04 (часть), FR-05 (часть).

## T-02: Доменная модель + репозитории + миграция Flyway

- Зависимости: T-01
- Действия (design.md §5, §6.1):
  - `domain/Task.java` (§5.1: UUID app-generated в конструкторе,
    `createdAt = Instant.now()`, `@Enumerated(STRING)`),
    `domain/TaskStateHistory.java` (§5.2), `domain/Urgency.java` (LOW/
    MEDIUM/HIGH/CRITICAL);
  - `repository/TaskRepository.java`,
    `repository/TaskStateHistoryRepository.java` (запросы §5.4);
  - `src/main/resources/db/migration/V1__init.sql` — **строго** по §6.1;
  - удалить `domain/package-info.java` (пакет наполнен; design.md §3.2).
- Критерии готовности:
  - `./mvnw -B -pl process-model verify` → BUILD SUCCESS;
  - схема в `V1__init.sql` совпадает с §6.1 (колонки, индексы, FK, CASCADE).
- Ожидаемые тесты: unit-тестов на persistence нет (покрытие — IT
  тестировщика, design.md §14.2).
- AC: FR-01, FR-02 (схема); AC-02 (частично).

## T-03: TaskService + исключения

- Зависимости: T-02
- Действия (design.md §9, §6.3):
  - `service/TaskService.java` — 5 публичных методов по контракту §9;
    DI через конструктор (репозитории, `TaskProperties`, `Clock`);
    `@Transactional` / `@Transactional(readOnly = true)` по §6.3;
  - `exception/TaskNotFoundException.java` (id задачи в конструкторе/
    сообщении).
- Критерии готовности:
  - `./mvnw -B -pl process-model verify` → BUILD SUCCESS;
  - инвариант: `createTask` сохраняет задачу и первую запись «СОЗДАНА»
    (state из `TaskProperties.task.initialState`) одной транзакцией.
- Ожидаемые тесты: покрываются в T-05.
- AC: AC-01..AC-04 (логика).

## T-04: REST API — DTO, маппер, контроллер, обработчик ошибок

- Зависимости: T-03
- Действия (design.md §7, §8):
  - `dto/`: `TaskCreateRequest` (валидация §7.2), `TaskResponse`,
    `TaskStateChangeRequest` (`@NotBlank @Size(max = 100)`),
    `TaskStateResponse`, `TaskStateEntryResponse`, `TaskHistoryResponse`,
    `ApiError`;
  - `mapper/TaskMapper.java` — явные статические методы маппинга, без рефлексии;
  - `controller/TaskController.java` — 5 эндпоинтов по §7.1
    (путь `/api/v1/tasks`, `@Valid` на телах, 201 + `Location` при создании);
  - `exception/GlobalExceptionHandler.java` — `@RestControllerAdvice`,
    покрытие исключений по ADR-004 (400: `MethodArgumentNotValidException`,
    `HttpMessageNotReadableException`, `MethodArgumentTypeMismatchException`;
    404: `TaskNotFoundException`; 500: generic, стектрейс наружу не отдавать).
- Критерии готовности:
  - `./mvnw -B -pl process-model verify` → BUILD SUCCESS;
  - DI только через конструктор; в контроллере нет бизнес-логики;
  - нет `System.out.println`, нет закомментированного кода.
- Ожидаемые тесты: покрываются в T-05 (маппер) — остальное — IT.
- AC: AC-01..AC-04 (контракт), NFR-05.

## T-05: Unit-тесты (без Spring-контекста)

- Зависимости: T-04
- Действия (design.md §14.1):
  - `service/TaskServiceTest` (JUnit 5 + Mockito + AssertJ, фиксированный
    `Clock`) — сценарии §14.1: createTask (createdAt/«СОЗДАНА»), getTask
    (found/404), getHistory (порядок, 404), getCurrentState (последняя
    запись, 404, пустая история → `IllegalStateException`), changeState
    (404, добавление записи, повтор состояния — без дедупликации);
  - `mapper/TaskMapperTest` — построчный маппинг, включая `assignee = null`.
- Критерии готовности:
  - `./mvnw -B -pl process-model test` → BUILD SUCCESS, все unit-тесты
    зелёные;
  - все публичные методы `TaskService` покрыты (правило стека);
  - unit-тесты не поднимают Spring-контекст, не создают `./data/h2`,
    не зависят от сети.
- Ожидаемые тесты: сами тесты — `TaskServiceTest`, `TaskMapperTest`;
  `ModuleInfoTest` не трогать.
- AC: AC-01..AC-04 (unit-уровень).

## T-06: Финальная проверка и отчёт

- Зависимости: T-05
- Действия:
  - `./mvnw -B verify` из корня → BUILD SUCCESS (4 модуля; surefire unit,
    failsafe без `*IT` — завершается успешно);
  - (опционально, результат — в `self-check.md`) smoke-запуск приложения
    `./mvnw -B -pl process-model spring-boot:run` из `process-model/` +
    запросы к 5 эндпоинтам (design.md §7.1) + остановка; сгенерированный
    `data/` **не коммитится** (Q-ARCH-01);
  - заполнить `02-development/round-01/changes.md`
    (файл → изменение → причина → задача T-NN) и `self-check.md`
    (команды + результаты, включая версии/расхождения, если находились).
- Критерии готовности:
  - корневой `./mvnw -B verify` → BUILD SUCCESS;
  - `changes.md` и `self-check.md` заполнены по шаблонам;
  - в git не попали файлы `data/**` и `target/**`.
- Ожидаемые тесты: — (сборочная проверка; IT будут в шаге TESTING).
- AC: AC-06 (частично — финальное подтверждение — тестировщик).

## Соответствие задач критериям приёмки (IT — зона тестировщика)

| AC | Дизайн | Unit (T-05) | IT (тестировщик) |
|---|---|---|---|
| AC-01 | §7.1-1, §9 | createTask: createdAt | POST → 201, createdAt ≈ now, 400-кейсы |
| AC-02 | §5.2, §6.3 | createTask: первая запись | history = [«СОЗДАНА»] |
| AC-03 | §5.3, §7.1-5 | changeState + порядок | PUT → 200, history растёт, порядок |
| AC-04 | §5.3, §7.1-4 | getCurrentState | GET /state = последняя запись |
| AC-05 | §6.2, §14.2 | — | два запуска на одном файловом H2 (@TempDir) |
| AC-06 | §13 | — | `./mvnw -B verify` → BUILD SUCCESS |
