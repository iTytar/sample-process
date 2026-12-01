# Test report: TASK-002, 03-testing, round-03 (РЕГРЕССИЯ)

- Роль: tester
- Дата: 2026-12-01
- Основание: **DELIVERY_REWORK** (DEC-019); `design.md` **ревизия 3**,
  `01-architecture/review.md` (round-03, `APPROVED`), requirements.md
  AC-01..AC-06, `03-testing/round-02/{test-plan,test-report,step}.md|json`.
- План: `test-plan.md` (round-03). **Правок в `*IT.java` и
  `src/test/resources/it/**` не вносилось** — проверка регрессионная, на
  существующих тестах round-02.

## Вердикт: **PASS**

Регрессионная проверка пройдена. Все AC-01..AC-06 подтверждены повторным
прогоном; изменения round-03 (DEC-019) ничего не сломали. Открытых
дефектов `blocker`/`major`/`minor` нет.

## Окружение

| Параметр | Значение |
|---|---|
| ОС | Astra Linux (linux) |
| JDK | Java 25.0.3 LTS (цель сборки — 21) |
| Maven | 3.9.16 (Maven Wrapper 3.3.4, `./mvnw`) |
| Spring Boot / Framework | 4.2.0 / Spring Framework 7.1.0, MVC (Tomcat) |
| H2 | 2.5.252 (файловая, в `@TempDir` у IT) |
| JUnit | JUnit Jupiter 6.1.3, AssertJ 3.27.7 |
| Клиент HTTP в IT | JDK `java.net.http.HttpClient` |
| surefire / failsafe | настроены в корневом `pom.xml` (проверено: `*IT` exclude / include) |

## Прогнанные команды (из корня репозитория)

1. `./mvnw -B -pl process-model clean verify`
2. `./mvnw -B clean verify` (финальная, AC-06)

## Результаты

### 1. `./mvnw -B -pl process-model clean verify` — BUILD SUCCESS

- unit (surefire): **26 тестов**, 0 failures, 0 errors
  (`TaskServiceTest` 15, `TaskDtoTest` 6, `TaskStateDtoTest` 5);
  `ModuleInfoTest` — **отсутствует** (удалён, DEC-019.2).
- интеграционные (failsafe): **22 теста**, 0 failures, 0 errors
  (`TaskApiIT` 21, `PersistenceIT` 1).

Фрагмент вывода:

```text
[INFO] Tests run: 15, Failures: 0, Errors: 0, Skipped: 0 -- in net.tyt.process.model.service.TaskServiceTest
[INFO] Tests run: 6, Failures: 0, Errors: 0, Skipped: 0 -- in net.tyt.process.model.domain.TaskDtoTest
[INFO] Tests run: 5, Failures: 0, Errors: 0, Skipped: 0 -- in net.tyt.process.model.domain.TaskStateDtoTest
[INFO] Tests run: 26, Failures: 0, Errors: 0, Skipped: 0
[INFO] Tests run: 21, Failures: 0, Errors: 0, Skipped: 0 -- in net.tyt.process.model.TaskApiIT
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0 -- in net.tyt.process.model.PersistenceIT
[INFO] Tests run: 22, Failures: 0, Errors: 0, Skipped: 0
[INFO] --- failsafe:3.6.1:verify (default) @ process-model ---
[INFO] BUILD SUCCESS
```

Доказательство файлового H2 в `@TempDir` (DEC-007, не in-memory, не
`./data/h2/tasks`):

```text
HikariPool-3 - Added connection conn14: url=jdbc:h2:file:/tmp/junit-15003642596106370165/it/tasks user=SA
Database JDBC URL [jdbc:h2:file:/tmp/junit-15003642596106370165/it/tasks]
```

### 2. `./mvnw -B clean verify` (из корня, AC-06) — BUILD SUCCESS

```text
[INFO] Tests run: 26, Failures: 0, Errors: 0, Skipped: 0   (process-model, surefire)
[INFO] Tests run: 22, Failures: 0, Errors: 0, Skipped: 0   (process-model, failsafe)
[INFO] Reactor Summary for process-parent 0.0.1-SNAPSHOT:
[INFO] process-parent ..................................... SUCCESS
[INFO] process-ui ......................................... SUCCESS
[INFO] process-gateway .................................... SUCCESS
[INFO] process-model ...................................... SUCCESS
[INFO] process-engine ..................................... SUCCESS
[INFO] BUILD SUCCESS
```

### NB-01 round-03 (устаревшие отчёты в `target/`)

Проверено после `clean`: в `process-model/target/surefire-reports/`
**только** актуальные отчёты (`TaskDtoTest`, `TaskStateDtoTest`,
`TaskServiceTest`); устаревших `TaskMapperTest`/`ModuleInfoTest` **нет**
(grep — 0 совпадений, файлы удалены `clean`). NB-01 ревью round-03
фактически закрыт.

### Соответствие DEC-019 (чтение кода + grep)

| Пункт DEC-019 | Проверка | Результат |
|---|---|---|
| DEC-019.1 | пакет `config/` отсутствует в `src/main` (glob — нет каталога/файлов); `TaskProperties` в корневом пакете `net.tyt.process.model` (`@ConfigurationProperties(prefix = "process-model")`, подгруппа `task.initialState`, дефолт «СОЗДАНА»); `@Bean Clock clock() → Clock.systemUTC()` в `ModelApplication`; `@EnableConfigurationProperties(TaskProperties.class)` на `ModelApplication` | ✅ выполнено |
| DEC-019.2 | `ModuleInfo.java`/`ModuleInfoTest.java` удалены; в `src/**` ссылок на `ModuleInfo` нет (grep — 0 совпадений; единственное упоминание `config` — Javadoc-история) | ✅ выполнено |
| DEC-019.3 | неиспользуемый конструктор `Task(String, Urgency, String)` удалён (остались 4-арг. публичный, `protected` no-arg, пакетно-видимый `Task(UUID,…)`); `.gitkeep` удалён | ✅ выполнено |

### Ссылки на удалённые классы в IT

`src/test/**` (`TaskApiIT`, `PersistenceIT`) ссылок на
`config`/`ModuleInfo`/`ClockConfiguration` **не содержат** — интеграционные
тесты round-02 совместимы с ревизией 3 (проверено grep + чтение).

## Матрица покрытия критериев (регрессия)

| AC | Подтверждение | Результат |
|---|---|---|
| AC-01 | `TaskApiIT` (повторный прогон): 201 + `Location` + сохранение name/urgency/assignee + `createdAt ≈ now`; игнор `id`/`createdAt` из тела; 400: пустое name (`fields`), отсутствующая urgency (`fields`), `urgency="SUPER"`, name 256 (`fields`); 400 некорректный UUID в пути | ✅ подтверждено (повтор, 9 тестов) |
| AC-02 | `historyAfterCreateContainsExactlyOneInitialStateRecord`: ровно 1 запись «СОЗДАНА», `seq=1`, `taskId`, `id` UUID, `startedAt ≈ now` | ✅ подтверждено |
| AC-03 | `changeStateReturnsNewRecordWithNextSeqAndGrowsHistory` (`seq=2`, история 2 записи `seq` ASC, `startedAt` не убывает), `changeStateWithSameStateAddsAnotherRecordWithoutDeduplication` (`seq=3`), `historyReadIsStableBetweenCalls` | ✅ подтверждено |
| AC-04 | `currentStateIsLastHistoryRecord` (GET `/state` = последняя запись истории по всем полям), `currentStateOfNewTaskIsInitialCreatedRecord` | ✅ подтверждено |
| AC-05 | `PersistenceIT.dataCreatedInFirstRunVisibleAfterSecondRunOnSameFileH2`: два независимых запуска на `jdbc:h2:file:<tmpdir>/it/persist`; файл `persist.mv.db` на диске; задача/история/текущее состояние сохранены; идемпотентность `ddl-auto=update` | ✅ подтверждено |
| AC-06 | `./mvnw -B clean verify` из корня — `BUILD SUCCESS` (5 модулей, 26 unit + 22 IT) | ✅ подтверждено |
| регресс | 404-кейсы task/history/state/PUT; `putStateIgnoresSystemFieldsFromBody`; `putStateWithBlankStateReturns400WithFieldError`; `usesOnlyFileH2InTempDir` | ✅ подтверждено |

**Итого: 6/6 AC подтверждены; 22 интеграционных теста (0 провалов) +
26 unit-тестов (0 провалов); изменения round-03 не сломали поведение API
и схему БД.**

## Дефекты

Нет (см. `defects.md`).

## Вопросы менеджеру

Нет (см. `questions-to-manager.md`).

## Неблокирующие наблюдения (не дефекты)

1. **WARN-лог при невалидном enum** в `GlobalExceptionHandler`
   (`Нечитаемое тело запроса: ... Cannot deserialize ... Urgency ... "SUPER"`).
   Это известное замечание ревью **NB-03** (риск PII в логе, код round-01,
   вынесено в отдельную задачу). К round-03 отношения не имеет, в задачу
   регрессии не входило, дефектом не квалифицировано.
2. **WebMockito-предупреждение** (`Mockito is currently self-attaching...`,
   `Dynamic loading of agents will be disallowed`) — предупреждение JVM при
   запуске unit-тестов, не связано с round-03, не влияет на результат
   («0 failures/errors»). Информационно.
