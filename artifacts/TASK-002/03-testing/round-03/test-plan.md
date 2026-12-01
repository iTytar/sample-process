# Test plan: TASK-002, 03-testing, round-03 (РЕГРЕССИЯ)

- Роль: tester
- Дата: 2026-12-01
- Основание: **DELIVERY_REWORK** (DEC-019 — замечания пользователя к
  DELIVERY round-02, итерация сдачи 1/3); `design.md` **ревизия 3**,
  `01-architecture/review.md` (round-03, `APPROVED`).
- Входы: `00-intake/requirements.md` (AC-01..AC-06),
  `00-intake/decisions.md` (DEC-019, DEC-017, DEC-005, DEC-007),
  `01-architecture/design.md` (ревизия 3), `01-architecture/review.md`
  (round-03), `02-development/round-03/{changes,self-check,step}.md|json`,
  `03-testing/round-02/{test-plan,test-report,step}.md|json`, код
  `process-model/src/**`.

## Цель раунда

**Регрессия** после доработок round-03 по DEC-019: подтвердить, что
AC-01..AC-06 по-прежнему закрыты, и что изменения round-03 (упразднение
пакета `config`, перенос `TaskProperties` в корневой пакет, `@Bean Clock`
в `ModelApplication`, удаление `ModuleInfo`/`ModuleInfoTest`, удаление
неиспользуемого конструктора `Task` и `.gitkeep`) ничего не сломали.

По ревью (round-03) поведение API и схема БД не менялись — проверка
проводится **без правок** интеграционных тестов round-02 (зона
тестировщика, `*IT.java` и `src/test/resources/it/**` сохраняются как были).

## Окружение

| Параметр | Значение |
|---|---|
| ОС | Astra Linux (linux) |
| JDK | Java 25.0.3 LTS (цель сборки — 21) |
| Maven | 3.9.16 (Maven Wrapper) |
| Spring Boot / Framework | 4.2.0 / Spring Framework 7.1.0, MVC (Tomcat) |
| H2 | 2.5.252 (файловая, в `@TempDir` у IT) |
| JUnit | JUnit Jupiter 6.1.3, AssertJ 3.27.7 |
| Клиент HTTP в IT | JDK `java.net.http.HttpClient` (наследие round-02) |

## Команды

1. `./mvnw -B -pl process-model clean verify` — модуль, `clean` (NB-01
   round-03: устаревшие отчёты в `target/`).
2. `./mvnw -B clean verify` — из корня (AC-06), `clean` (NB-01 round-03).

Причина повторного `clean verify` (а не `verify`): NB-01 ревью round-03 —
в `process-model/target/surefire-reports/` остались устаревшие отчёты
`TaskMapperTest`/`ModuleInfoTest` от прошлых раундов; `clean` их удаляет
и даёт достоверный результат по фактически скомпилированным тестам.

## Матрица: AC → подтверждение (регрессия)

| AC | Тест round-02 | Тип | Что проверяем (не изменилось) |
|---|---|---|---|
| AC-01 | `TaskApiIT` (createTask*.и т.д.) | integration (REST) | POST → 201 + `Location` + системные поля; игнор `id`/`createdAt` из тела; 400: пустое name, отсутствующая urgency, `urgency="SUPER"`, name>255, некорректный UUID |
| AC-02 | `TaskApiIT.historyAfterCreateContainsExactlyOneInitialStateRecord` | integration | ровно 1 запись «СОЗДАНА», `seq=1`, `taskId`, `id` UUID, `startedAt ≈ now` |
| AC-03 | `TaskApiIT` (changeState*, historyReadIsStable) | integration | PUT → `seq=2`; история 2 записи `seq` ASC; повтор состояния — без дедупликации; стабильное чтение |
| AC-04 | `TaskApiIT` (currentState*) | integration | `GET /state` = последняя запись истории по всем полям; у новой — «СОЗДАНА», `seq=1` |
| AC-05 | `PersistenceIT.dataCreatedInFirstRunVisibleAfterSecondRunOnSameFileH2` | integration (2 запуска) | два независимых запуска на файловом H2 в `@TempDir`; данные/история видны после повторного запуска; файл БД на диске; идемпотентность `ddl-auto=update` |
| AC-06 | `./mvnw -B clean verify` из корня | сборка | `BUILD SUCCESS`; surefire/failsafe; unit-тесты зелёные |
| регресс | `TaskApiIT` (404-кейсы, `putStateIgnoresSystemFieldsFromBody`, `putStateWithBlankStateReturns400WithFieldError`, `usesOnlyFileH2InTempDir`) | integration | 404 для всех эндпоинтов (`ApiError` §7.3); игнор системных полей PUT; валидация `state`; защита окружения |

## Требование к коду: ссылки на удалённые классы

Дополнительно по DEC-019 проверяются (без правок IT, они уже не содержат
ссылок):

- в `src/**` **нет** ссылок на `net.tyt.process.model.config.*`,
  `ModuleInfo`, `ClockConfiguration` (допускается упоминание `config`/`@code`/
  в Javadoc как история);
- `config/` пакет отсутствует в `src/main`;
- `ModelApplication` — `@Bean Clock`, `@EnableConfigurationProperties(TaskProperties.class)`.

## Критерий PASS

Все AC-01..AC-06 подтверждены повторным прогоном; нет открытых дефектов
`blocker`/`major`; `./mvnw -B clean verify` из корня — `BUILD SUCCESS`.
Изменения round-03 не сломали поведение API и схему БД.
