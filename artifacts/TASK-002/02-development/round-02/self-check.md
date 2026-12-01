# Self-check: TASK-002, 02-development, round-02

- Роль: developer
- Дата: 2026-12-01
- Охват: T-07..T-12 завершены (основание DEC-014, дизайн ревизия 2, ADR-006/007/008).
- Среда: JDK 25.0.3 (компиляция с `--release 21`), Maven 3.9.16
  (Maven Wrapper; все команды — `./mvnw` из корня, NFR-05),
  Spring Boot 4.2.0, Spring Framework 7, Hibernate 7.4.15.Final,
  jakarta.persistence-api 3.2.0, H2 2.5.252, Jackson 3.1.8 (tools.jackson)
  + jackson-annotations 2.21.
- Зона записи соблюдена: `process-model/src/main/**`,
  `process-model/src/test/**` (кроме `*IT.java` — их в модуле нет),
  `process-model/pom.xml`, `artifacts/TASK-002/02-development/round-02/**`.
  `*IT.java`, `src/test/resources/**`, корневые файлы, `01-architecture/**`,
  `03-testing/**` — не тронуты.

## Команды и результаты (все — из корня проекта)

### 1. T-07: Flyway удалён, `ddl-auto: update`

```bash
$ ./mvnw -B -pl process-model verify
[INFO] Tests run: 19, Failures: 0, Errors: 0, Skipped: 0   (набор round-01, ещё не переделан)
[INFO] BUILD SUCCESS

$ ./mvnw -B -pl process-model dependency:tree | grep -i flyway
(совпадений нет — flyway-* в дереве отсутствуют)
```

Критерии T-07: BUILD SUCCESS ✅; `dependency:tree` без `flyway-*` ✅;
каталог `db/migration/` отсутствует ✅; `application.yml`: `spring.flyway`
нет, `ddl-auto: update` ✅ (порт 8081, URL H2, `open-in-view: false`,
actuator `health,info` — без изменений).

### 2. T-10 (гейт рабочего цикла T-08..T-10)

```bash
$ ./mvnw -B -pl process-model verify
[INFO] Tests run: 15, Failures: 0, Errors: 0, Skipped: 0 -- in net.tyt.process.model.service.TaskServiceTest
[INFO] Tests run: 1,  Failures: 0, Errors: 0, Skipped: 0 -- in net.tyt.process.model.ModuleInfoTest
[INFO] BUILD SUCCESS
```

Критерии T-08/T-09/T-10: модуль компилируется ✅; в `dto/` ровно 3 класса
(`Task`, `TaskState`, `ApiError`) ✅; пакета `mapper/` нет ✅;
`TaskStateHistory*` в main-коде нет ✅; DI только через конструктор ✅;
бизнес-логики в контроллере нет ✅; конвенция импортов §8 соблюдена
(simple-name `dto.*` + FQCN `domain.*` в `service`/`controller`; FQCN
`dto.*` в `domain`-классах — simple-name конфликтует с пакетом) ✅;
`System.out.println`/закомментированного кода нет ✅.
`GlobalExceptionHandler` — без изменений: `DataIntegrityViolationException`
покрывается generic `@ExceptionHandler(Exception.class)` → 500
«Внутренняя ошибка сервера» + ERROR-лог ✅.

Замечание: `TaskServiceTest` переписан **в рамках рабочего цикла
T-08..T-10** (тестовые источники модуля должны компилироваться, иначе гейт
T-10 недостижим; final-версия — полный набор сценариев §14.1, см. T-11).

### 3. T-11: unit-тесты ревизии 2

```bash
$ ./mvnw -B -pl process-model test
[INFO] Tests run: 15, Failures: 0, Errors: 0, Skipped: 0 -- in net.tyt.process.model.service.TaskServiceTest
[INFO] Tests run: 6,  Failures: 0, Errors: 0, Skipped: 0 -- in net.tyt.process.model.domain.TaskDtoTest
[INFO] Tests run: 5,  Failures: 0, Errors: 0, Skipped: 0 -- in net.tyt.process.model.domain.TaskStateDtoTest
[INFO] Tests run: 1,  Failures: 0, Errors: 0, Skipped: 0 -- in net.tyt.process.model.ModuleInfoTest
[INFO] Tests run: 27, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

Критерии T-11: все публичные методы `TaskService` покрыты ✅;
Spring-контекст не поднимается, `./data/h2` unit-тестами не создаётся,
сеть не используется ✅; `ModuleInfoTest` без изменений ✅;
`mapper/TaskMapperTest` удалён ✅.

### 4. T-12: корневая сборка

```bash
$ ./mvnw -B verify
[INFO] process-parent ..................................... SUCCESS
[INFO] process-ui ......................................... SUCCESS   (unit: 2)
[INFO] process-gateway .................................... SUCCESS   (unit + failsafe IT — GatewayWebIT)
[INFO] process-model ...................................... SUCCESS   (unit: 27; failsafe: «No tests to run» — *IT появятся на шаге TESTING)
[INFO] process-engine ..................................... SUCCESS
[INFO] BUILD SUCCESS
```

Критерии T-12: корневой `verify` → BUILD SUCCESS ✅; `data/**` и `target/**`
в git не попали ✅ (`git check-ignore`: `data/` → строка 6 корневого
`.gitignore`, `target/` → строка 2). В репозитории нет: `db/migration/**` ✅,
flyway-зависимостей ✅, `mapper/` ✅, 6 старых DTO ✅, `TaskStateHistory*` ✅
(единственное упоминание «TaskStateHistory» — историческая справка в Javadoc
`TaskState.java`: «round-01: TaskStateHistory — переименована, DEC-014»,
аналогично заголовку design.md §5.2; комментарий в `pom.xml` фиксирует
**удаление** Flyway по ADR-007, а не зависимость).

### 5. T-12: smoke-запуск (чистая БД + персистентность)

Перед запуском удалён локальный `process-model/data/` (остаток round-01:
`task_state_history` + `flyway_schema_history` — ADR-007, §6.2).

#### 5.1 Первый старт (схема «с нуля», Hibernate `update`)

```bash
$ ./mvnw -B -pl process-model spring-boot:run   # из корня; working dir приложения — basedir модуля
... Tomcat started on port 8081 (http) ...
... Started ModelApplication in 2.159 seconds ...
```

- Каталог `./data/h2` создан H2 2.5.252 автоматически (риск §17 не
  подтвердился, как в round-01).
- Схема создана из сущностей: проверено H2 Shell (после остановки,
  `INFORMATION_SCHEMA`):

```
TASK:         ID UUID NOT NULL (PK), NAME VARCHAR(255) NOT NULL,
              URGENCY ENUM NOT NULL, ASSIGNEE VARCHAR(255),
              CREATED_AT TIMESTAMP(6) WITH TIME ZONE NOT NULL
TASK_STATE:   ID UUID NOT NULL (PK), TASK_ID UUID NOT NULL (FK),
              STATE VARCHAR(100) NOT NULL,
              STARTED_AT TIMESTAMP(6) WITH TIME ZONE NOT NULL,
              SEQ BIGINT NOT NULL
CONSTRAINTS:  PK(task), PK(task_state),
              UQ_TASK_STATE_TASK_SEQ UNIQUE (TASK_STATE),
              FK TASK_STATE→TASK, DELETE_RULE = CASCADE
```

  Наблюдение (в пределах оговорки §6.1 «точный DDL — за Hibernate»):
  `Instant` → `TIMESTAMP(6) WITH TIME ZONE`, `@Enumerated(STRING)` →
  нативный `ENUM` H2; имена колонок — как зафиксировано `@Column`.
  «Сиротских» таблиц round-01 в файле нет.

- Эндпоинты (localhost:8081):

| # | Запрос | Ожидаемо | Факт |
|---|---|---|---|
| 1 | `POST /api/v1/tasks` `{"name":"Мигрировать сервис","urgency":"HIGH","assignee":"ivan.petrov"}` | 201 + Location + `Task` | 201, `Location: /api/v1/tasks/68f12be5-...`, `{"id":"68f12be5-...","name":"Мигрировать сервис","urgency":"HIGH","assignee":"ivan.petrov","createdAt":"2026-12-01T05:57:21.964357788Z"}` ✅ |
| 2 | `GET /api/v1/tasks/{id}` | 200, `Task` | 200, `createdAt":"...05:57:22.032607Z"` (микросекунды после roundtrip `TIMESTAMP(6)`) ✅ |
| 3 | `GET /{id}/history` (1-й) | 200, массив `TaskState[]` из 1 записи, seq=1 | 200, `[{"id":"5180f8e8-...","taskId":"9be788db-...","state":"СОЗДАНА","startedAt":"...032607Z","seq":1}]` ✅ |
| 4 | `GET /{id}/state` | 200, запись max(seq) | 200, та же запись (seq=1) ✅ |
| 5 | `PUT /{id}/state` `{"state":"В РАБОТЕ"}` | 200, новая запись seq=2 | 200, `{"id":"71e12ea3-...","taskId":"9be788db-...","state":"В РАБОТЕ","startedAt":"...25.235354399Z","seq":2}` ✅ |
| 6 | `GET /{id}/history` (2-й) | 2 записи, seq 1→2, `startedAt` не убывает | 200, `[СОЗДАНА seq=1 05:57:22.032607Z, В РАБОТЕ seq=2 05:57:25.235354Z]` ✅ |
| 7 | `GET /{id}/state` (после PUT) | 200, запись seq=2 | 200, `state:"ГОТОВА"...` — см. 7б; здесь — `{"state":"В РАБОТЕ","seq":2}` ✅ |
| 7б | `PUT /{id}/state` с системными полями в теле: `{"id":"aaaa...","taskId":"bbbb...","state":"ГОТОВА","startedAt":"2020-01-01T00:00:00Z","seq":99}` | 200, **все системные поля игнорируются**: новый id, taskId из пути, startedAt ≈ now, seq = max+1 = 3 | 200, `{"id":"5061d6c3-...","taskId":"9be788db-...","state":"ГОТОВА","startedAt":"...30.402379235Z","seq":3}` ✅ |
| 8 | `GET /api/v1/tasks/not-a-uuid` | 400 | 400, `{"status":400,"error":"Bad Request","message":"Некорректный идентификатор задачи"}` ✅ |
| 9 | `GET /api/v1/tasks/00000000-0000-0000-0000-000000000000` | 404 | 404, `{"status":404,"error":"Not Found","message":"Задача не найдена: 00000000-..."}` ✅ |
| 10 | `POST` `{"name":"","urgency":"LOW"}` | 400 с `fields` | 400, `{"message":"Ошибка валидации","fields":[{"field":"name","message":"не может быть пустым"}]}` ✅ |
| 11 | `POST` `{"name":"x","urgency":"SUPER"}` | 400 | 400, `{"message":"Тело запроса некорректно"}` ✅ |
| 12 | `PUT` `{"state":""}` | 400 с `fields` | 400, `{"fields":[{"field":"state","message":"не может быть пустым"}]}` ✅ |
| 13 | `GET /actuator/health`, `/actuator/info` | 200 (DEC-010) | health: `{"groups":["liveness","readiness"],"status":"UP"}` (вкл. check БД); info: `200 {}` ✅ |

Даты в ответах — ISO-8601 UTC c `Z` (контракт §7.1). Точность дробной части:
наносекунды до записи в БД, микросекунды после (следствие `TIMESTAMP(6)`,
ADR-003; как в round-01).

#### 5.2 Второй старт (персистентность, AC-05)

Перезапуск `./mvnw -B -pl process-model spring-boot:run` на **том же**
файле `tasks.mv.db`:

- Старт без ошибок, схема **не пересоздавалась** (`update` — no-op на
  совпадающей схеме), данные не потеряны:
  - `GET /api/v1/tasks/68f12be5-...` → 200 (задача видна) ✅
  - `GET .../history` → 200, `[СОЗДАНА seq=1]` ✅
  - `GET /api/v1/tasks/9be788db-.../history` → 200, 3 записи
    `seq = 1,2,3` (СОЗДАНА, В РАБОТЕ, ГОТОВА) ✅
  - `GET .../state` → 200, запись max(seq)=3 (ГОТОВА) ✅
- После остановки: `process-model/data/h2/tasks.mv.db` (36 КБ) +
  `tasks.trace.db` остались на диске, не попадают в git (DEC-008).

Приложение остановлено (оба раза), процессов `ModelApplication` не
осталось.

## Покрытие unit-тестами (process-model, 27 тестов)

| Метод/объект | Покрытие |
|---|---|
| `TaskService.createTask` | 3: начальная запись `СОЗДАНА`, `startedAt=now`, **seq=1** (AC-02); `createdAt=now` (AC-01); системные поля `request.id()`/`createdAt()` игнорируются (id/createdAt в сущности — системные); `initialState` из `TaskProperties` |
| `TaskService.getTask` | 2: found → `dto.Task` (assignee null); not found → `TaskNotFoundException` (404) |
| `TaskService.getHistory` | 2: порядок **seq ASC** (1,2,3) (AC-03), `taskId` у всех записей; not found → 404 |
| `TaskService.getCurrentState` | 3: запись **max(seq)** (AC-04); not found → 404; пустая история → `IllegalStateException` (500) |
| `TaskService.changeState` | 5: **seq = max+1** (2 при max=1); системные поля из тела (`id`/`startedAt`/`seq=99`) игнорируются; not found → 404; повтор состояния — без дедупликации; конфликт `UNIQUE (task_id, seq)` (`DataIntegrityViolationException` от `save`) → пробрасывается (→ 500, §6.3/§17) |
| `Task.toDto/fromDto` (`TaskDtoTest`) | 6: round-trip всех 5 полей (id/createdAt зеркально), `assignee=null` (2 сценария), все 4 значения `Urgency`, `fromDto(null)→null` |
| `TaskState.toDto/fromDto` (`TaskStateDtoTest`) | 5: round-trip всех 5 полей (вкл. `seq`), `fromDto(null)→null`, `fromDto` → отсоединённый `Task` с тем же `taskId` (остальные поля null), `toDto` выводит `taskId` без инициализации ссылки |
| `ModuleInfoTest` | 1 (без изменений, TASK-001) |

Unit-тесты: без Spring-контекста, фиксированный `Clock`, `./data/h2` не
создаётся, сеть не используется.

## Версии/расхождения (Boot 4.2.0 / JPA 3.2)

1. `jakarta.persistence.OnDelete`/`OnDeleteAction` в `jakarta.persistence-api
   3.2.0` **отсутствуют** (проверено содержимым jar 3.1.0/3.2.0) →
   использованы `org.hibernate.annotations.OnDelete` +
   `org.hibernate.annotations.OnDeleteAction` (`action =
   OnDeleteAction.CASCADE`; у Hibernate-аннотации нет `value()`).
   Семантика дизайна (FK `ON DELETE CASCADE`) подтверждена smoke:
   `REFERENTIAL_CONSTRAINTS.DELETE_RULE = CASCADE`. → Q-DEV-01 (round-02,
   неблокирующий, recommendation A).
2. `Task.fromDto`/отсоединённая ссылка `Task` в `TaskState.fromDto` —
   реализованы через служебный пакетно-приватный конструктор
   `Task(UUID, ...)` (референс `activity-analizer` использует no-arg +
   setters; в process-model сущности без setters — аналогично «явный, без
   рефлексии»); в `TaskState.fromDto` — no-arg + построчное заполнение
   (как в референсе). Зафиксировано в changes.md.
3. Точная схема (типы колонок) сгенерирована Hibernate: `Instant` →
   `TIMESTAMP(6) WITH TIME ZONE`, enum → `ENUM` H2, `UUID` → `UUID` —
   в пределах оговорки design §6.1 «точный DDL — за Hibernate»; имена
   колонок и ограничения — как зафиксировано.
4. `TaskServiceTest` обновлён в рабочем цикле T-08..T-10 (гейт T-10
   требует компиляции тестовых источников); полный набор сценариев §14.1 —
   см. выше (T-11).

## Известные ограничения / риски

- `assignee` в логи не выводится (NFR/§11); в телах API и БД — как задано.
- Параллельные `changeState` одной задачи: `UNIQUE (task_id, seq)` →
  `DataIntegrityViolationException` → 500 + ERROR-лог (ограничение scope,
  ADR-006, §6.3/§17; retry/оптимистичная блокировка — вне scope).
- `ddl-auto=update` — только добавляющий режим (ADR-007): удаление/смена
  типов колонок не поддерживается; дреф схемы на старте не обнаруживается.
- Точность дробной части дат в JSON: наносекунды до записи в БД,
  микросекунды после (следствие `TIMESTAMP(6)`, ADR-003).
- Неблокирующий вопрос менеджеру: Q-DEV-01 (round-02).
