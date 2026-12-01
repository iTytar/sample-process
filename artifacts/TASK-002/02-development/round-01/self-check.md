# Self-check: TASK-002, 02-development, round-01

- Роль: developer
- Дата: 2026-12-01
- Охват: T-01..T-06 завершены.
- Среда: JDK 25.0.3 (компиляция с `--release 21`), Apache Maven 3.9.16
  (Maven Wrapper, команды — только `./mvnw` из корня, NFR-05),
  Spring Boot 4.2.0, Spring Framework 7.1.0, Hibernate 7.4.15.Final,
  H2 2.5.252, Flyway 12.11.0, Jackson 3.1.8 (jackson-annotations 2.21).

## Команды и результаты (все — из корня проекта, NFR-05)

### 1. T-01: превращение в Boot-приложение

```bash
$ ./mvnw -B -pl process-model verify
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0   (ModuleInfoTest)
[INFO] --- spring-boot:4.2.0:repackage (repackage) @ process-model ---
[INFO] Replacing main artifact .../process-model-0.0.1-SNAPSHOT.jar with repackaged archive, adding nested dependencies in BOOT-INF/.
[INFO] BUILD SUCCESS
```

Критерии T-01: BUILD SUCCESS ✅; исполняемый boot-jar `process-model-0.0.1-SNAPSHOT.jar`
(+ `*.jar.original`) ✅; в `application.yml` нет in-memory H2, секретов и
`@Value` ✅.

Замечание (Q-DEV-01): первая попытка сборки с `flyway-database-h2:12.11.0`
завершилась BUILD FAILURE — артефакт не существует в Maven Central
(`Could not find artifact org.flywaydb:flyway-database-h2:jar:12.11.0`).
Удалён (H2 уже в `flyway-core` 12.11.0), повторная сборка — SUCCESS.

### 2. T-02: доменная модель + репозитории + миграция

```bash
$ ./mvnw -B -pl process-model verify
[INFO] BUILD SUCCESS
```

Критерии T-02: BUILD SUCCESS ✅; `V1__init.sql` дословно по design.md §6.1
(колонки, FK `ON DELETE CASCADE`, индекс `(task_id, id)`) ✅.

### 3. T-03: TaskService + DTO + маппер + исключения

```bash
$ ./mvnw -B -pl process-model verify
[INFO] BUILD SUCCESS
```

Критерии T-03: BUILD SUCCESS ✅; инвариант «задача + начальная запись
одной транзакцией» — реализован в `createTask` (`@Transactional`, write),
покрыт unit-тестом (T-05).

### 4. T-04: REST API

```bash
$ ./mvnw -B -pl process-model verify
[INFO] BUILD SUCCESS
```

Критерии T-04: BUILD SUCCESS ✅; DI только через конструктор ✅;
бизнес-логики в контроллере нет ✅; `System.out.println`/закомментированный
код отсутствуют ✅.

### 5. T-05: unit-тесты

```bash
$ ./mvnw -B -pl process-model verify
[INFO] Tests run: 6,  Failures: 0, Errors: 0, Skipped: 0 -- in net.tyt.process.model.mapper.TaskMapperTest
[INFO] Tests run: 12, Failures: 0, Errors: 0, Skipped: 0 -- in net.tyt.process.model.service.TaskServiceTest
[INFO] Tests run: 1,  Failures: 0, Errors: 0, Skipped: 0 -- in net.tyt.process.model.ModuleInfoTest
[INFO] Tests run: 19, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

Критерии T-05: все unit-тесты зелёные ✅; все 5 публичных методов
`TaskService` покрыты ✅; Spring-контекст не поднимается, `./data/h2` не
создаётся, сеть не используется ✅; `ModuleInfoTest` без изменений ✅.

### 6. T-06: финальная проверка

#### 6.0 Корневая сборка

```bash
$ ./mvnw -B verify
[INFO] Reactor: process-parent, process-ui, process-gateway, process-model, process-engine
[INFO] process-ui      : Tests run: 2   (unit)
[INFO] process-gateway : Tests run: 1   (unit) + 2 (failsafe IT — GatewayWebIT)
[INFO] process-model   : Tests run: 19  (unit; failsafe — «No tests to run»)
[INFO] process-engine  : Tests run: 1   (unit)
[INFO] BUILD SUCCESS
```

#### 6.1 Smoke-запуск (первая попытка — НЕУСПЕШНАЯ, зафиксирована)

```bash
$ ./mvnw -B -pl process-model spring-boot:run
...
ERROR ... SchemaManagementException: Schema validation: missing table [task]
[ERROR] Failed to execute goal org.springframework.boot:spring-boot-maven-plugin:4.2.0:run
```

Причина: в Boot 4.x Flyway-автоконфигурация вынесена в отдельный модуль
`spring-boot-flyway`; `flyway-core` в classpath (как предполагал design.md
§6.1 по модели Boot 3.x) автоконфигурацию **не** включает — миграции не
выполнялись, Hibernate `validate` падал на отсутствии таблицы. См. Q-DEV-02.
Фикс: добавлен `spring-boot-starter-flyway` (BOM). Каталог `process-model/data`
с артефактами неудачного запуска удалён до повторного запуска.

#### 6.2 Smoke-запуск (после фикса — `spring-boot-starter-flyway` + бин `Clock`)

Команда (из корня; working directory приложения — basedir модуля,
по умолчанию у `spring-boot:run`, поэтому `./data/h2` создан в
`process-model/`):

```bash
$ ./mvnw -B -pl process-model spring-boot:run
2026-12-01T11:23:22.038 INFO o.f.core.internal.command.DbMigrate : Migrating schema "PUBLIC" to version "1 - init"
2026-12-01T11:23:22.047 INFO o.f.core.internal.command.DbMigrate : Successfully applied 1 migration to schema "PUBLIC", now at version v1 (execution time 00:00.005s)
2026-12-01T11:23:22.998 INFO o.s.boot.tomcat.TomcatWebServer    : Tomcat started on port 8081 (http) with context path '/'
2026-12-01T11:23:23.002 INFO net.tyt.process.model.ModelApplication : Started ModelApplication in 2.085 seconds
```

Ключевые наблюдения:

- **`ddl-auto: validate` пройден** — `Initialized JPA EntityManagerFactory
  for persistence unit 'default'`, ошибок `SchemaManagementException` нет:
  маппинг `Instant ↔ TIMESTAMP(6)` в Hibernate 7.4.15.Final корректен,
  **fallback `ddl-auto: none` из design.md §17 не потребовался**.
- Каталог `./data/h2` создан H2 2.5.252 автоматически (риск §17
  не подтвердился; `@Configuration`-бин для создания каталога не добавлялся).
- Даты в ответах — ISO-8601 UTC c `Z` (контракт §7.1). Точность дробной
  части: до записи в БД — наносекунды (`...T04:23:50.188436282Z` в теле
  POST), после roundtrip `TIMESTAMP(6)` — микросекунды
  (`...T04:23:50.188436Z`) — следствие схемы (ADR-003), на парсинг в
  `Instant` не влияет.

Запросы (все с localhost:8081):

| # | Запрос | Ожидаемо | Факт |
|---|---|---|---|
| 1 | `POST /api/v1/tasks` `{"name":"Мигрировать сервис","urgency":"HIGH","assignee":"ivan.petrov"}` | 201 + `Location: /api/v1/tasks/{id}` + `TaskResponse` | `HTTP/1.1 201`, `Location: /api/v1/tasks/3e20727b-...`, `{"id":"3e20727b-...","name":"Мигрировать сервис","urgency":"HIGH","assignee":"ivan.petrov","createdAt":"2026-12-01T04:23:50.188436282Z"}` ✅ |
| 2 | `GET /api/v1/tasks/{id}` | 200, `TaskResponse` | 200, `createdAt:"2026-12-01T04:23:50.188436Z"` ✅ |
| 3 | `GET /api/v1/tasks/{id}/history` | 200, ровно 1 запись «СОЗДАНА» | 200, `{"taskId":"...","states":[{"state":"СОЗДАНА","startedAt":"2026-12-01T04:23:50.188436Z"}]}` ✅ |
| 4 | `GET /api/v1/tasks/{id}/state` | 200, текущее состояние | 200, `{"state":"СОЗДАНА","startedAt":"2026-12-01T04:23:50.188436Z"}` ✅ |
| 5 | `PUT /api/v1/tasks/{id}/state` `{"state":"В РАБОТЕ"}` | 200, новое текущее состояние | 200, `{"state":"В РАБОТЕ","startedAt":"2026-12-01T04:23:50.453974539Z"}` ✅ |
| 6 | `GET /api/v1/tasks/{id}/history` (повторно) | 2 записи в хронологическом порядке | 200, `[СОЗДАНА 04:23:50.188436Z, В РАБОТЕ 04:23:50.453975Z]` — не убывает ✅ |
| 7 | `GET /api/v1/tasks/not-a-uuid` | 400, единый формат | 400, `{"timestamp":...,"status":400,"error":"Bad Request","message":"Некорректный идентификатор задачи"}` ✅ |
| 8 | `GET /api/v1/tasks/00000000-0000-0000-0000-000000000000` | 404, единый формат | 404, `{"timestamp":...,"status":404,"error":"Not Found","message":"Задача не найдена: 00000000-..."}` ✅ |
| 9 | `POST /api/v1/tasks` `{"name":"","urgency":"LOW"}` | 400 с `fields` | 400, `{"...","message":"Ошибка валидации","fields":[{"field":"name","message":"не может быть пустым"}]}` ✅ |
| 10 | `POST /api/v1/tasks` `{"name":"x","urgency":"SUPER"}` | 400 | 400, `{"...","status":400,"error":"Bad Request","message":"Тело запроса некорректно"}` ✅ |
| 11 | `GET /actuator/health` / `GET /actuator/info` | 200, экспозиция health/info (DEC-010) | health: `{"groups":["liveness","readiness"],"status":"UP"}` (включая check БД); info: `200 {}` ✅ |

После остановки: `process-model/data/h2/tasks.mv.db` (36 КБ) остался на
диске — персистентность файлового H2 подтверждена визуально (IT AC-05 —
за тестировщика). Приложение остановлено (`pkill`), процесса
`ModelApplication` не осталось.

### 7. Git

`git status --short`: изменения только в `process-model/**` и
`artifacts/TASK-002/02-development/`; строк `data/` и `target/` — нет
(проверено: `git check-ignore -v process-model/data/h2/tasks.mv.db` →
`.gitignore:6:data/`). Коммиты — за менеджером.

## Покрытие unit-тестами (process-model)

| Метод `TaskService` | Покрытие |
|---|---|
| `createTask` | 2 теста: система createdAt + одна начальная запись `СОЗДАНА` (AC-01/AC-02); `initialState` из `TaskProperties` |
| `getTask` | 2 теста: found → DTO (assignee null); not found → `TaskNotFoundException` (404) |
| `getHistory` | 2 теста: порядок записей (AC-03); not found → 404 |
| `getCurrentState` | 3 теста: последняя запись (AC-04); not found → 404; пустая история → `IllegalStateException` (500) |
| `changeState` | 3 теста: not found → 404; добавление записи с `startedAt=now`; повтор состояния — без дедупликации |
| `TaskMapper` (6 тестов) | `Task→TaskResponse` (включая `assignee=null`), `DTO→Task` (id/createdAt — система, уникальные id), `TaskStateHistory→entry/state` |

Итого: 19 unit-тестов `process-model` (12 + 6 + `ModuleInfoTest`),
все зелёные; Spring-контекст не поднимается, `./data/h2` не создаётся,
сеть не используется.

## Известные ограничения / риски

- `assignee` в логи не выводится (NFR/§11); в телах API и БД — как задано.
- Параллельные `changeState` одной задачи — append-only, «текущее» по
  §5.3 (ограничение scope, design.md §6.3).
- Точность дробной части дат в JSON: наносекунды до записи в БД,
  микросекунды после (см. 6.2) — следствие `TIMESTAMP(6)`, ADR-003.
- Открытые вопросы для менеджера: Q-DEV-01, Q-DEV-02 (не блокирующие,
  `questions-to-manager.md`).

