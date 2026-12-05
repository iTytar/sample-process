# Тест-отчёт: TASK-008 — 03-testing, round-01

- Роль: tester
- Раунд: 01
- Вердикт: **PASS**
- Дата: 2026-12-05
- База проверки: `00-intake/requirements.md`, `01-architecture/design.md` (§4, §5, §7, §11),
  `01-architecture/review.md` (APPROVED; Q-DEV-01 — плановый хэндофф 4→5, DEC-006),
  `02-development/round-01/*`, `02-frontend/round-01/*`.

## Окружение

- Java 21, Maven Wrapper (`./mvnw`), Spring Boot 4.2.0 (родитель), Jackson 3
  (`tools.jackson`), Camunda 7.24 (engine), Kafka 4.x embedded (`@EmbeddedKafka`),
  H2 (in-memory для engine-теста, файловый во временном каталоге для model-теста).
- Инструменты тестировщика: JUnit 5 + AssertJ, JDK `HttpClient` (RANDOM_PORT),
  `@EmbeddedKafka`/`KafkaTestUtils` (конвенция TASK-003).

## Прогнанные команды

| Команда | Результат |
|---|---|
| `./mvnw -B -pl process-engine,process-model -am test-compile` | BUILD SUCCESS (0 ошибок компиляции тестов) |
| `./mvnw -B -pl process-engine verify -Dit.test=ProcessLifecycleEventsIT,ProcessStartWithTaskIdIT` | BUILD SUCCESS (4/4) |
| `./mvnw -B -pl process-model verify -Dit.test=TaskEventConsumerIT` | BUILD SUCCESS (3/3) |
| **`./mvnw -B verify` (корень)** | **BUILD SUCCESS** |

- process-ui построен (`SUCCESS [14.9 s]`, фронтенд-сборка в составе verify).
- process-gateway: `SUCCESS` (GatewayWebIT 2/2).
- process-model: unit 44, IT (failsafe) 37 — `SUCCESS`.
- process-engine: unit 51, IT (failsafe) 15 — `SUCCESS`.

## Что сделано тестировщиком (зона `*IT.java`, `src/test/resources/it/**`, `03-testing/**`)

### 1. Обновление контракта IT движка 4→5 (плановый хэндофф, `tasks.md` T-04 / `DEC-006`)

`ProcessLifecycleEventsIT` обновлён: ожидание **5** событий
(`STARTED → TASK_CREATED → TASK_COMPLETED → COMPLETED → PROCESS_COMPLETED`),
добавлена проверка нового события `PROCESS_COMPLETED` (process-уровень:
`data.taskId`/`taskDefinitionKey` = null, `subject = <pi>:null`,
`data.eventType=PROCESS_COMPLETED`, `type=...process-completed`), добавлена
проверка `data.businessKey` == null во всех событиях (процесс запущен без задачи,
ADR-002). **Не является дефектом** (см. `defects.md`).

### 2. Новый IT движка — `ProcessStartWithTaskIdIT` (AC-03, AC-06, ADR-001/002)

- `POST /api/v1/processes/{key}/start` с телом `{taskId}` → 202 + `processInstanceId`;
  во всех **5** событиях `data.businessKey` == id задачи (в т.ч. `PROCESS_COMPLETED`);
  корреляционный идентификатор = businessKey процесса + processVariable `taskId`.
- `POST .../start` без тела → 202 (обратная совместимость, NFR-05).
- `POST .../start` с невалидным `taskId` (не-UUID) → 400 (`Некорректное тело запроса`).

### 3. Новый end-to-end IT модели — `TaskEventConsumerIT` (AC-04, `@EmbeddedKafka`)

Сквозной сценарий (публикация зеркального CloudEvents-контракта движка в
`task-events`, embedded-брокер; два модуля — отдельные приложения, поэтому
контракт воспроизводится на стороне модели, движковый контракт подтверждён
отдельно в п.1/п.2):
- задача «СОЗДАНА» (seq=1) → применяются `STARTED → TASK_CREATED → TASK_COMPLETED →
  COMPLETED → PROCESS_COMPLETED` → финальное состояние из события
  `PROCESS_COMPLETED` (маппинг по умолчанию: state = eventType); история 6 записей
  в корректном порядке; `sourceEventId` **не** выводится в `/state` и `/history` (NFR-05);
- дедупликация по `sourceEventId`: повторная публикация того же `CloudEvent.id` не
  создаёт дубль записи состояния;
- корреляция по `businessKey`: событие обновляет только задачу с совпавшим id.

## Матрица покрытия критериев приёмки

| AC | Статус | Чем подтверждён |
|---|---|---|
| AC-01 | ✅ | UI-контракт: `LaunchControl` (▶ только при `'СОЗДАНА'`); `npm run build`/`tsc` (frontend self-check) |
| AC-02 | ✅ | UI-контракт: `App.tsx` + `LaunchProcessModal` (`listProcesses()`); `npm run build` |
| AC-03 | ✅ | `ProcessStartWithTaskIdIT` (202 + businessKey=id задачи); `ProcessLifecycleEventsIT`; UI `processesApi.startProcess` (тело `{taskId}`, 202 → `refreshCurrent()`) |
| AC-04 | ✅ | `TaskEventConsumerIT` (`@EmbeddedKafka` end-to-end): статус из события, финал из `PROCESS_COMPLETED`, корреляция, дедупликация, маппинг |
| AC-05 | ✅ | UI-контракт: `StateChangeControl` удалён, `<LaunchControl>` в строке; существующие `TaskApiIT` (PUT /state сохранён, список/пагинация/разделы без регресса); `npm run build` |
| AC-06 | ✅ | `./mvnw -B verify` — BUILD SUCCESS; существующие IT (model 37, engine 15, gateway 2) без регресса; `start` без тела → 202 (обратная совместимость) |
| AC-07 | ✅ | UI-контракт: `LaunchProcessModal` (пустой выбор / нет процессов / `ApiError.message`, модал не закрывается); `npm run build` |

**Покрытие: 7/7.** Открытых `blocker`/`major` дефектов нет.

## NFR

- NFR-01: `./mvnw -B verify` — BUILD SUCCESS (включая фронтенд-сборку process-ui).
- NFR-02: новые зависимости только `process-model` pom
  (`spring-boot-starter-kafka`, `spring-kafka-test`); `package.json` без новых пакетов.
- NFR-03: `processesApi` — относительные пути (`/api/v1/processes/...`); gateway без
  CORS/изменений (дизайн §3.4).
- NFR-04: секреты не вводились; тестовые данные — сгенерированные; локальный H2.
- NFR-05: `sourceEventId` не выводится в DTO (`TaskEventConsumerIT`); контракт
  `start` обратно совместим; `PUT /tasks/{id}/state` сохранён; gateway без изменений;
  изменения локализованы в process-engine/process-model/process-ui.
- NFR-06: конвенции сохранены (тонкий контроллер, сервис, `GlobalExceptionHandler`,
  DTO, `@ConfigurationProperties`; DI конструктором) — подтверждено ревью + код.

## Ограничения

- Сквозной жизненный цикл AC-04 проверяется в `process-model` самостоятельной
  публикацией зеркального CloudEvents-контракта движка — два модуля являются
  отдельными Spring Boot-приложениями, совместный ин-процессный запуск невозможен.
  Движковый контракт событий подтверждён отдельно (п.1/п.2).
- Live-e2e запуска через `process-gateway` (поднятие всего стека) не проводился —
  маршрут gateway не изменён (дизайн §3.4, TASK-007). См. Q-TEST-01 (не блокирует).
- Наблюдение окружения (не дефект): при тейдауне embedded-брокера эмитится шумная
  `KafkaStorageException` (снапшот метаданных при гонке закрытия); сборка зелёная.
  См. `defects.md`.

## Очистка окружения

- Запуск Maven не оставляет фоновых процессов/контейнеров; временных каталогов
  тестов — только в `target/` (сборочный мусор, в git не попадает) и во временном
  каталоге `@TempDir`/embedded-Kafka (освобождается JVM). Встроенные брокеры
  `@EmbeddedKafka` останавливаются автоматически (`@AfterAll`).
- Фоновых процессов/сервисов/Docker-контейнеров в ходе TESTING не поднималось;
  стек (gateway/engine/model/Kafka) для live-e2e по Q-TEST-01 не запускался — очистка
  не требовалась. Лог сборки — `/tmp/opencode/task008-verify.log` (вне репозитория).

## Открытые вопросы

Q-TEST-01 (не блокирует) — см. `questions-to-manager.md`. Дефектов нет.
