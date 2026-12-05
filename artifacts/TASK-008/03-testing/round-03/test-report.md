# Тест-отчёт: TASK-008 — 03-testing, round-03 (REWORK, DEF-001)

- Роль: tester
- Раунд: 03
- Причина цикла: `REWORK` — повторное тестирование после устранения blocker
  `DEF-001` (round-02) по решению менеджера **DEC-009** (boxed `Boolean launchable`).
- Вердикт: **PASS**
- Дата: 2026-12-05
- База проверки: `00-intake/requirements.md` (AC-01..07, NFR-01..06), `00-intake/decisions.md`
  (DEC-009, DEC-008, DEC-005), `01-architecture/design.md` (§4, §5, §7, §11),
  `01-architecture/review.md` (round-01 APPROVED + round-02 APPROVED),
  `02-development/round-03/changes.md`, `03-testing/round-02/test-report.md` (FAIL — DEF-001),
  `03-testing/round-02/defects.md`, `03-testing/round-01/test-report.md` (PASS 7/7 — база).

## Окружение

- Java 25 (среда сборки; проект — Java 21-воркинг), Maven Wrapper (`./mvnw`),
  Spring Boot 4.2.0, Jackson 3 (`tools.jackson`), Camunda 7.24 (engine), Kafka 4.x
  embedded (`@EmbeddedKafka`), H2 (файловый во временном каталоге для model-IT).
- Инструменты тестировщика: JUnit 5 + AssertJ, JDK `HttpClient` (RANDOM_PORT),
  `@EmbeddedKafka`/`KafkaTestUtils`.

## Прогнанные команды

| Команда | Результат |
|---|---|
| `./mvnw -B verify` (корень) — лог `/tmp/opencode/task008-r03-verify.log` | **BUILD SUCCESS** (EXIT=0) |
| `./mvnw -B -pl process-model test -Dtest='TaskApiIT#createTaskReturns201WithLocationAndSystemFields+createTaskReturnsLaunchableTrueForInitialState+createTaskIgnoresLaunchableFromBody+launchableReflectsCurrentStateAmongCreateGetAndStateChange'` — лог `...-def-regression.log` | BUILD SUCCESS, **4/4** (диагностика DEF-001) |
| `./mvnw -B -pl process-model verify -Dit.test='TaskListIT#listEntriesCarryLaunchableByCurrentState+listWithoutParamsReturnsDefaultPageOfTaskEntries'` — лог `...-list.log` | BUILD SUCCESS, **2/2** |

> Диагностический прогон R-01..R-04 выполнен **повторно после** общего `verify`
> для явного подтверждения закрытия DEF-001 (ранее в round-02 тот же тест
> `createTaskReturns201WithLocationAndSystemFields` падал с `expected: 201 but was: 400`).

### Reactor summary (`./mvnw -B verify`)

| Модуль | Результат | Примечание |
|---|---|---|
| process-ui | SUCCESS [5.745 s] | `frontend:npm` `npm run build` — `npm ci` + `npm run build` (NFR-01 часть) |
| process-gateway | SUCCESS [18.872 s] | unit 1/1 + `GatewayWebIT` 2/2 |
| process-model | SUCCESS [25.766 s] | unit **47/47**; IT **41/41** |
| process-engine | SUCCESS [34.142 s] | unit **51/51**; IT **15/15** |
| **Итого** | **BUILD SUCCESS** | EXIT=0 |

Проверено: в логе round-03 — **0** вхождений `Cannot map 'null' into type 'boolean'`
и **0** вхождений `expected: 201 but was: 400` (ранее в round-02 их было массово из-за
DEF-001).

## Подтверждение закрытия DEF-001 (DEC-009)

Единичная причина провала round-02 (`POST /api/v1/tasks` → 400 `Cannot map 'null'
into type 'boolean'`) устранена: в record DTO `dto/Task` компонент `launchable`
изменён с примитивного `boolean` на boxed `Boolean` (подтверждено по коду
`process-model/.../dto/Task.java:33-43`). Jackson 3 при отсутствии поля в теле кладёт
`null` в boxed `Boolean` без ошибки; `fromDto` поле не переносит (системное, §7.2),
поэтому `null` не попадает в сущность. Контракт JSON в ответе не изменился
(`launchable: true/false`).

Результаты целевых проверок:

| Проверка | Тест | Результат | Комментарий |
|---|---|---|---|
| R-01 | `TaskApiIT.createTaskReturns201WithLocationAndSystemFields` | ✅ 201 | Стандартное тело без `launchable` → **201** (в round-02 было 400). Регресс DEF-001 закрыт |
| R-02 | `createTaskReturnsLaunchableTrueForInitialState` | ✅ | POST без `launchable` → 201, `launchable=true` |
| R-03 | `createTaskIgnoresLaunchableFromBody` | ✅ | POST с `launchable:false` → 201, `launchable=true` (асимметрия DEC-008) |
| R-04 | `launchableReflectsCurrentStateAmongCreateGetAndStateChange` | ✅ | СОЗДАНА → true, В РАБОТЕ → false, возврат в СОЗДАНА → true |
| R-05 | `TaskListIT.listEntriesCarryLaunchableByCurrentState` | ✅ | В списке `launchable` присутствует: СОЗДАНА → true, В РАБОТЕ → false |
| R-06 | `TaskListIT.listWithoutParamsReturnsDefaultPageOfTaskEntries` | ✅ | Каждая строка списка несёт `hasNonNull("launchable")` |

> DEF-001 подтверждён закрытым: все проверки R-01..R-06 зелёные, в т.ч.
> диагностический тест, который был красным в round-02. Никакой правки
> `*IT.java`/`src/main`/`pom.xml` тестировщиком не вносилось — дефект исправлен
> разработчиком в main-коде (DEC-009), тесты это фиксируют.

## Проверка отсутствия регресса AC-03 / AC-04 (доработка DEF-001)

Доработка DEF-001 затрагивает только тип record-компонента `dto/Task` в
process-model — движение `launchable`/статистika. Движковые и kafka-сценарии
не изменялись; перепроверены в составе `./mvnw -B verify`:

| Тест | Результат |
|---|---|
| `ProcessStartWithTaskIdIT` (движок, AC-03) — 3/3 | ✅ |
| `ProcessLifecycleEventsIT` (движок, AC-03/AC-06, 5 событий) — 1/1 | ✅ |
| `TaskEventConsumerIT` (model, `@EmbeddedKafka`, AC-04) — 3/3 | ✅ |
| `PersistenceIT` (model) — 1/1 | ✅ |

> AC-03 (запуск с `taskId` → 202 + businessKey/переменная = id задачи) и
> AC-04 (статус из события движка, `PROCESS_COMPLETED` → финал) — **не сломаны**.

## Матрица покрытия критериев приёмки

| AC | Статус | Чем подтверждён |
|---|---|---|
| AC-01 | ✅ | `launchable` корректно отдаётся backend (R-02/R-04/R-05/R-06); UI-контракт `LaunchControl` (иконка по `task.launchable`) от round-01/02; `npm run build` (process-ui SUCCESS). Было заблокировано DEF-001 — снято |
| AC-02 | ✅ (контракт) | `LaunchProcessModal` + `listProcesses()` — UI-контракт, без изменений; `npm run build` (SUCCESS) |
| AC-03 | ✅ | `ProcessStartWithTaskIdIT` (3/3), `ProcessLifecycleEventsIT` (1/1); `processesApi.startProcess` (тело `{taskId}`, 202 → `refreshCurrent()`) |
| AC-04 | ✅ | `TaskEventConsumerIT` (3/3, `@EmbeddedKafka` end-to-end): статус из события, финал из `PROCESS_COMPLETED`, корреляция, дедупликация |
| AC-05 | ✅ | Создание задачи без регресса (R-01: POST → 201 — DEF-001 закрыт); `launchable` — добавочное поле, существующие поля не изменены; `StateChangeControl` не вернулся; разделы/пагинация без регресса |
| AC-06 | ✅ | `./mvnw -B verify` — **BUILD SUCCESS**; существующие IT (model 41, engine 15, gateway 2) без регресса; контракт `start` обратно совместим (без тела → 202) |
| AC-07 | ✅ (контракт) | `LaunchProcessModal` (пустой выбор/нет процессов/`ApiError.message`, модал не закрывается) — UI-контракт, без изменений; `npm run build` |

**Покрытие: 7/7.** Открытых `blocker`/`major` дефектов нет.

## NFR

- NFR-01: `./mvnw -B verify` — **BUILD SUCCESS** (включая фронтенд-сборку process-ui
  `npm run build`).
- NFR-02: новых зависимостей не добавлено в этом раунде (только изменение типа
  DTO-компонента; `pom.xml` не изменялся).
- NFR-03: `processesApi` — относительные пути; gateway без CORS/изменений.
- NFR-04: секреты не вводились; тестовые данные — сгенерированные; локальный H2.
- NFR-05: **восстановлен** — `POST /api/v1/tasks` без `launchable` → 201 (не 400).
  `launchable` — добавочное поле, существующие поля не изменены; `sourceEventId`
  по-прежнему не выводится; `PUT /tasks/{id}/state` сохранён; `start` без тела → 202.
- NFR-06: конвенции сохранены (подтверждено ревью round-01/02 и кодом).

## Заключение

Единственный blocker round-02 (`DEF-001`) устранён разработчиком согласно DEC-009:
boxed `Boolean launchable` в record DTO `Task` снимает падение Jackson 3 на
`null → boolean`. Создание задачи (`POST /api/v1/tasks` без поля `launchable`)
снова возвращает **201**; поле `launchable` корректно отдаётся в ответе (true/false)
и в списке, и его отсутствие/произвольные поля на входе не влияют на контракт.
Опорные сценарии AC-03 (запуск с `taskId`) и AC-04 (статус из события движка) —
зелёные. `./mvnw -B verify` — BUILD SUCCESS, покрытие AC **7/7**.

**Вердикт: PASS.** Задача готова к передаче в DELIVERY (в части backend/контракта
DEF-001 закрыт; новых открытых blocker/major нет).

## Ограничения

- Сквозной жизненный цикл AC-04 подтверждается зеркальным CloudEvents-контрактом на
  стороне `process-model` (движок и модель — отдельные приложения); движковый
  контракт — отдельно.
- Live-e2e через `process-gateway` автоматизированно не запускается — маршрут gateway
  без изменений (см. Q-TEST-01 round-01, не блокирует).

## Очистка окружения

- Запуск Maven не оставляет фоновых процессов/контейнеров; временные каталоги тестов —
  только `target/` (сборочный мусор, в git не попадает) и `@TempDir`/embedded-Kafka
  (освобождается JVM; `@EmbeddedKafka` останавливается автоматически). Фоновых
  сервисов/Docker-контейнеров не поднималось.
- Логи сборки/диагностики — `/tmp/opencode/task008-r03-*.log` (вне репозитория).
- Замечание окружения (не дефект реализации, наследуется из round-01): при teardown
  embedded-Kafka эмитится шумная `KafkaStorageException`; сборка зелёная.

## Открытые вопросы

Q-TEST-01 (round-01, не блокирует) — перенесён без изменений. Новых вопросов
менеджеру нет: устранение DEF-001 однозначно покрыто DEC-009; регресса, требующего
уточнения, не обнаружено.
