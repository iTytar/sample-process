# Design: TASK-002 — сервис process-model: Task с историей состояний, файловый H2

- Роль: architect
- Раунд: 01
- Ревизия: 3 (2026-12-01, основание DEC-019 — замечания пользователя к
  DELIVERY round-02, итерация сдачи 1/3)
- Входы: `00-intake/requirements.md`, `00-intake/decisions.md`
  (DEC-001..DEC-014), `artifacts/TASK-001/01-architecture/design.md`
  (конвенции проекта, ADR-003/006 про Boot 4.x), корневой `pom.xml`,
  `process-model/pom.xml`, `AGENTS.md`, `references/stacks/java-spring.md`,
  референс паттерна «сущность ↔ DTO»:
  `activity-analizer/aa-domain/.../domain/jira/entity` + `.../jira/dto`,
  код round-01 (`02-development/round-01/changes.md`, `self-check.md`)
- Статус: READY_FOR_REAPPROVAL (см. `step.json`)

## История ревизий

- **Ревизия 1** (2026-12-01): исходный дизайн, ADR-001..005, задачи
  round-01 (T-01..T-06, `tasks.md`); реализован development round-01.
- **Ревизия 2** (2026-12-01, основание DEC-014 — правки пользователя,
  итерация согласования 1 из 3):
  1. `TaskStateHistory` → **`TaskState`** (сущность, таблица `task_state`,
     репозиторий, все упоминания);
  2. **все id — UUID** (включая PK записей состояний); порядок записей и
     определение «текущего состояния» — служебная последовательность `seq`
     на задачу (ADR-006, часть ADR-002 заменена);
  3. **схема БД — через Hibernate `ddl-auto=update`**; Flyway,
     `V1__init.sql` и flyway-зависимости удалены (ADR-007, ADR-001
     superseded);
  4. **DTO — ровно 2**, по одному на сущность: `Task`, `TaskState`
     (record в `dto/`, поля как у сущности), `toDto()`/`fromDto()` в
     сущностях, `TaskMapper` упразднён (ADR-008).
- Задачи round-02 (реализация ревизии 2 поверх кода round-01):
  `tasks-round-02.md` (T-07..T-12). `tasks.md` — состав round-01,
  сохраняется для истории.
- **Ревизия 3** (2026-12-01, основание DEC-019 — замечания пользователя
  к DELIVERY round-02, итерация сдачи 1/3; реализация — development
  round-03):
  1. пакет **`config/` упразднён**: `TaskProperties` перенесён в корневой
     пакет `net.tyt.process.model` (`@ConfigurationProperties` и поведение
     без изменений); бин `Clock` (`@Bean Clock.systemUTC()`) — в
     `ModelApplication` (см. §8, §10.3);
  2. **`ModuleInfo` (+ `ModuleInfoTest`) удалён** (скелет TASK-001, §3.2);
  3. **аудит исходного кода** (DEC-019.3): удалены неиспользуемый
     публичный 3-аргументный конструктор `Task(String, Urgency, String)`
     (NB-01 ревью round-02) и плейсхолдер `src/main/resources/.gitkeep`;
     остальные классы сохранены — соответствуют дизайну/требованиям
     (полный разбор — `02-development/round-03/changes.md`).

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

Код round-01 существует (реализован по ревизии 1): round-02 — **рефакторинг
под ревизию 2**, а не новая реализация с нуля (состав работ —
`tasks-round-02.md`).

## 2. Границы решения и что вне scope

Входит:

- `process-model` как Spring Boot-приложение (pom, main class,
  `application.yml`, `spring-boot-maven-plugin` + `repackage`);
- доменная модель `Task` + `TaskState`, enum `Urgency`;
- DTO ровно два — `Task`, `TaskState` (+ служебный `ApiError` для
  ошибок, ADR-004/ADR-008);
- схема БД — управление через Hibernate `ddl-auto=update` (ADR-007);
- REST API: создание задачи, получение задачи, история, текущее состояние,
  изменение состояния (§7);
- unit-тесты сервиса и конвертации `toDto()/fromDto()` (зона разработчика);
- контракт для IT-тестов (зона тестировщика, §14.2).

Вне scope (requirements.md + решения TASK-001):

- process-engine, UI, аутентификация/авторизация;
- маршрутизация запросов через `process-gateway` — **не создаётся** никакой
  межмодульной зависимости (DEC-005 TASK-001: модули независимы);
  `process-model` остаётся независимым модулем со своим REST API;
- пагинация/поиск по списку задач, редактирование/удаление задач;
- Docker/CI-инфраструктура;
- версионированные миграции схемы (Flyway и аналоги) — удалены по DEC-014;
  будущее «выращивание» схемы (удаление колонок, смена типов) — отдельное
  решение (ADR-007, последствия);
- retry/оптимистичная блокировка при параллельных `changeState` (ADR-006,
  §17).

## 3. Превращение jar-скелета в Spring Boot-приложение

Механизм (packaging остаётся `jar`):

1. `process-model/pom.xml` — compile-зависимости (§3.1) и
   `spring-boot-maven-plugin` (execution `repackage` уже определён в
   pluginManagement starter-parent — явное execution не дублируется, как в
   TASK-001 §8). На выходе — исполняемый fat-jar
   `process-model-0.0.1-SNAPSHOT.jar` (оригинал сохраняется как
   `*.jar.original`). В round-02 из pom **удаляются** Flyway-модули
   (ADR-007).
2. Main class `net.tyt.process.model.ModelApplication`
   (`@SpringBootApplication`) в корне пакета модуля.
3. `src/main/resources/application.yml` (§10). Схема БД создаётся
   Hibernate'ом при старте из сущностей (`ddl-auto=update`, ADR-007) —
   файлов миграций **нет**, каталог `db/migration/` в round-02 не
   существует (файл round-01 `V1__init.sql` удаляется).
4. Запуск: `java -jar process-model/target/process-model-0.0.1-SNAPSHOT.jar`
   или `./mvnw -B -pl process-model spring-boot:run`. Каталог, откуда
   запущено приложение, определяет место `./data/h2` (DEC-002: «относительно
   каталога запуска приложения»); рекомендуется запуск из `process-model/`.

### 3.1 Зависимости модуля (все версии — из BOM, без явного `<version>`)

| Зависимость | scope | Назначение |
|---|---|---|
| `org.springframework.boot:spring-boot-starter-webmvc` | compile | REST API (MVC, Tomcat; Boot 4 — см. ADR-005) |
| `org.springframework.boot:spring-boot-starter-data-jpa` | compile | JPA/Hibernate 7, `JpaRepository`, `ddl-auto` |
| `org.springframework.boot:spring-boot-starter-validation` | compile | Bean Validation (`@Valid` и аннотации) |
| `org.springframework.boot:spring-boot-starter-actuator` | compile | health/info (наблюдаемость, §12) |
| `com.h2database:h2` | runtime | файловая БД (DEC-002) |
| `org.springframework.boot:spring-boot-starter-test` | test | уже есть; JUnit 5 + AssertJ + Mockito |

Изменения относительно round-01 (DEC-014, ADR-007): **удалены**
`org.springframework.boot:spring-boot-starter-flyway` и
`org.flywaydb:flyway-core` (факты round-01 DEC-011/DEC-012 остаются в
истории, для round-02 неприменимы). Новые зависимости не добавляются.

### 3.2 Что делать со скелетом

Примечание: в ревизии 2 (`ModuleInfo` сохранялся) скелет был оставлен как
плейсхолдер; **по ревизии 3 (DEC-019) скелет удалён** — класс-идентификатор
модуля в логику сервиса не включался и был признан «лишним» по аудиту
(§2 вне scope, `02-development/round-03/changes.md`).

- `ModuleInfo.java` — **удалён** (DEC-019.2; скелет TASK-001, в логике
  сервиса не используется).
- `ModuleInfoTest.java` — **удалён** (вместе с `ModuleInfo`, DEC-019.2).
- `domain/package-info.java` (плейсхолдер TASK-001) — удалён в round-01;
  новых плейсхолдеров не создавать.
- `src/main/resources/.gitkeep` (плейсхолдер TASK-001) — удалён по аудиту
  (DEC-019.3): каталог `resources/` не пуст (в нём `application.yml`).

## 4. Веб-стек: Spring MVC (ADR-005)

`process-model` — синхронный сервис (JPA + блокирующий H2). Выбор —
**Spring MVC** (`spring-boot-starter-webmvc`, встроенный Tomcat, servlet):
WebFlux с блокирующей БД — антипаттерн; независимость модулей (DEC-005)
позволяет не наследовать реактивный стек gateway'я (ADR-006 TASK-001).

## 5. Доменная модель

```text
Task 1 ──── N TaskState
```

(связь — отдельная таблица, ADR-002; на сущности `Task` коллекция history
не отображается — чтение истории идёт через репозиторий `TaskState`.)

### 5.1 `domain/Task.java`

| Поле | Тип | Ограничения | Колонка |
|---|---|---|---|
| `id` | `UUID` | PK; **генерируется приложением** (`UUID.randomUUID()` в конструкторе) | `id UUID` |
| `name` | `String` | обяз., 1..255 (FR-01) | `name VARCHAR(255) NOT NULL` |
| `urgency` | `Urgency` (enum) | обяз. (FR-01, DEC-003) | `urgency VARCHAR(16) NOT NULL`, `@Enumerated(STRING)` |
| `assignee` | `String` | необяз., 0..255 (DEC-004; DEC-009) | `assignee VARCHAR(255)` |
| `createdAt` | `Instant` | присваивается системой (FR-01) | `created_at TIMESTAMP(6) NOT NULL` |

`Urgency` — `enum { LOW, MEDIUM, HIGH, CRITICAL }` (DEC-003), в `domain/`.

`createdAt` задаётся в конструкторе `Task` (сервис передаёт момент из
инжектированного `Clock`), сервисы не принимают его от клиента.

Сущность имеет методы `toDto()` / `static fromDto(dto.Task)` — полный
зеркальный маппинг (ADR-008).

### 5.2 `domain/TaskState.java` (round-01: `TaskStateHistory` — переименована, DEC-014)

| Поле | Тип | Ограничения | Колонка |
|---|---|---|---|
| `id` | `UUID` | PK; **генерируется приложением** (`UUID.randomUUID()` в конструкторе) | `id UUID` |
| `task` | `Task` | `@ManyToOne(fetch = LAZY, optional = false)`, `@JoinColumn(name = "task_id")`, `@OnDelete(OnDeleteAction.CASCADE)` — FK `ON DELETE CASCADE` | `task_id UUID NOT NULL` |
| `state` | `String` | обяз., 1..100, открытое множество (FR-02, DEC-005) | `state VARCHAR(100) NOT NULL` |
| `startedAt` | `Instant` | присваивается системой (FR-02) | `started_at TIMESTAMP(6) NOT NULL` |
| `seq` | `Long` | обяз.; **уникально в пределах задачи**: `UNIQUE (task_id, seq)`; порядок записей (ADR-006) | `seq BIGINT NOT NULL` |

Инварианты:

- у каждой задачи есть ровно одна **начальная** запись состояния
  «СОЗДАНА» (DEC-005; значение — `process-model.task.initial-state`, §10.3)
  с `seq = 1`, создаваемая транзакционно вместе с задачей;
- история append-only: изменение состояния только добавляет запись
  (`seq = max(seq) + 1`), существующие не меняются и не удаляются;
- `seq` уникально в пределах задачи (ограничение `UNIQUE (task_id, seq)`);
  для одной задачи две записи с одним `seq` быть не может.

Сущность имеет методы `toDto()` / `static fromDto(dto.TaskState)` — полный
зеркальный маппинг (ADR-008). `fromDto` строит отсоединённую ссылку
`Task` с заданным только `id`.

### 5.3 Порядок «текущее состояние» (ADR-006)

Порядок записей задаётся **полем `seq`** (служебная последовательность на
задачу, назначается приложением в транзакции записи):

- история задачи — по возрастанию `seq` (AC-03);
- **текущее состояние** = запись с `max(seq)` по задаче (FR-03, AC-04) —
  однозначность гарантирована ограничением `UNIQUE (task_id, seq)`;
- `started_at` — время наступления события, **не** часть порядка: порядок
  не зависит от разрешения/коррекций системных часов (ADR-006, варианты B/C
  отклонены).

Конкурентные `changeState` одной задачи: вторая вставка с тем же `seq`
отклоняется ограничением `UNIQUE` → `500` (ограничение scope, §6.3, §17).

### 5.4 Репозитории (`repository/`, Spring Data JPA)

- `TaskRepository extends JpaRepository<Task, UUID>` — стандартных методов
  достаточно.
- `TaskStateRepository extends JpaRepository<TaskState, UUID>`
  (round-01: `TaskStateHistoryRepository` — переименован):

```java
List<TaskState> findByTaskIdOrderBySeqAsc(UUID taskId);
Optional<TaskState> findFirstByTaskIdOrderBySeqDesc(UUID taskId);
```

(derived-query по `task.id`; параметр — UUID задачи.)

## 6. Модель данных, схема, транзакционные границы

### 6.1 Схема БД: Hibernate `ddl-auto=update` (ADR-007)

Управление схемой — **только** Hibernate:
`spring.jpa.hibernate.ddl-auto=update` (§10.1). Миграционных файлов нет
(`db/migration/` удалён), Flyway-зависимости удалены (ADR-007, DEC-014).

Ожидаемая семантика схемы (что Hibernate создаёт из сущностей §5; точный
DDL — за Hibernate, имена колонок закреплены `@Column`):

```sql
CREATE TABLE task (
    id         UUID         PRIMARY KEY,
    name       VARCHAR(255) NOT NULL,
    urgency    VARCHAR(16)  NOT NULL,
    assignee   VARCHAR(255),
    created_at TIMESTAMP(6) NOT NULL
);

CREATE TABLE task_state (
    id         UUID         PRIMARY KEY,
    task_id    UUID         NOT NULL,
    state      VARCHAR(100) NOT NULL,
    started_at TIMESTAMP(6) NOT NULL,
    seq        BIGINT       NOT NULL,
    CONSTRAINT uq_task_state_task_seq UNIQUE (task_id, seq),
    CONSTRAINT fk_task_state_task FOREIGN KEY (task_id)
        REFERENCES task (id) ON DELETE CASCADE
);
```

Свойства:

- **Идемпотентность (NFR-05):** `update` на каждом старте сравнивает
  метаданные сущностей с фактической схемой и применяет только
  недостающее; повторный запуск — no-op, данные не трогаются.
- **AC-05:** таблицы/колонки при повторном старте **не дропнутся** —
  персистентность файлового H2 сохраняется; `create`/`create-drop`
  отклонены (ADR-007) как противоречащие AC-05.
- **AC-06:** не зависит от механизма управления схемой.
- Ограничения режима (ADR-007, §17): только добавление объектов; удаление
  колонок/таблиц и смена типов — не поддерживаются; схема не версионируется
  файлами; дреф не обнаруживается на старте.

### 6.2 Файловый H2 (DEC-002, DEC-007)

- URL приложения: `jdbc:h2:file:./data/h2/tasks;DB_CLOSE_DELAY=-1`
  (относительно каталога запуска; `DB_CLOSE_DELAY=-1` держит БД открытой
  на все соединения пула в пределах JVM; при завершении JVM H2
  закрывает и выгружает файл).
- Каталог `./data/h2` **создаётся автоматически** H2 2.x (подтверждено
  smoke-запуском round-01: H2 2.5.252 создал каталог без дополнительной
  конфигурации).
- Файлы БД **не коммитятся** — `data/` в корневом `.gitignore` (DEC-008).
- IT-тесты: отдельный файловый H2 во временном каталоге (`@TempDir`),
  in-memory запрещён (DEC-007, §14.2).
- Консоль H2 (`spring.h2.console`) **не включается** (§11).
- Локальная файловая БД round-01 содержит «сиротскую» таблицу
  `task_state_history` (+ `flyway_schema_history`): `update` её не дропнет,
  приложение её не использует. Перед smoke-запуском round-02 локальный
  `process-model/data/` удаляется (T-12, tasks-round-02.md).

### 6.3 Транзакционные границы (правило стека: транзакции на сервисе)

| Метод сервиса | Тип транзакации | Содержимое |
|---|---|---|
| `createTask` | `@Transactional` (write) | вставка `Task` + первой записи `TaskState` («СОЗДАНА», `seq = 1`) — атомарно (AC-02) |
| `changeState` | `@Transactional` (write) | проверка существования задачи (404 при отсутствии) + `seq = max(seq)+1` + вставка записи — атомарно |
| `getTask`, `getHistory`, `getCurrentState` | `@Transactional(readOnly = true)` | только чтение |

Конкурентные `changeState` по одной задаче: вторая вставка нарушает
`UNIQUE (task_id, seq)` → `DataIntegrityViolationException` → `500` +
ERROR-лог (ограничение scope, §17). Повтор (retry)/оптимистичная блокировка
— вне scope (ADR-006).

## 7. REST-контракт (порт 8081, DEC-006) — ровно 2 DTO (ADR-008)

Базовый путь: `/api/v1/tasks`. Сервер: Tomcat (MVC). Формат — JSON (UTF-8).
Все даты в ответах — ISO-8601 UTC с `Z` (например,
`2026-12-01T10:00:00.123Z`; ADR-003). IT проверяет даты парсингом в
`Instant`, а не точной строкой (ADR-003).

Тела запросов и ответов — только `dto.Task` и `dto.TaskState`
(+ `ApiError` для ошибок, §7.3). 7 DTO ревизии 1 удалены (ADR-008).

### 7.1 Эндпоинты

| # | Метод | Путь | Описание | Успех | Ошибки |
|---|---|---|---|---|---|
| 1 | POST | `/api/v1/tasks` | Создать задачу. Тело — `Task`; зачётные поля: `name`, `urgency`, `assignee`; `id`/`createdAt` из тела **игнорируются** (система) | `201`, `Location: /api/v1/tasks/{id}`, тело — `Task` (все поля; `id`/`createdAt` — системные) | 400, 500 |
| 2 | GET | `/api/v1/tasks/{id}` | Получить задачу | `200`, `Task` | 400 (некорректный UUID), 404 |
| 3 | GET | `/api/v1/tasks/{id}/history` | История состояний — **JSON-массив `TaskState[]`**, по возрастанию `seq` (начальная запись первой) | `200`, `TaskState[]` | 400, 404 |
| 4 | GET | `/api/v1/tasks/{id}/state` | Текущее состояние — запись с `max(seq)` (FR-03) | `200`, `TaskState` | 400, 404 |
| 5 | PUT | `/api/v1/tasks/{id}/state` | Изменить состояние: добавить запись в историю (DEC-005). Тело — `TaskState`; зачётное поле: `state`; `id`/`taskId`/`startedAt`/`seq` из тела **игнорируются** (система) | `200`, `TaskState` — новая запись (новое текущее состояние) | 400, 404, 500 |

Семантика `PUT .../state`: каждый вызов добавляет новую запись истории
(append-only, без дедупликации — повтор того же состояния создаёт ещё одну
запись с новым `seq`), в ответ возвращается новая запись.

Не предусмотрен список задач (`GET /api/v1/tasks`) — не требуется FR.

### 7.2 DTO (`dto/`) — ровно два (ADR-008)

`dto/Task` (record; поля сущности `domain.Task`; используется как тело
эндпоинтов 1 (вход) и 1, 2 (выход)):

```json
{
  "id": "0f8fad5b-d9cb-469f-a165-70867728950e",
  "name": "Мигрировать сервис",
  "urgency": "HIGH",
  "assignee": "ivan.petrov",
  "createdAt": "2026-12-01T10:00:00.123Z"
}
```

| Компонент | Тип | Валидация (Bean Validation, на входе) |
|---|---|---|
| `id` | `UUID` | нет (системное поле; при создании из тела игнорируется) |
| `name` | `String` | `@NotBlank @Size(max = 255)` (FR-01) |
| `urgency` | `Urgency` | `@NotNull`; невалидное значение в JSON → 400 (ошибка десериализации, §7.3) |
| `assignee` | `String` | `@Size(max = 255)`, `null` допустим (DEC-004, DEC-009) |
| `createdAt` | `Instant` | нет (системное поле; при создании из тела игнорируется) |

Тело запроса эндпоинта 1: `{ "name": "...", "urgency": "HIGH", "assignee": "..." }`
(`id`/`createdAt` могут отсутствовать — и должны отсутствовать; если
присланы — игнорируются).

`dto/TaskState` (record; поля сущности `domain.TaskState`; используется как
тело эндпоинтов 3, 4 (выход, массив/одна запись) и 5 (вход)):

```json
{
  "id": "7c9e6679-7425-40de-944b-e07fc1f90ae7",
  "taskId": "0f8fad5b-d9cb-469f-a165-70867728950e",
  "state": "В РАБОТЕ",
  "startedAt": "2026-12-01T11:30:00.456Z",
  "seq": 2
}
```

| Компонент | Тип | Валидация (Bean Validation, на входе) |
|---|---|---|
| `id` | `UUID` | нет (системное поле; из тела PUT игнорируется) |
| `taskId` | `UUID` | нет (из тела PUT игнорируется — задача определяется путём) |
| `state` | `String` | `@NotBlank @Size(max = 100)` (FR-02, DEC-005) |
| `startedAt` | `Instant` | нет (системное поле; из тела PUT игнорируется) |
| `seq` | `Long` | нет (системное поле; из тела PUT игнорируется) |

Тело запроса эндпоинта 5: `{ "state": "В РАБОТЕ" }`.

Правило системных полей (общее): на **входе** (`createTask`, `changeState`)
значения `id`, `createdAt`, `taskId`, `startedAt`, `seq` из тел запросов
**не используются** — генерируются доменом (ADR-006/ADR-008, §9).
`fromDto` — полный зеркальный маппинг для round-trip (unit-тесты, §14.1).

### 7.3 Ошибки (ADR-004)

Единый формат `ApiError` (`dto/ApiError.java` — служебный DTO, не DTO
сущности; остаётся без изменений), все ошибки — через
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
  `500` — остальное (в т.ч. конфликт `UNIQUE (task_id, seq)` при
  параллельных `changeState`, §6.3), `message` — фиксированный
  «Внутренняя ошибка сервера», детали — только в лог (WARN/ERROR).

## 8. Слои и структура пакетов

```text
process-model/src/main/java/net/tyt/process/model
├── ModelApplication.java        # @SpringBootApplication,
│                                # @EnableConfigurationProperties(TaskProperties.class);
│                                # @Bean Clock — DEC-019 (бин из упразднённого config/)
├── TaskProperties.java          # @ConfigurationProperties("process-model")
│                                # — корневой пакет (DEC-019; ex config/)
├── controller/
│   └── TaskController.java      # REST (§7), без бизнес-логики
├── domain/
│   ├── Task.java                # + toDto() / static fromDto() (ADR-008)
│   ├── TaskState.java           # (ex TaskStateHistory, DEC-014);
│   │                            # + toDto() / static fromDto() (ADR-008)
│   └── Urgency.java
├── dto/
│   ├── Task.java                # record: id, name, urgency, assignee, createdAt
│   ├── TaskState.java           # record: id, taskId, state, startedAt, seq
│   └── ApiError.java            # служебный DTO ошибок (ADR-004)
├── exception/
│   ├── TaskNotFoundException.java   # extends RuntimeException, id в поле/сообщении
│   └── GlobalExceptionHandler.java  # @RestControllerAdvice (§7.3)
├── repository/
│   ├── TaskRepository.java
│   └── TaskStateRepository.java     # (ex TaskStateHistoryRepository)
└── service/
    └── TaskService.java           # @Service, @Transactional (§6.3)
```

Удаляется (round-02, ADR-008): пакет `mapper/` (`TaskMapper`), 6 DTO
ревизии 1 (`TaskCreateRequest`, `TaskResponse`, `TaskStateChangeRequest`,
`TaskStateResponse`, `TaskStateEntryResponse`, `TaskHistoryResponse`).

Удаляется (round-03, DEC-019): пакет `config/` (ClockConfiguration,
TaskProperties — перенесён в корневой пакет), `ModuleInfo.java`,
`src/main/resources/.gitkeep`; удалён неиспользуемый конструктор
`Task(String, Urgency, String)` (NB-01 ревью round-02).

Правила (NFR-05, стек): DI только через конструктор; DTO не смешиваются с
сущностями (отдельный пакет `dto/`), маппинг явный (построчный, без
рефлексии) — размещён в сущностях (`toDto()`/`fromDto()`) по DEC-014;
контроллер тонкий; `spring.jpa.open-in-view=false`.

**Конвенция импортов (следствие DEC-014: у сущностей и DTO одинаковые
simple-name):**

- в `service/` и `controller/` — импортируются simple-name классов `dto.*`
  (они — публичный контракт методов/подписей); сущности `domain.*` в этих
  классах обозначаются **полностью квалифицированными именами**
  (`net.tyt.process.model.domain.Task`, `net.tyt.process.model.domain.TaskState`);
- в `repository/` и `domain/` — импортируются simple-name сущностей;
- в `dto/` — импорт enum `domain.Urgency` (simple-name, конфликта нет).

## 9. Публичный интерфейс сервиса (контракт для unit-тестов)

```java
// net.tyt.process.model.service.TaskService
// импорты: net.tyt.process.model.dto.Task, net.tyt.process.model.dto.TaskState
// сущности domain.* — FQCN (конвенция §8)

@Service
public class TaskService {
    Task            createTask(Task request);                       // write
    Task            getTask(UUID id);                                // readOnly
    List<TaskState> getHistory(UUID id);                             // readOnly
    TaskState       getCurrentState(UUID id);                        // readOnly
    TaskState       changeState(UUID id, TaskState request);         // write
}
```

Поведение:

- `createTask` — `new domain.Task(request.name(), request.urgency(),
  request.assignee(), now)` (`request.id()`/`request.createdAt()`
  игнорируются; `now` — из `Clock`) + начальная запись
  `new domain.TaskState(task, initialState, now, 1L)` (`initialState` —
  `TaskProperties`, §10.3) в одной транзакции (AC-02). Возврат —
  `saved.toDto()`.
- `changeState` — задача не найдена → `TaskNotFoundException` (404);
  `seq = max(seq по задаче) + 1` (`findFirstByTaskIdOrderBySeqDesc`);
  `new domain.TaskState(task, request.state(), now, seq)`
  (`request.id()/taskId()/startedAt()/seq()` игнорируются); возврат —
  `saved.toDto()`. Конфликт `UNIQUE (task_id, seq)` →
  `DataIntegrityViolationException` → 500 (§6.3, §17).
- `getTask` — найдена → `entity.toDto()`; не найдена →
  `TaskNotFoundException`.
- `getHistory` — задача не найдена → `TaskNotFoundException`; иначе записи
  `findByTaskIdOrderBySeqAsc` → `List<dto.TaskState>` (`toDto()`).
- `getCurrentState` — задача не найдена → `TaskNotFoundException`; запись
  `findFirstByTaskIdOrderBySeqDesc` → `toDto()`; пустая история при
  существующей задаче — нарушение инварианта → `IllegalStateException`
  (→ 500).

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
      ddl-auto: update      # ADR-007: создание+обновление схемы через Hibernate
    open-in-view: false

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

Относительно round-01: **удалён** блок `spring.flyway.enabled` (ADR-007);
`ddl-auto` изменён `validate` → `update` (ADR-007).

Переопределение при запуске — стандартными переменными окружения Boot
(`SERVER_PORT`, `SPRING_DATASOURCE_URL`, `SPRING_JPA_HIBERNATE_DDL_AUTO`,
`PROCESS_MODEL_TASK_INITIAL_STATE`).

### 10.2 Секреты

Секретов нет (NFR-04): пустой пароль локального H2 — не секрет
(файловая БД, нет сети). Внешних секретов/ключей у сервиса нет;
`application-local.yml` не создаётся.

### 10.3 `TaskProperties` (корневой пакет; DEC-019 — ex `config/`)

`@ConfigurationProperties(prefix = "process-model")`: одно свойство
`task.initialState` (String, значение по умолчанию в коде — `СОЗДАНА`,
DEC-005; в yml задано явно). Активируется
`@EnableConfigurationProperties(TaskProperties.class)` на
`ModelApplication`. Россыпи `@Value` не используются (NFR-05).

По ревизии 3 (DEC-019) класс перенесён из пакета `config/` в корневой
пакет `net.tyt.process.model` (аннотация и поведение без изменений);
пакет `config/` упразднён. Бин `Clock` (системное время UTC, ADR-003)
объявлен `@Bean` в `ModelApplication` (ранее — `config/ClockConfiguration`)
и инжектируется в `TaskService` конструктором (design.md §9).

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
  экспонируются на основном порту (DEC-010).
- Логи: Logback (default Boot), уровень INFO; структурированные (JSON) логи
  — вне scope, как в TASK-001.
- Метрики: собираются через actuator (jvm, http), наружу не экспонируются.

## 13. Нефункциональные требования — как достигаются

| NFR | Механизм |
|---|---|
| NFR-01 (`mvn -B verify` — BUILD SUCCESS) | T-12 (корневой verify), гейт Development; IT — failsafe (настроен в TASK-001) |
| NFR-02 (Java 21, Boot 4.2.0) | наследуется от `process-parent` (TASK-001 §7), в модуле версий не указывается |
| NFR-03 (только файловый H2; IT — отдельный файл во временном каталоге) | §6.2 (URL приложения), §14.2 (URL IT: `@TempDir`, in-memory отсутствует в конфигурациях) |
| NFR-04 (нет секретов/реальных данных) | §10.2; тесты — сгенерированные имена/assignee; `data/` не в git (DEC-008) |
| NFR-05 (правила стека) | §8 (DI, DTO, явный маппинг в сущностях), §7.2 (Bean Validation), §7.3 (@ControllerAdvice), §6.3 (транзакции на сервисе), §6.1 (схема — `ddl-auto=update`: идемпотентное управление из сущностей, ADR-007) |

## 14. Требования к тестам

### 14.1 Unit-тесты (разработчик, surefire, **без Spring-контекста**, без `*IT`)

Контекст Boot не поднимается: unit-тесты не должны создавать `./data/h2`
на машине разработчика (DEC-007) и не должны зависеть от сети.

- `service/TaskServiceTest` (JUnit 5 + Mockito + AssertJ, фиксированный
  `Clock`) — сценарии ревизии 2:
  - `createTask`: сущность сохранена; `createdAt` = «now» (система);
    сохранена **одна** запись `TaskState` с `state = initialState`
    («СОЗДАНА»), `startedAt = now`, **`seq = 1`** (AC-01, AC-02);
    `request.id()`/`request.createdAt()` игнорируются (в сущности —
    системные значения);
  - `getTask` — найдена → корректный `dto.Task`; не найдена →
    `TaskNotFoundException`;
  - `getHistory` — возвращает записи в порядке **`seq ASC`** (AC-03);
    задача не найдена → `TaskNotFoundException`;
  - `getCurrentState` — запись с **`max(seq)`** (AC-04); задача не найдена →
    `TaskNotFoundException`; история пуста → `IllegalStateException`;
  - `changeState` — задача не найдена → `TaskNotFoundException`; найдена →
    сохранена запись с переданным `state`, `startedAt = now`,
    **`seq = max + 1`** (AC-03); повтор того же `state` → ещё одна запись
    (без дедупликации); конфликт `UNIQUE (task_id, seq)`
    (`DataIntegrityViolationException` от репозитория) → пробрасывается
    (→ 500, §6.3).
- `domain/TaskDtoTest` — конвертация `toDto()`/`fromDto()` (ADR-008):
  round-trip `Task → dto.Task → Task` с сохранением всех полей;
  `assignee = null`; все значения `Urgency`; `fromDto(null) → null`;
  `id`/`createdAt` зеркально.
- `domain/TaskStateDtoTest` — конвертация `toDto()`/`fromDto()`:
  round-trip всех полей (включая `seq`); `fromDto(null) → null`;
  `fromDto` — отсоединённая ссылка `Task` с тем же `taskId`
  (`getTask().getId()` совпадает); `toDto` при proxy/отсоединённом `Task`
  выводит `taskId` без инициализации lazy-ссылки.
- `mapper/TaskMapperTest` — **удаляется** (маппер упразднён, ADR-008).
- `ModuleInfoTest` — **удалён** (вместе с `ModuleInfo`, DEC-019.2).

### 14.2 Интеграционные тесты (контракт для тестировщика, failsafe, `*IT.java`)

Механизмы (зона тестировщика):

- `@SpringBootTest(webEnvironment = RANDOM_PORT)` + MockMvc/TestRestClient
  (MVC); клиент — на усмотрение тестировщика.
- Файловый H2 в временном каталоге (DEC-007, NFR-03): `@TempDir` +
  `@DynamicPropertySource`:
  `spring.datasource.url = jdbc:h2:file:<tmpdir>/it/tasks;DB_CLOSE_DELAY=-1`.
  Временный каталог — на усмотрение тестировщика (`target/` не использовать:
  `mvn clean` удалит БД во время сборки). `ddl-auto: update` из общего
  `application.yml` действует; на чистом файле схема создаётся Hibernate'ом
  при первом старте контекста.
- Конфигурационные файлы IT (если понадобятся) — только
  `src/test/resources/it/`.

Контракты сценариев (пути/коды/тела — §7):

- AC-01: `POST /api/v1/tasks` (тело `Task`: `name`/`urgency`/`assignee`) →
  `201`, `Location` содержит id, в теле `id` — корректный UUID, `createdAt`
  не null и в пределах допустимого отклонения от «now» (например ≤ 10 с);
  `name` пустое → `400` с `fields`; `urgency: "SUPER"` → `400`.
- AC-02: после создания `GET /api/v1/tasks/{id}/history` → массив из ровно
  1 записи `TaskState`: `state = "СОЗДАНА"`, `seq = 1`, `taskId` = id
  задачи, `id` — корректный UUID, `startedAt` ≈ «now».
- AC-03: `PUT /api/v1/tasks/{id}/state` (тело `{ "state": "В РАБОТЕ" }`) →
  `200`, запись `TaskState` с `seq = 2`; повторное `GET .../history` →
  массив из 2 записей в порядке `seq` (1, 2; состояния «СОЗДАНА»,
  «В РАБОТЕ»), `startedAt` не убывает.
- AC-04: `GET /api/v1/tasks/{id}/state` → 200, возвращает запись, равную
  **последней** записи `GET .../history` (`state`, `startedAt`, `seq`, `id`).
- AC-05: персистентность: в одном запуске (контексте) создать задачу →
  полностью закрыть контекст → запустить второй независимый запуск
  приложения на том же временном файле H2 → задача доступна
  (`GET /api/v1/tasks/{id}` → 200, история сохранена). Механизм
  «двух запусков» (программный `SpringApplication.run` дважды или
  закрытие/повторный подъём контекста) — на усмотрение тестировщика;
  требование — два независимых запуска на одном файловом H2. Дополнительно
  подтверждает идемпотентность `ddl-auto=update`: при втором старте схема
  не пересоздаётся и данные не теряются (ADR-007).
- Ошибки: `GET /api/v1/tasks/<несуществующий uuid>` → `404` с единым
  форматом §7.3; `GET /api/v1/tasks/not-a-uuid` → `400`.
- AC-06: `./mvnw -B verify` из корня → `BUILD SUCCESS` (проверка сборки —
  на тестировщика в раунде TESTING).

## 15. Трассировка требований

Задачи — round-02 (`tasks-round-02.md`, T-07..T-12); round-01 (T-01..T-06)
исполнен и перезаписывается рефакторингом.

| Требование | Где в дизайне | Задачи |
|---|---|---|
| FR-01 (сущность Task) | §5.1, §7 | T-08, T-09, T-10 |
| FR-02 (история, начальная «СОЗДАНА», открытые состояния) | §5.2–5.3, §6.1, §9 | T-08, T-10 |
| FR-03 (текущее состояние — отдельный запрос) | §5.3, §7.1 (эндпоинт 4), §9 | T-08, T-10 |
| FR-04 (файловый H2 `./data/h2/tasks`) | §6.2, §10.1 | T-07 |
| FR-05 (REST API, порт 8081) | §4, §7, §10.1 | T-07, T-10 |
| NFR-01..NFR-05 | §13 | T-07..T-12 |
| AC-01 (создание, createdAt система) | §7.1-1, §9, §14.1–14.2 | T-10, T-11, T-12 (IT — тестировщик) |
| AC-02 (начальная запись истории) | §5.2, §6.3, §14.1–14.2 | T-10, T-11, T-12 (IT — тестировщик) |
| AC-03 (изменение состояния + хронология) | §5.3, §7.1-5, §14.1–14.2 | T-08, T-10, T-11, T-12 (IT — тестировщик) |
| AC-04 (текущее состояние = последняя запись) | §5.3, §7.1-4, §14.1–14.2 | T-08, T-10, T-11, T-12 (IT — тестировщик) |
| AC-05 (персистентность, повторный запуск) | §6.1–6.2, §14.2 | IT — тестировщик (механика T-07: `ddl-auto=update`) |
| AC-06 (`mvn -B verify` зелёный) | §13 (NFR-01) | T-12 (финальная проверка — TESTING) |

## 16. ADR

| ADR | Тема | Статус |
|---|---|---|
| ADR-001 | Миграции БД: Flyway (vs `schema.sql`) | **SUPERSEDED** (ADR-007, DEC-014) |
| ADR-002 | История состояний: отдельная таблица 1:N + идентификаторы (UUID task; id записей — **заменено ADR-006**) | принято (частично superseded) |
| ADR-003 | Представление дат: `Instant` (UTC), `TIMESTAMP(6)`, ISO-8601 в JSON | принято (без изменений, см. замечание) |
| ADR-004 | Единый формат ошибок API (`@RestControllerAdvice`) | принято (без изменений) |
| ADR-005 | process-model: библиотека → Spring Boot-приложение; веб-стек — Spring MVC (Boot 4: `starter-webmvc`) | принято (набор зависимостей — см. ADR-007) |
| ADR-006 | id записей состояний — UUID; порядок — `seq` на задачу, `UNIQUE (task_id, seq)` | принято (DEC-014) |
| ADR-007 | Схема БД — Hibernate `ddl-auto=update` вместо Flyway | принято (DEC-014) |
| ADR-008 | DTO — ровно 2, по одному на сущность; `toDto()`/`fromDto()` в сущностях; `TaskMapper` упразднён | принято (DEC-014) |

## 17. Риски и снижение

| Риск | Влияние | Снижение |
|---|---|---|
| Boot 4.2.0 (Framework 7, Jackson 3) — новые API; расхождения с примерами 3.x | Мелкие поломки сборки/сериализации | ADR-003 TASK-001: при расхождении разработчик фиксирует вопрос в `questions-to-manager.md`, не «чинит» молча; контракт дат (§7.1) проверяется парсингом, не строкой; факты round-01 (Jackson 3.1.8, аннотации `com.fasterxml.jackson.annotation`) — в `changes.md` round-01 |
| `ddl-auto=update` — только добавляющий режим: удаление/смена типа колонок не поддерживаются, схема не версионируется, дреф не обнаруживается на старте (ADR-007) | Расхождение сущности и файловой БД при будущих изменениях схемы; старые объекты остаются «сиротами» | Scope TASK-002 — локальная файловая БД одного сервиса; IT каждый раз на чистом файле (схема «с нуля») + smoke T-12; перенос на производственную БД/миграции — отдельное решение (ADR-007) |
| Старая локальная БД round-01: таблицы `task_state_history`, `flyway_schema_history` не дропнутся `update` | «Сиротские» данные в локальном файле; на работу не влияют | Перед smoke round-02 удалить локальный `process-model/data/` (T-12); IT — свой файл в `@TempDir` |
| H2 + UUID: маппинг `java.util.UUID` в Hibernate 7 — тип колонки генерируется Hibernate (в round-01 колонку создавал Flyway: `id UUID`, `validate` прошёл) | В худшем случае — иная (но рабочая) колонка для UUID; старт/IT на чистом файле выявят проблему сразу | T-08/T-12: smoke на чистом `data/` + IT AC-05; при несовместимости — вопрос менеджеру (паттерн round-01) |
| Параллельные `changeState` одной задачи: `UNIQUE (task_id, seq)` → вторая вставка падает (500), в отличие от round-01 (identity: обе добавлялись) (ADR-006) | Редкая в локальном single-user-контуре операция возвращает 500 | Задокументировано как ограничение scope; ERROR-лог; retry/оптимистичная блокировка — будущая задача; порядок «текущего» при этом остаётся однозначным |
| Одинаковые simple-name у сущностей и DTO (`Task`/`TaskState` в `domain` и `dto`) | Ошибки импорта/неявные обращения | Конвенция импортов зафиксирована (§8, §9); критерии T-10 |
| Файлы `./data/h2` случайно попадут в git | Нарушение NFR-04 | DEC-008 (`data/` в корневом `.gitignore`); чек T-12 |
| H2 2.x в конкретной версии BOM не создаёт родительский каталог `./data/h2` | Не стартует приложение при чистом запуске | Подтверждено round-01 (H2 2.5.252 создаёт каталог); при смене версии BOM — fallback: явное создание каталога в `@Configuration`-бине + запись в `changes.md` |
| Порт 8081 занят при ручном запуске | Не влияет на `mvn verify` | `SERVER_PORT` (§10.1) |
| `./data/h2` зависит от CWD запуска | Две локальные БД при запуске из разных каталогов | Задокументировано (§3): рекомендован запуск из `process-model/`; DEC-002 определяет поведение как «относительно каталога запуска» |
