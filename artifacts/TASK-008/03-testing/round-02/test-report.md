# Тест-отчёт: TASK-008 — 03-testing, round-02 (DELIVERY_REWORK, DEC-008)

- Роль: tester
- Раунд: 02
- Причина цикла: `DELIVERY_REWORK` (замечание пользователя на сдаче, DEC-008)
- Вердикт: **FAIL**
- Дата: 2026-12-05
- База проверки: `00-intake/requirements.md` (AC-01..07, NFR-01..06), `00-intake/decisions.md`
  (DEC-008, DEC-005), `01-architecture/design.md` (§4, §5, §7, §11),
  `01-architecture/review.md` (round-01 APPROVED + round-02 APPROVED),
  `02-development/round-02/changes.md`, `02-frontend/round-02/changes.md`,
  `03-testing/round-01/test-report.md` (PASS 7/7 — база round-01).

## Окружение

- Java 25 (среда сборки; проект — Java 21-воркинг), Maven Wrapper (`./mvnw`),
  Spring Boot 4.2.0, Jackson 3 (`tools.jackson`), Camunda 7.24 (engine), Kafka 4.x
  embedded (`@EmbeddedKafka`), H2 (файловый во временном каталоге для model-IT).
- Инструменты тестировщика: JUnit 5 + AssertJ, JDK `HttpClient` (RANDOM_PORT),
  `@EmbeddedKafka`/`KafkaTestUtils`.

## Прогнанные команды

| Команда | Результат |
|---|---|
| `./mvnw -B verify` (корень) — лог `/tmp/opencode/task008-r02-verify.log` | **BUILD FAILURE** (EXIT=1) |
| `./mvnw -B -pl process-model test -Dtest=TaskApiIT#createTaskReturns201WithLocationAndSystemFields` (диагностика DEF-001) | `AssertionFailedError: expected: 201 but was: 400`; WARN `Cannot map 'null' into type 'boolean'` |

### Реактор (логика `./mvnw -B verify`)

| Модуль | Результат | Примечание |
|---|---|---|
| process-ui | SUCCESS | фронтенд-сборка в составе verify (NFR-01 часть) |
| process-gateway | SUCCESS | unit 1 + GatewayWebIT 2/2 |
| process-model | FAILURE | unit 46/46; IT 41 run → **25 failures** (DEF-001) |
| process-engine | SKIPPED | reactor fail-fast: `process-model` завершился FAILURE до `process-engine` |

> `process-engine` IT не запускались в этом прогоне из-за fail-fast. Они были
> зелёные в round-01 и не затронуты доработкой DEC-008 (движок в round-02 не
> изменялся) — будут перепроверены в следующем раунде после исправления DEF-001.

## Что сделано тестировщиком (зона `*IT.java`, `src/test/resources/it/**`, `03-testing/**`)

### 1. Новые IT на признак `launchable` (DEC-008) — `TaskApiIT`, `TaskListIT`

Добавлено (только `*IT.java`, без правки main/unit/pom):
- `TaskApiIT.createTaskReturnsLaunchableTrueForInitialState` — POST без
  `launchable` → ожидалось **201** и `launchable=true`; **упал** (400) — DEF-001;
- `TaskApiIT.createTaskIgnoresLaunchableFromBody` — POST с `launchable:false` →
  201 и `launchable=true` (асимметрия DEC-008); результат подтверждает корректность
  игнорирования поля на входе, когда оно присутствует;
- `TaskApiIT.launchableReflectsCurrentStateAmongCreateGetAndStateChange` — СОЗДАНА →
  true, В РАБОТЕ → false, возврат в СОЗДАНА → true; **упал** (создание → 400);
- `TaskListIT.listEntriesCarryLaunchableByCurrentState` — в списке поле `launchable`
  присутствует и корректно по текущему состоянию; **упал** (создание → 400);
- `TaskListIT.listWithoutParamsReturnsDefaultPageOfTaskEntries` — добавлена проверка
  `task.hasNonNull("launchable")` в цикле строк; **упал** (создание → 400).

Все падения — следствие единого дефекта DEF-001 (см. `defects.md`), а не некорректности
новых проверок. Проверки корректны и фиксируют требуемое контракто-поведение.

### 2. Результаты IT на `launchable` и существующих контрактов

| Тест | Результат |
|---|---|
| `TaskApiIT` (24 теста, из них добавлено 3) | 15 failures — все из-за DEF-001 (создание → 400) |
| `TaskListIT` (13 тестов, из них добавлено 1) | 6 failures — из-за DEF-001 (создание → 400) |
| `TaskEventConsumerIT` (3, round-01, без правок) | 3 failures — из-за DEF-001 (создание задачи → 400) |
| `PersistenceIT` (1) | 1 failure — из-за DEF-001 (создание → 400) |

### 3. Немодифицированные IT (round-01) — без правок

`ProcessLifecycleEventsIT`, `ProcessStartWithTaskIdIT`, `TaskEventConsumerIT`
(движок/модель, round-01) — **не изменялись** (без необходимости). Их контракт
проверялся в round-01 (PASS) и не затронут DEC-008. В данном прогоне движковые
IT не запускались из-за fail-fast (см. выше).

## Матрица покрытия критериев приёмки

| AC | Статус | Чем подтверждён |
|---|---|---|
| AC-01 | ⚠️ | UI-контракт: `LaunchControl` (иконка по `launchable`), литерал `'СОЗДАНА'` только в doc-комментарии; `npm run build` (process-ui SUCCESS). **Блокируется** DEF-001: backend не отдаёт корректный контракт при создании (POST→400), поэтому end-to-end работа иконки недоступна |
| AC-02 | ✅ (контракт) | UI-контракт round-01 без изменений: `LaunchProcessModal` + `listProcesses()`; `npm run build` (SUCCESS) |
| AC-03 | ⚠️ | Движковые IT round-01 (PASS) не затронуты; в данном прогоне не запускались (fail-fast). Повторная проверка — после исправления DEF-001 |
| AC-04 | ⚠️ | `TaskEventConsumerIT` (round-01) без правок, но **упал** — создание задачи (POST→400) из-за DEF-001 до применения событий. Статус из события не проверяем, пока не исправлен DEF-001 |
| AC-05 | ❌ | **Регресс**: `POST /api/v1/tasks` (создание) возвращает 400 для стандартного тела — нарушение NFR-05/AC-05 (создание задач без регресса). UI-часть (StateChangeControl удалён, разделы сохранены) — без регресса, но весь поток неработоспособен |
| AC-06 | ❌ | `./mvnw -B verify` — **BUILD FAILURE** (process-model). Существующие IT регрессировали (25 failures, DEF-001); контракт `start` обратной совместимости — не перепроверен в этом прогоне |
| AC-07 | ✅ (контракт) | UI-контракт round-01 без изменений: `LaunchProcessModal` (пустой выбор/нет процессов/`ApiError.message`); `npm run build` (SUCCESS) |

**Покрытие подтверждено: 0/7 AC полностью (частично AC-01/02/03/04/07 — по
контракту/UI, не end-to-end). Открыт 1 `blocker` (DEF-001).**

## NFR

- NFR-01: `./mvnw -B verify` — **BUILD FAILURE** (процесс-model IT).
- NFR-02: новые зависимости только `process-model` pom (круг-01); `package.json`
  без новых пакетов.
- NFR-03: `processesApi` — относительные пути; gateway без CORS/изменений.
- NFR-04: секреты не вводились; тестовые данные — сгенерированные; локальный H2.
- NFR-05: **нарушен** — создание задачи (`POST /api/v1/tasks`) без `launchable`
  возвращает 400 (DEF-001). Это регресс существующего контракта.
- NFR-06: конвенции сохранены (подтверждено ревью и кодом).

## Заключение

Доработка DEC-008 сама по себе задумана корректно (признак `launchable` вычисляется
в `process-model` из `initial-state`, UI показывает иконку по признаку, литерал из
исполняемого кода удалён), **но** реализация бэкенда содержит **blocker** (DEF-001):
добавление примитивного `boolean launchable` в DTO ломает `POST /api/v1/tasks`
(400 при отсутствии поля в теле), что регрессирует контракт (NFR-05) и делает
недоступным создание задач и сквозной сценарий (AC-04/AC-05/AC-06).

**Вердикт: FAIL.** Требуется новый раунд разработки (исправление DEF-001), затем
повторное тестирование (round-02+1): все `*IT.java` (в т.ч. добавленные на
`launchable`) должны стать зелёными, `./mvnw -B verify` — BUILD SUCCESS.

## Ограничения

- Сквозной жизненный цикл AC-04 подтверждается зеркальным CloudEvents-контрактом на
  стороне `process-model` (движок и модель — отдельные приложения); движковый
  контракт — отдельно.
- Live-e2e через `process-gateway` автоматизированно не запускается — маршрут gateway
  без изменений (Q-TEST-01 round-01, не блокирует).

## Очистка окружения

- Запуск Maven не оставляет фоновых процессов/контейнеров; временные каталоги тестов —
  только `target/` и `@TempDir`/embedded-Kafka (освобождается JVM; `@EmbeddedKafka`
  останавливается автоматически). Фоновых сервисов/Docker-контейнеров не поднималось.
- Лог сборки — `/tmp/opencode/task008-r02-verify.log` (вне репозитория).

## Открытые вопросы

Q-TEST-01 (round-01, не блокирует) — перенесён. Новых вопросов менеджеру нет:
доработка DEC-008 однозначно покрыта DEC-008/DEC-005; выявленное несоответствие —
**дефект** (DEF-001), а не неоднозначность, требующая решения менеджера.
