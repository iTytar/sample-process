# Test report: TASK-002, 03-testing, round-02

- Роль: tester
- Дата: 2026-12-01
- Основание: design.md **ревизия 2** (DEC-016, согласована), review.md —
  `APPROVED` (round-02), requirements.md AC-01..AC-06.
- План: `test-plan.md` (матрица AC → тесты).

## Вердикт: **PASS**

Все AC-01..AC-06 подтверждены интеграционными тестами и сборкой.
Открытых дефектов `blocker`/`major` (и `minor`) нет.

## Окружение

| Параметр | Значение |
|---|---|
| ОС | Astra Linux (linux) |
| JDK | Java 25.0.3 LTS (цель сборки — 21) |
| Maven | 3.9.16 (Maven Wrapper 3.3.4, `./mvnw`) |
| Spring Boot / Framework | 4.2.0 / Spring Framework 7.1.0, MVC (Tomcat) |
| H2 | 2.5.252 (файловая, в `@TempDir` у IT; in-memory отсутствует) |
| JUnit | 6.1.3 (JUnit Jupiter), AssertJ 3.27.7 |
| Клиент HTTP в IT | JDK `java.net.http.HttpClient` (факт — см. «Отклонения») |

## Прогнанные команды (из корня репозитория)

1. `./mvnw -B -pl process-model verify`
2. `./mvnw -B verify` (финальная, AC-06)

## Результаты

### 1. `./mvnw -B -pl process-model verify` — BUILD SUCCESS

- unit (surefire): **27 тестов** — 0 failures, 0 errors
  (`TaskServiceTest` 15, `TaskDtoTest` 6, `TaskStateDtoTest` 5, `ModuleInfoTest` 1);
- интеграционные (failsafe): **22 теста** — 0 failures, 0 errors
  (`TaskApiIT` 21, `PersistenceIT` 1).

Фрагмент вывода:

```text
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0 -- in net.tyt.process.model.PersistenceIT
[INFO] Tests run: 21, Failures: 0, Errors: 0, Skipped: 0 -- in net.tyt.process.model.TaskApiIT
[INFO] Results:
[INFO] Tests run: 22, Failures: 0, Errors: 0, Skipped: 0
[INFO] --- failsafe:3.6.1:verify (default) @ process-model ---
[INFO] BUILD SUCCESS
```

Доказательство файлового H2 в `@TempDir` (лог того же запуска):

```text
HikariPool-3 - Added connection conn13: url=jdbc:h2:file:/tmp/junit-10389520917196539472/it/tasks user=SA
Database JDBC URL [jdbc:h2:file:/tmp/junit-10389520917196539472/it/tasks]
```

### 2. `./mvnw -B verify` (из корня, AC-06) — BUILD SUCCESS

```text
[INFO] Tests run: 27, Failures: 0, Errors: 0, Skipped: 0   (process-model, surefire)
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0 -- in net.tyt.process.model.PersistenceIT
[INFO] Tests run: 21, Failures: 0, Errors: 0, Skipped: 0 -- in net.tyt.process.model.TaskApiIT
[INFO] Tests run: 22, Failures: 0, Errors: 0, Skipped: 0   (process-model, failsafe)
[INFO] Reactor Summary for process-parent 0.0.1-SNAPSHOT:
[INFO] process-parent ..................................... SUCCESS
[INFO] process-ui ......................................... SUCCESS
[INFO] process-gateway .................................... SUCCESS   (1 unit + 2 IT TASK-001)
[INFO] process-model ...................................... SUCCESS
[INFO] process-engine ..................................... SUCCESS
[INFO] BUILD SUCCESS
[INFO] Total time:  38.328 s
```

Доказательство двух независимых запусков на одном файловом H2 (AC-05,
лог корневой сборки — оба пула подключаются к одному и тому же файлу):

```text
HikariPool-1 - Added connection conn0:  url=jdbc:h2:file:/tmp/junit-16184330954636052292/it/persist user=SA
HikariPool-2 - Added connection conn10: url=jdbc:h2:file:/tmp/junit-16184330954636052292/it/persist user=SA
```

## Матрица покрытия критериев

| AC | Подтверждение | Результат |
|---|---|---|
| AC-01 | `TaskApiIT`: 201 + `Location` + сохранение name/urgency/assignee + `createdAt ≈ now`; игнор `id`/`createdAt` из тела; 400: пустое name (`fields`), отсутствующая urgency (`fields`), `urgency="SUPER"`, name 256 символов (`fields`); 400: некорректный UUID в пути (GET и PUT) | ✅ подтверждено (9 тестов) |
| AC-02 | `TaskApiIT.historyAfterCreateContainsExactlyOneInitialStateRecord`: ровно 1 запись, `state="СОЗДАНА"`, `seq=1`, `taskId`=id задачи, `id` — UUID, `startedAt ≈ now` | ✅ подтверждено |
| AC-03 | `TaskApiIT`: PUT → 200, `seq=2`; история 2 записи в порядке `seq` ASC («СОЗДАНА» → «В РАБОТЕ»), `startedAt` не убывает; повтор того же состояния → 3-я запись (без дедупликации); повторное чтение истории стабильно | ✅ подтверждено (3 теста) |
| AC-04 | `TaskApiIT.currentStateIsLastHistoryRecord`: GET `/state` (seq=3, «ГОТОВО») равен последней записи истории по всем полям; у новой задачи — «СОЗДАНА», `seq=1` | ✅ подтверждено (2 теста) |
| AC-05 | `PersistenceIT.dataCreatedInFirstRunVisibleAfterSecondRunOnSameFileH2`: два независимых запуска приложения (`SpringApplication.run`, случайные порты) на `jdbc:h2:file:<tmpdir>/it/persist;DB_CLOSE_DELAY=-1`; после закрытия первого контекста файл `persist.mv.db` существует на диске, во втором запуске задача видна (200, все поля), история (seq 1/2, «СОЗДАНА»/«В РАБОТЕ») и текущее состояние (seq=2) сохранены | ✅ подтверждено |
| AC-06 | `./mvnw -B verify` из корня — `BUILD SUCCESS` (5 модулей, unit+IT) | ✅ подтверждено |
| доп. (по заданию) | 404-кейсы task/history/state/PUT (единый формат `ApiError`, message «Задача не найдена: {id}», без `fields`); PUT с системными полями в теле (`id`/`taskId`/`startedAt`/`seq=99` игнорируются → `seq=2`, `taskId` из пути, `startedAt ≈ now`); защитный тест `usesOnlyFileH2InTempDir` (URL — `jdbc:h2:file:` в `@TempDir`, не in-memory, не `./data/h2/tasks`) | ✅ подтверждено (7 тестов) |

Итого: **22 интеграционных теста, 0 провалов**; `./data/h2/tasks` приложения
не затрагивалось (mtime файлов — 12:57–12:58, до запусков IT 13:13–13:22).

## Список прогнанных IT-тестов (22)

`TaskApiIT` (21): usesOnlyFileH2InTempDir; createTaskReturns201WithLocationAndSystemFields;
createTaskIgnoresIdAndCreatedAtFromBody; createTaskWithBlankNameReturns400WithFieldError;
createTaskWithMissingUrgencyReturns400WithFieldError; createTaskWithInvalidUrgencyReturns400;
createTaskWithTooLongNameReturns400WithFieldError; getTaskWithMalformedUuidReturns400;
putStateWithMalformedUuidReturns400; historyAfterCreateContainsExactlyOneInitialStateRecord;
changeStateReturnsNewRecordWithNextSeqAndGrowsHistory; changeStateWithSameStateAddsAnotherRecordWithoutDeduplication;
historyReadIsStableBetweenCalls; currentStateIsLastHistoryRecord; currentStateOfNewTaskIsInitialCreatedRecord;
getTaskForUnknownIdReturns404; getHistoryForUnknownIdReturns404; getStateForUnknownIdReturns404;
putStateForUnknownIdReturns404; putStateIgnoresSystemFieldsFromBody; putStateWithBlankStateReturns400WithFieldError.

`PersistenceIT` (1): dataCreatedInFirstRunVisibleAfterSecondRunOnSameFileH2.

Конфликт `UNIQUE (task_id, seq)` (500) намеренно не воспроизведён —
ограничение scope (design §6.3/§17, задание: тестировать не обязательно).

## Дефекты

Нет (см. `defects.md`).

## Вопросы менеджеру

Нет (см. `questions-to-manager.md`; информационные замечания — там же).

## Отклонения и факты (не блокируют)

1. **Клиент IT — JDK `HttpClient`, а не `TestRestTemplate`.** В Spring Boot
   4.2.0 `TestRestTemplate`/`@AutoConfigureTestRestTemplate` удалены из
   `spring-boot-test` (проверено составом jar 4.2.0), `WebTestClient`
   недоступен (MVC-модуль без webflux), `@AutoConfigureMockMvc` отсутствует
   в `spring-boot-test-autoconfigure` 4.2.0 (тест-автоконфигурация web
   вынесена в отдельный модуль `spring-boot-webmvc-test`, которого нет в
   зависимостях; добавление в `pom.xml` — вне зоны тестировщика). Механизм
   `RANDOM_PORT` + реальный HTTP (Tomcat, 127.0.0.1) реализован через JDK
   `HttpClient` — в пределах design §14.2 («MOCK или RANDOM_PORT — на
   усмотрение тестировщика; клиент — на усмотрение тестировщика»).
2. **WARN-лог при невалидном enum** (`Нечитаемое тело запроса: JSON parse
   error: Cannot deserialize ... Urgency ... "SUPER"`) — это известное
   замечание ревью NB-03 (риск PII в логе, код round-01, вынесено в
   отдельную задачу); новым дефектом не квалифицировано.
3. **Остаточный отчёт `TaskMapperTest`** в `process-model/target/surefire-reports/`
   (от 12:51, до раунда тестирования) — артефакт `target/` предыдущей
   сборки round-02; исходника теста нет (удалён в round-02), на текущую
   сборку не влияет (удалится при `mvn clean`).
