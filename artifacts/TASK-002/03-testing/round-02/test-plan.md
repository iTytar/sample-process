# Test plan: TASK-002, 03-testing, round-02

- Роль: tester
- Дата: 2026-12-01
- Входы: `00-intake/requirements.md` (AC-01..AC-06), `00-intake/decisions.md`
  (DEC-005, DEC-007, DEC-014, DEC-016, DEC-017), `01-architecture/design.md`
  (ревизия 2: §5/§6/§7/§14.2), `01-architecture/review.md` (APPROVED),
  `02-development/round-02/changes.md`, код `process-model/**`.

## Окружение и механика

- Java 25 (JDK, цель сборки 21), Maven Wrapper 3.9.16, Spring Boot 4.2.0, MVC (Tomcat).
- IT-тесты: `*IT.java`, запуск — maven-failsafe (настроен в корневом `pom.xml`,
  проверки `integration-test` + `verify`; surefire `*IT` исключает).
- `TaskApiIT` — `@SpringBootTest(webEnvironment = RANDOM_PORT)` +
  `TestRestTemplate` (реальный HTTP, по §14.2 «MOCK или RANDOM_PORT — на
  усмотрение тестировщика»; выбран RANDOM_PORT: проверяется Tomcat, Location,
  кодировка заголовков).
- Файловый H2 в `@TempDir` (DEC-007, NFR-03): `@DynamicPropertySource`
  переопределяет `spring.datasource.url` на
  `jdbc:h2:file:<tmpdir>/it/tasks;DB_CLOSE_DELAY=-1` — не in-memory, не
  `./data/h2/tasks` приложения; есть защитный тест `usesOnlyFileH2InTempDir`.
- `PersistenceIT` — AC-05 по §14.2: два независимых запуска приложения
  (`SpringApplication.run` дважды, `server.port=0`) на одном файловом H2
  `jdbc:h2:file:<tmpdir>/it/persist;DB_CLOSE_DELAY=-1`; между запусками
  контекст первого полностью закрывается; дополнительно проверяется, что файл
  `persist.mv.db` реально создан на диске (файловая БД, не in-memory).
- Тесты не зависят от порядка (каждый — новая задача/UUID), сеть не
  используются (только `127.0.0.1`/встроенный Tomcat), `./data/h2/tasks`
  приложения не затрагиваются.
- Даты проверяются парсингом/сравнением `Instant` (ADR-003), а не строкой;
  допуск сравнения «≈ now» — 10 с (по §14.2), сравнение значений после
  round-trip через БД — 1 с (ТЗ H2 хранит ≤ микросекунд).
- Конфликт `UNIQUE (task_id, seq)` (500) намеренно НЕ воспроизводится —
  ограничение scope, зафиксировано в design §6.3/§17 (задание: тестировать
  не обязательно).

## Матрица: AC → тесты

| AC | Тест (класс `net.tyt.process.model`) | Тип | Что проверяем |
|---|---|---|---|
| AC-01 | `TaskApiIT.createTaskReturns201WithLocationAndSystemFields` | integration (REST) | POST → 201; `Location: /api/v1/tasks/{id}` совпадает с id в теле; name/urgency/assignee сохраняются (GET подтверждает); `createdAt` ≠ null и ≈ now (≤10 с), присвоен системой |
| AC-01 | `TaskApiIT.createTaskIgnoresIdAndCreatedAtFromBody` | integration | системные поля из тела (`id`, `createdAt=2020`) игнорируются: id ≠ из тела, createdAt ≈ now |
| AC-01 | `TaskApiIT.createTaskWithBlankNameReturns400WithFieldError` | integration | пустое (пробельное) name → 400, `fields` содержит `name` |
| AC-01 | `TaskApiIT.createTaskWithMissingUrgencyReturns400WithFieldError` | integration | urgency отсутствует → 400, `fields` содержит `urgency` |
| AC-01 | `TaskApiIT.createTaskWithInvalidUrgencyReturns400` | integration | `urgency="SUPER"` → 400 (невалидное enum-значение), `fields` отсутствует |
| AC-01 | `TaskApiIT.createTaskWithTooLongNameReturns400WithFieldError` | integration | name 256 символов (>255) → 400, `fields` содержит `name` (граница) |
| AC-01 | `TaskApiIT.getTaskWithMalformedUuidReturns400`, `TaskApiIT.putStateWithMalformedUuidReturns400` | integration | некорректный UUID в пути → 400 «Некорректный идентификатор задачи» |
| AC-02 | `TaskApiIT.historyAfterCreateContainsExactlyOneInitialStateRecord` | integration | после создания GET history → ровно 1 запись: `state="СОЗДАНА"` (DEC-005), `seq=1`, `taskId`=id задачи, `id` — UUID, `startedAt` ≈ now |
| AC-03 | `TaskApiIT.changeStateReturnsNewRecordWithNextSeqAndGrowsHistory` | integration | PUT state → 200, новая запись `seq=2`; история выросла до 2 записей, порядок `seq` ASC (1,2), состояния «СОЗДАНА»→«В РАБОТЕ», `startedAt` не убывает |
| AC-03 | `TaskApiIT.changeStateWithSameStateAddsAnotherRecordWithoutDeduplication` | integration | повтор того же состояния → ещё одна запись (`seq=3`), без дедупликации (DEC-005, §7.1) |
| AC-03 | `TaskApiIT.historyReadIsStableBetweenCalls` | integration | повторное чтение истории стабильно: два GET → одинаковые массивы |
| AC-04 | `TaskApiIT.currentStateIsLastHistoryRecord` | integration | GET /state = 200 и равен **последней** записи GET /history (id, state, startedAt, seq, taskId) |
| AC-04 | `TaskApiIT.currentStateOfNewTaskIsInitialCreatedRecord` | integration | у новой задачи текущее состояние = начальная «СОЗДАНА», `seq=1` |
| AC-05 | `PersistenceIT.dataCreatedInFirstRunVisibleAfterSecondRunOnSameFileH2` | integration (2 запуска) | задача, созданная в первом запуске на файловом H2 во `@TempDir`, видна во втором независимом запуске на том же файле: GET /{id} → 200 с теми же полями; история (2 записи, seq 1/2) и текущее состояние (seq=2) сохранены; файл `persist.mv.db` существует на диске; подтверждена идемпотентность `ddl-auto=update` (данные при втором старте не теряются) |
| AC-06 | команды `./mvnw -B -pl process-model verify` и `./mvnw -B verify` (из корня) | сборка | BUILD SUCCESS; failsafe запускает `*IT.java`; unit-тесты (surefire) остаются зелёными |
| + | `TaskApiIT.getTaskForUnknownIdReturns404`, `getHistoryForUnknownIdReturns404`, `getStateForUnknownIdReturns404`, `putStateForUnknownIdReturns404` | integration | 404-кейсы для всех эндпоинтов: единый формат `ApiError` §7.3, `message="Задача не найдена: {id}"`, `fields` отсутствует |
| + | `TaskApiIT.putStateIgnoresSystemFieldsFromBody` | integration | PUT с `id`/`taskId`/`startedAt`/`seq=99` в теле → игнорируются: `seq=2` (max+1), `taskId` из пути, `id`/`startedAt` системные |
| + | `TaskApiIT.putStateWithBlankStateReturns400WithFieldError` | integration | пустое `state` в PUT → 400, `fields` содержит `state` (граница @NotBlank) |
| + | `TaskApiIT.usesOnlyFileH2InTempDir` | integration (защитный) | активный `spring.datasource.url` — `jdbc:h2:file:` в `@TempDir`, не in-memory, не `./data/h2/tasks` (DEC-007) |

## Критерий PASS

Все AC-01..AC-06 подтверждены тестами/сборкой; нет открытых дефектов
`blocker`/`major`; `./mvnw -B verify` из корня — `BUILD SUCCESS`.
