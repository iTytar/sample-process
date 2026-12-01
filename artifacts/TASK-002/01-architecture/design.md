# Design: TASK-002 — сервис process-model: Task с историей состояний, файловый H2

- Роль: architect
- Раунд: 01
- Ревизия: 1 (2026-12-01)
- Входы: `00-intake/requirements.md`, `00-intake/decisions.md` (DEC-001..DEC-007),
  `artifacts/TASK-001/01-architecture/design.md` (конвенции проекта, ADR-003/006
  про Boot 4.x), корневой `pom.xml`, `process-model/pom.xml`, `AGENTS.md`,
  `references/stacks/java-spring.md`
- Статус: READY_FOR_DEVELOPMENT (см. `step.json`)

## 1. Контекст и цели

Превратить модуль `process-model` из jar-скелета (TASK-001: `ModuleInfo`,
`ModuleInfoTest`, `spring-boot-starter-test`) в **самостоятельное
Spring Boot-приложение с REST API** (DEC-006, порт 8081), реализующее
сущность **Task** с историей состояний и персистентность в **файловом H2**
`jdbc:h2:file:./data/h2/tasks` (DEC-002, DEC-007).

Стек (наследуется от TASK-001, DEC-001): Java 21, Spring Boot 4.2.0
(`spring-boot-starter-parent` в корневом pom), Maven wrapper 3.9.16,
groupId `net.tyt.process`, пакетная база `net.tyt.process.model`.

Специфика Boot 4.x (ADR-003 TASK-001): используется
`spring-boot-starter-webmvc` (не deprecated `starter-web`), Spring
Framework 7, JSON-стек — Jackson 3 (`tools.jackson`).

## 2. Границы решения и что вне scope

Входит:

- `process-model` как Spring Boot-приложение (pom, main class,
  `application.yml`, `spring-boot-maven-plugin` + `repackage`);
- доменная модель `Task` + `TaskStateHistory`, enum `Urgency`;
- схема БД + миграция Flyway;
- REST API: создание задачи, получение задачи, история, текущее состояние,
  изменение состояния (§7);
- unit-тесты сервиса и маппера (зона разработчика);
- контракт для IT-тестов (зона тестировщика, §14.2).

Вне scope (requirements.md + решения TASK-001):

- process-engine, UI, аутентификация/авторизация;
- маршрутизация запросов через `process-gateway` — **не создаётся** никакой
  межмодульной зависимости (DEC-005 TASK-001: модули независимы);
  `process-model` остаётся независимым модулем со своим REST API;
- пагинация/поиск по списку задач, редактирование/удаление задач;
- Docker/CI-инфраструктура.

## 3. Превращение jar-скелета в Spring Boot-приложение

Механизм (packaging остаётся `jar`):

1. `process-model/pom.xml` — добавляются compile-зависимости (§3.1) и
   `spring-boot-maven-plugin` (execution `repackage` уже определён в
   pluginManagement starter-parent — явное execution не дублируется, как в
   TASK-001 §8). На выходе — исполняемый fat-jar
   `process-model-0.0.1-SNAPSHOT.jar` (оригинал сохраняется как
   `*.jar.original`).
2. Main class `net.tyt.process.model.ModelApplication`
   (`@SpringBootApplication`) в корне пакета модуля.
3. `src/main/resources/application.yml` (§10) и
   `src/main/resources/db/migration/V1__init.sql` (§6.2).
4. Запуск: `java -jar process-model/target/process-model-0.0.1-SNAPSHOT.jar`
   или `./mvnw -B -pl process-model spring-boot:run`. Каталог, откуда
   запущено приложение, определяет место `./data/h2` (DEC-002: «относительно
   каталога запуска приложения»); рекомендуется запуск из `process-model/`.

### 3.1 Зависимости модуля (все версии — из BOM, без явного `<version>`)

| Зависимость | scope | Назначение |
|---|---|---|
| `org.springframework.boot:spring-boot-starter-webmvc` | compile | REST API (MVC, Tomcat; Boot 4 — см. ADR-005) |
| `org.springframework.boot:spring-boot-starter-data-jpa` | compile | JPA/Hibernate 7, `JpaRepository` |
| `org.springframework.boot:spring-boot-starter-validation` | compile | Bean Validation (`@Valid` и аннотации) |
| `org.springframework.boot:spring-boot-starter-actuator` | compile | health/info (наблюдаемость, §12) |
| `com.h2database:h2` | runtime | файловая БД (DEC-002) |
| `org.flywaydb:flyway-core` | compile | миграции (ADR-001) |
| `org.flywaydb:flyway-database-h2` | runtime | поддержка H2 в Flyway 10+ (обязательна) |
| `org.springframework.boot:spring-boot-starter-test` | test | уже есть; JUnit 5 + AssertJ + Mockito |

Примечание для разработчика: версии Flyway-модулей управляет BOM Boot 4.2.0;
если `flyway-database-h2` не найден в BOM — зафиксировать версию, равную
версии `flyway-core` из BOM, и записать в `changes.md` (аналогично рискам
TASK-001 для Boot 4.x).

### 3.2 Что делать со скелетом

- `ModuleInfo.java` — **сохраняется без изменений** (класс-идентификатор
  модуля; в логику сервиса не включается).
- `ModuleInfoTest.java` — сохраняется, остаётся зелёным.
- `domain/package-info.java` (плейсхолдер TASK-001) — удаляется при
  наполнении пакета `domain/` реальными классами (T-02).

## 4. Веб-стек: Spring MVC (ADR-005)

`process-model` — синхронный сервис (JPA + блокирующий H2). Выбор —
**Spring MVC** (`spring-boot-starter-webmvc`, встроенный Tomcat, servlet):
WebFlux с блокирующей БД — антипаттерн; независимость модулей (DEC-005)
позволяет не наследовать реактивный стек gateway'я (ADR-006 TASK-001).

## 5. Доменная модель

```text
Task 1 ──── N TaskStateHistory
```

(связь — отдельная таблица, ADR-002; на сущности `Task` коллекция history
не отображается — чтение истории идёт через репозиторий истории.)

### 5.1 `domain/Task.java`

| Поле | Тип | Ограничения | Колонка |
|---|---|---|---|
| `id` | `UUID` | PK; **генерируется приложением** (`UUID.randomUUID()` в конструкторе) | `id UUID` |
| `name` | `String` | обяз., 1..255 (FR-01) | `name VARCHAR(255) NOT NULL` |
| `urgency` | `Urgency` (enum) | обяз. (FR-01, DEC-003) | `urgency VARCHAR(16) NOT NULL`, `@Enumerated(STRING)` |
| `assignee` | `String` | необяз., 0..255 (DEC-004; см. Q-ARCH-02) | `assignee VARCHAR(255)` |
| `createdAt` | `Instant` | присваивается системой (FR-01) | `created_at TIMESTAMP(6) NOT NULL` |

`Urgency` — `enum { LOW, MEDIUM, HIGH, CRITICAL }` (DEC-003), в `domain/`.

`createdAt` задаётся в конструкторе `Task` (`Instant.now()`), сервисы не
принимают его от клиента.

### 5.2 `domain/TaskStateHistory.java`

| Поле | Тип | Ограничения | Колонка |
|---|---|---|---|
| `id` | `long` | PK, `@GeneratedValue(IDENTITY)` — **порядок вставки = порядок id** | `id BIGINT GENERATED BY DEFAULT AS IDENTITY` |
| `taskId` | `UUID` | FK → `task.id`, `ON DELETE CASCADE` | `task_id UUID NOT NULL` |
| `state` | `String` | обяз., 1..100, открытое множество (FR-02, DEC-005) | `state VARCHAR(100) NOT NULL` |
| `startedAt` | `Instant` | присваивается системой (FR-02) | `started_at TIMESTAMP(6) NOT NULL` |

Инварианты:

- у каждой задачи есть ровно одна **начальная** запись состояния
  «СОЗДАНА» (DEC-005; значение — `process-model.task.initial-state`, §10.3),
  создаваемая транзакционно вместе с задачей;
- история append-only: изменение состояния только добавляет запись,
  существующие не меняются и не удаляются.

### 5.3 Порядок «текущее состояние»

Текущее состояние задачи = запись с максимальным `started_at`; при равенстве
дат — максимальный `id` (id — identity, отражает порядок вставки).
Повторное чтение истории — по возрастанию `(started_at, id)` (AC-03).

### 5.4 Репозитории (`repository/`, Spring Data JPA)

- `TaskRepository extends JpaRepository<Task, UUID>` — стандартных методов
  достаточно.
- `TaskStateHistoryRepository extends JpaRepository<TaskStateHistory, Long>`:

```java
List<TaskStateHistory> findByTaskIdOrderByStartedAtAscIdAsc(UUID taskId);
Optional<TaskStateHistory> findFirstByTaskIdOrderByStartedAtDescIdDesc(UUID taskId);
```

## 6. Модель данных, миграции, транзакционные границы

### 6.1 Миграции: Flyway (ADR-001)

Flyway, каталог `process-model/src/main/resources/db/migration/`.
`spring.flyway.enabled=true` (по умолчанию при наличии flyway-core).
Схема управляется **только** миграциями: `spring.jpa.hibernate.ddl-auto=validate`.

- `V1__init.sql` — единственная миграция этого раунда:

```sql
CREATE TABLE task (
    id         UUID         PRIMARY KEY,
    name       VARCHAR(255) NOT NULL,
    urgency    VARCHAR(16)  NOT NULL,
    assignee   VARCHAR(255),
    created_at TIMESTAMP(6) NOT NULL
);

CREATE TABLE task_state_history (
    id         BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    task_id    UUID         NOT NULL,
    state      VARCHAR(100) NOT NULL,
    started_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT fk_task_state_history_task
        FOREIGN KEY (task_id) REFERENCES task (id) ON DELETE CASCADE
);

CREATE INDEX idx_task_state_history_task
    ON task_state_history (task_id, id);
```

Идемпотентность: Flyway контролирует применённые версии таблицей
`flyway_schema_history` — повторный запуск не повторяет миграции
(NFR-05). `schema.sql` не используется (ADR-001).

### 6.2 Файловый H2 (DEC-002, DEC-007)

- URL приложения: `jdbc:h2:file:./data/h2/tasks;DB_CLOSE_DELAY=-1`
  (относительно каталога запуска; `DB_CLOSE_DELAY=-1` держит БД открытой
  на все соединения пула в пределах JVM; при завершении JVM H2
  закрывает и выгружает файл).
- Каталог `./data/h2` **создаётся автоматически**: H2 2.x создаёт родительские
  каталоги при создании файла БД. Если в рантайме это не подтвердится —
  разработчик добавляет явное создание каталога в `@Configuration`-бине
  (записать в `changes.md`).
- Файлы БД **не коммитятся** — см. Q-ARCH-01 (`.gitignore`).
- IT-тесты: отдельный файловый H2 во временном каталоге (`@TempDir`),
  in-memory запрещён (DEC-007, §14.2).
- Консоль H2 (`spring.h2.console`) **не включается** (§11).

### 6.3 Транзакционные границы (правило стека: транзакции на сервисе)

| Метод сервиса | Тип транзакции | Содержимое |
|---|---|---|
| `createTask` | `@Transactional` (write) | вставка `Task` + первой записи `TaskStateHistory` («СОЗДАНА») — атомарно (AC-02) |
| `changeState` | `@Transactional` (write) | проверка существования задачи (404 при отсутствии) + вставка записи истории — атомарно |
| `getTask`, `getHistory`, `getCurrentState` | `@Transactional(readOnly = true)` | только чтение |

Конкурентные `changeState` по одной задаче: обе записи добавляются
(append-only), «текущее» определяется по (§5.3); блокировок/оптимистичных
версий в scope нет (риски, §17).

## 7. REST-контракт (порт 8081, DEC-006)

Базовый путь: `/api/v1/tasks`. Сервер: Tomcat (MVC). Формат — JSON (UTF-8).
Все даты в ответах — ISO-8601 UTC с `Z` (например,
`2026-12-01T10:00:00.123Z`; ADR-003). IT проверяет даты парсингом в
`Instant`, а не точной строкой (ADR-003).

### 7.1 Эндпоинты

| # | Метод | Путь | Описание | Успех | Ошибки |
|---|---|---|---|---|---|
| 1 | POST | `/api/v1/tasks` | Создать задачу | `201`, `Location: /api/v1/tasks/{id}`, тело — `TaskResponse` | 400, 500 |
| 2 | GET | `/api/v1/tasks/{id}` | Получить задачу | `200`, `TaskResponse` | 400 (некорректный UUID), 404 |
| 3 | GET | `/api/v1/tasks/{id}/history` | История состояний (хронологическая, первая запись первой) | `200`, `TaskHistoryResponse` | 400, 404 |
| 4 | GET | `/api/v1/tasks/{id}/state` | Текущее состояние (последняя запись истории, FR-03) | `200`, `TaskStateResponse` | 400, 404 |
| 5 | PUT | `/api/v1/tasks/{id}/state` | Изменить состояние: добавить запись в историю (DEC-005) | `200`, `TaskStateResponse` — новое текущее состояние | 400, 404, 500 |

Семантика `PUT .../state`: каждый вызов добавляет новую запись истории
(append-only, без дедупликации — повтор того же состояния создаёт ещё одну
запись), в ответ возвращается новое текущее состояние.

Не предусмотрен список задач (`GET /api/v1/tasks`) — не требуется FR.

### 7.2 DTO (`dto/`)

`TaskCreateRequest` (тело эндпоинта 1, §7.1):

```json
{ "name": "Мигрировать сервис", "urgency": "HIGH", "assignee": "ivan.petrov" }
```

| Поле | Валидация (Bean Validation) |
|---|---|
| `name` | `@NotBlank @Size(max = 255)` |
| `urgency` | `@NotNull`, значение enum `LOW`/`MEDIUM`/`HIGH`/`CRITICAL`; невалидное значение в JSON → 400 (ошибка десериализации, §7.3) |
| `assignee` | опционально; `@Size(max = 255)` (`null` допустим; Q-ARCH-02) |

`TaskResponse` (тело эндпоинтов 1, 2, §7.1):

```json
{
  "id": "0f8fad5b-d9cb-469f-a165-70867728950e",
  "name": "Мигрировать сервис",
  "urgency": "HIGH",
  "assignee": "ivan.petrov",
  "createdAt": "2026-12-01T10:00:00.123Z"
}
```

`TaskStateChangeRequest` (тело эндпоинта 5, §7.1):

```json
{ "state": "В РАБОТЕ" }
```

| Поле | Валидация |
|---|---|
| `state` | `@NotBlank @Size(max = 100)` (FR-02, DEC-005) |

`TaskStateResponse` (тело эндпоинтов 4, 5, §7.1):

```json
{ "state": "В РАБОТЕ", "startedAt": "2026-12-01T11:30:00.456Z" }
```

`TaskHistoryResponse` (тело эндпоинта 3, §7.1), `states` — по возрастанию
времени начала
(первая/начальная запись первой):

```json
{
  "taskId": "0f8fad5b-d9cb-469f-a165-70867728950e",
  "states": [
    { "state": "СОЗДАНА",  "startedAt": "2026-12-01T10:00:00.123Z" },
    { "state": "В РАБОТЕ", "startedAt": "2026-12-01T11:30:00.456Z" }
  ]
}
```

Экземпляр записи истории в `states` — `TaskStateEntryResponse { state,
startedAt }` (внутренний id записи истории наружу не выводится).

### 7.3 Ошибки (ADR-004)

Единый формат `ApiError` (`dto/ApiError.java`), все ошибки — через
`GlobalExceptionHandler` (`@RestControllerAdvice`, `exception/`):

```json
{
  "timestamp": "2026-12-01T12:00:00.000Z",
  "status": 404,
  "error": "Not Found",
  "message": "Задача не найдена: 0f8fad5b-d9cb-469f-a165-70867728950e",
  "fields": [ { "field": "name", "message": "не может быть пустым" } ]
}
```

- `fields` присутствует только для 400 (ошибки Bean Validation);
  остальные поля — всегда. Стек-трейсы наружу не отдаются.
- Коды: `400` — валидация тела (`MethodArgumentNotValidException`),
  невалидный JSON/enum, некорректный UUID в пути
  (`MethodArgumentTypeMismatchException` → «Некорректный идентификатор
  задачи»); `404` — задача не найдена (`TaskNotFoundException`);
  `500` — остальное, `message` — фиксированный «Внутренняя ошибка сервера»,
  детали — только в лог (WARN/ERROR).

## 8. Слои и структура пакетов

```text
process-model/src/main/java/net/tyt/process/model
├── ModelApplication.java        # @SpringBootApplication,
│                                # @EnableConfigurationProperties(TaskProperties.class)
├── ModuleInfo.java              # скелет TASK-001, сохраняется (§3.2)
├── config/
│   └── TaskProperties.java      # @ConfigurationProperties("process-model")
├── controller/
│   └── TaskController.java      # REST (§7), без бизнес-логики
├── domain/
│   ├── Task.java
│   ├── TaskStateHistory.java
│   └── Urgency.java
├── dto/
│   ├── TaskCreateRequest.java
│   ├── TaskResponse.java
│   ├── TaskStateChangeRequest.java
│   ├── TaskStateResponse.java
│   ├── TaskStateEntryResponse.java
│   ├── TaskHistoryResponse.java
│   └── ApiError.java
├── exception/
│   ├── TaskNotFoundException.java   # extends RuntimeException, id в поле/сообщении
│   └── GlobalExceptionHandler.java  # @RestControllerAdvice (§7.3)
├── mapper/
│   └── TaskMapper.java            # явные статические методы: сущность↔DTO
├── repository/
│   ├── TaskRepository.java
│   └── TaskStateHistoryRepository.java
└── service/
    └── TaskService.java           # @Service, @Transactional (§6.3)
```

Правила (NFR-05, стек): DI только через конструктор; DTO не смешиваются с
сущностями, маппинг явный (`TaskMapper`, без рефлексии); контроллер тонкий;
`spring.jpa.open-in-view=false`.

## 9. Публичный интерфейс сервиса (контракт для unit-тестов)

```java
@Service
public class TaskService {
    TaskResponse         createTask(TaskCreateRequest request);                 // write
    TaskResponse         getTask(UUID id);                                       // readOnly
    TaskHistoryResponse  getHistory(UUID id);                                    // readOnly
    TaskStateResponse    getCurrentState(UUID id);                               // readOnly
    TaskStateResponse    changeState(UUID id, TaskStateChangeRequest request);   // write
}
```

Поведение: `createTask` — новый `Task` (id/createdAt — система) + начальная
запись истории (`initialState` из `TaskProperties`, §10.3) в одной
транзакции. `changeState`/`getCurrentState`/`getHistory`/`getTask` при
отсутствии задачи — `TaskNotFoundException` (→ 404). `getCurrentState` при
пустой истории (нарушение инварианта) — `IllegalStateException` (→ 500).
Системные времена — через инжектируемый `Clock` (конструктор), чтобы
unit-тесты могли фиксировать «now» (Mockito).

## 10. Конфигурация

### 10.1 `src/main/resources/application.yml`

```yaml
spring:
  application:
    name: process-model
  datasource:
    url: jdbc:h2:file:./data/h2/tasks;DB_CLOSE_DELAY=-1
    driver-class-name: org.h2.Driver
    username: sa
    password: ""            # локальная файловая БД без сети, секретов нет (NFR-04)
  jpa:
    hibernate:
      ddl-auto: validate
    open-in-view: false
  flyway:
    enabled: true

server:
  port: 8081                # DEC-006

process-model:
  task:
    initial-state: СОЗДАНА  # DEC-005 (переопределяется окружением, см. §10.3)

management:
  endpoints:
    web:
      exposure:
        include: health,info   # §12, как в process-gateway (TASK-001)
```

Переопределение при запуске — стандартными переменными окружения Boot
(`SERVER_PORT`, `SPRING_DATASOURCE_URL`, `PROCESS_MODEL_TASK_INITIAL_STATE`).

### 10.2 Секреты

Секретов нет (NFR-04): пустой пароль локального H2 — не секрет
(файловая БД, нет сети). Внешних секретов/ключей у сервиса нет;
`application-local.yml` не создаётся.

### 10.3 `config/TaskProperties.java`

`@ConfigurationProperties(prefix = "process-model")`: одно свойство
`task.initialState` (String, значение по умолчанию в коде — `СОЗДАНА`,
DEC-005; в yml задано явно). Активируется
`@EnableConfigurationProperties(TaskProperties.class)` на
`ModelApplication`. Россыпи `@Value` не используются (NFR-05).

## 11. Безопасность и разграничение доступа

- Аутентификация/авторизация — вне scope (requirements.md).
- Консоль H2 не включается; наружу — только REST API на 8081 и
  actuator `health`,`info` (сensitive-эндпоинты не экспонируются).
- Путь БД `./data/h2/tasks` — локальный файл; при публикации наружу
  (Docker/деплой) доступ к файлу контролируется инфраструктурой
  (отдельная задача, DEV_OPS).
- В логах — только id, состояние, коды; `name`/`assignee` в логи не
  пишутся (assignee — потенциальные персональные данные, NFR/стек:
  логи без PII).

## 12. Наблюдаемость

- Health: `GET /actuator/health` (включая check БД), `GET /actuator/info` —
  экспонируются на основном порту (Q-ARCH-03).
- Логи: Logback (default Boot), уровень INFO; структурированные (JSON) логи
  — вне scope, как в TASK-001.
- Метрики: собираются через actuator (jvm, http), наружу не экспонируются.

## 13. Нефункциональные требования — как достигаются

| NFR | Механизм |
|---|---|
| NFR-01 (`mvn -B verify` — BUILD SUCCESS) | T-06 (корневой verify), гейт Development; IT — failsafe (настроен в TASK-001) |
| NFR-02 (Java 21, Boot 4.2.0) | наследуется от `process-parent` (TASK-001 §7), в модуле версий не указывается |
| NFR-03 (только файловый H2; IT — отдельный файл во временном каталоге) | §6.2 (URL приложения), §14.2 (URL IT: `@TempDir`, in-memory отсутствует в конфигурациях) |
| NFR-04 (нет секретов/реальных данных) | §10.2; тесты — сгенерированные имена/assignee; `data/` не в git (Q-ARCH-01) |
| NFR-05 (правила стека) | §8 (DI, DTO, маппинг), §7.2 (Bean Validation), §7.3 (@ControllerAdvice), §6.3 (транзакции на сервисе), §6.1 (Flyway — идемпотентные версионированные миграции) |

## 14. Требования к тестам

### 14.1 Unit-тесты (разработчик, surefire, **без Spring-контекста**, без `*IT`)

Контекст Boot не поднимается: unit-тесты не должны создавать `./data/h2`
на машине разработчика (DEC-007) и не должны зависеть от сети.

- `service/TaskServiceTest` (JUnit 5 + Mockito + AssertJ), фиксированный
  `Clock`:
  - `createTask`: сущность сохранена; `createdAt` = «now» (система);
    сохранена **одна** запись истории с `state = initialState` («СОЗДАНА»)
    и `startedAt = now` (AC-01, AC-02);
  - `getTask` — найдена → корректный DTO; не найдена → `TaskNotFoundException`;
  - `getHistory` — возвращает записи в порядке `(startedAt ASC, id ASC)`
    (AC-03); задача не найдена → `TaskNotFoundException`;
  - `getCurrentState` — последняя запись `(startedAt DESC, id DESC)` (AC-04);
    задача не найдена → `TaskNotFoundException`; история пуста →
    `IllegalStateException`;
  - `changeState` — задача не найдена → `TaskNotFoundException`; найдена →
    добавлена запись с переданным `state` и `startedAt = now` (AC-03);
    повтор того же `state` → ещё одна запись (без дедупликации).
- `mapper/TaskMapperTest` — построчный маппинг: `Task`→`TaskResponse`
  (включая `assignee = null`), DTO→`Task` (`id`/`createdAt` — система),
  `TaskStateHistory`→`TaskStateEntryResponse`/`TaskStateResponse`.
- `ModuleInfoTest` — сохраняется без изменений.

### 14.2 Интеграционные тесты (контракт для тестировщика, failsafe, `*IT.java`)

Механизмы (зона тестировщика):

- `@SpringBootTest(webEnvironment = RANDOM_PORT)` + MockMvc/TestRestClient
  (MVC); клиент — на усмотрение тестировщика.
- Файловый H2 в временном каталоге (DEC-007, NFR-03): `@TempDir` +
  `@DynamicPropertySource`:
  `spring.datasource.url = jdbc:h2:file:<tmpdir>/it/tasks;DB_CLOSE_DELAY=-1`.
  Временный каталог — на усмотрение тестировщика (`target/` не использовать:
  `mvn clean` удалит БД во время сборки).
- Конфигурационные файлы IT (если понадобятся) — только
  `src/test/resources/it/`.

Контракты сценариев (пути/коды — §7):

- AC-01: `POST /api/v1/tasks` (name/urgency/assignee) → `201`,
  `Location` содержит id, в теле `createdAt` не null и в пределах допустимого
  отклонения от «now» (например ≤ 10 с); `name` пустое → `400` c `fields`;
  `urgency: "SUPER"` → `400`.
- AC-02: после создания `GET /api/v1/tasks/{id}/history` → ровно 1 запись:
  `state = "СОЗДАНА"`, `startedAt` ≈ «now».
- AC-03: `PUT /api/v1/tasks/{id}/state` (`{"state":"В РАБОТЕ"}`) → `200`;
  повторное `GET .../history` → 2 записи в хронологическом порядке
  (`СОЗДАНА`, `В РАБОТЕ`), `startedAt` не убывает.
- AC-04: `GET /api/v1/tasks/{id}/state` → 200, `state` и `startedAt` равны
  значениям **последней** записи `GET .../history`.
- AC-05: персистентность: в одном запуске (контексте) создать задачу →
  полностью закрыть контекст → запустить второй независимый запуск
  приложения на том же временном файле H2 → задача доступна
  (`GET /api/v1/tasks/{id}` → 200, история сохранена). Механизм
  «двух запусков» (программный `SpringApplication.run` дважды или
  закрытие/повторный подъём контекста) — на усмотрение тестировщика;
  требование — два независимых запуска на одном файловом H2.
- Ошибки: `GET /api/v1/tasks/<несуществующий uuid>` → `404` с единым
  форматом §7.3; `GET /api/v1/tasks/not-a-uuid` → `400`.
- AC-06: `./mvnw -B verify` из корня → `BUILD SUCCESS` (проверка сборки —
  на тестировщика в раунде TESTING).

## 15. Трассировка требований

| Требование | Где в дизайне | Задачи |
|---|---|---|
| FR-01 (сущность Task) | §5.1, §7 | T-02, T-03, T-04 |
| FR-02 (история, начальная «СОЗДАНА», открытые состояния) | §5.2–5.3, §6.1, §9 | T-02, T-03 |
| FR-03 (текущее состояние — отдельный запрос) | §7.1 (эндпоинт 4), §9 | T-03, T-04 |
| FR-04 (файловый H2 `./data/h2/tasks`) | §6.2, §10.1 | T-01 |
| FR-05 (REST API, порт 8081) | §4, §7, §10.1 | T-01, T-04 |
| NFR-01..NFR-05 | §13 | T-01..T-06 |
| AC-01 (создание, createdAt система) | §7.1-1, §9, §14.1–14.2 | T-03, T-04, T-05 (IT — тестировщик) |
| AC-02 (начальная запись истории) | §5.2, §6.3, §14.1–14.2 | T-03, T-05 (IT — тестировщик) |
| AC-03 (изменение состояния + хронология) | §5.3, §7.1-5, §14.1–14.2 | T-03, T-04, T-05 (IT — тестировщик) |
| AC-04 (текущее состояние = последняя запись) | §5.3, §7.1-4, §14.1–14.2 | T-03, T-04, T-05 (IT — тестировщик) |
| AC-05 (персистентность, повторный запуск) | §6.2, §14.2 | IT — тестировщик |
| AC-06 (`mvn -B verify` зелёный) | §13 (NFR-01) | T-06 (финальная проверка — TESTING) |

## 16. ADR

| ADR | Тема |
|---|---|
| ADR-001 | Миграции БД: Flyway (vs `schema.sql`) |
| ADR-002 | История состояний: отдельная таблица 1:N + идентификаторы (UUID task, identity history) |
| ADR-003 | Представление дат: `Instant` (UTC), `TIMESTAMP(6)`, ISO-8601 в JSON |
| ADR-004 | Единый формат ошибок API (`@RestControllerAdvice`) |
| ADR-005 | process-model: библиотека → Spring Boot-приложение; веб-стек — Spring MVC (Boot 4: `starter-webmvc`) |

## 17. Риски и снижение

| Риск | Влияние | Снижение |
|---|---|---|
| Boot 4.2.0 (Framework 7, Jackson 3) — новые API; расхождения с примерами 3.x | Мелкие поломки сборки/сериализации | ADR-003 TASK-001: при расхождении разработчик фиксирует вопрос в `questions-to-manager.md`, не «чинит» молча; контракт дат (§7.1) проверяется парсингом, не строкой |
| `ddl-auto: validate` и маппинг `Instant ↔ TIMESTAMP(6)` в Hibernate 7 | Старт контекста может упасть с `SchemaManagementException` | Fallback зафиксирован: при ошибке именно этой пары — `ddl-auto: none` + запись в `changes.md` (схема полностью управляется Flyway); другое отклонение — вопрос менеджеру |
| BOM Boot 4.2.0 может не управлять `flyway-database-h2` | Сбой сборки | §3.1: зафиксировать версию = версии `flyway-core` из BOM |
| Файлы `./data/h2` случайно попадут в git | Нарушение NFR-04 | Q-ARCH-01 (.gitignore) |
| H2 2.x в конкретной версии BOM не создаёт родительский каталог `./data/h2` | Не стартует приложение при чистом запуске | §6.2: явное создание каталога в `@Configuration`-бине при необходимости |
| Параллельные `changeState` одной задачи | Две записи «одного момента»; текущее — по (§5.3) | Принято как ограничение scope (§6.3); оптимистичные версии — будущая задача |
| Порт 8081 занят при ручном запуске | Не влияет на `mvn verify` | `SERVER_PORT` (§10.1) |
| `./data/h2` зависит от CWD запуска | Две локальные БД при запуске из разных каталогов | Задокументировано (§3): рекомендован запуск из `process-model/`; DEC-002 определяет поведение как «относительно каталога запуска» |
