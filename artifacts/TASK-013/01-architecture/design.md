# Design: TASK-013 — кликабельное состояние задачи: завершение текущего шага процесса по клику (UI → model → engine)

- Роль: architect
- Раунд: 01
- Ревизия: 1 (2026-12-20)
- Входы: `00-intake/requirements.md` (FR-01..05, NFR-01..06, AC-01..06),
  `00-intake/decisions.md` (DEC-001..003 — обязательны),
  `00-intake/questions.md` (Q-01..Q-03), контекст TASK-012
  (`artifacts/TASK-012/01-architecture/design.md` рев. 2 + ADR:
  `POST /api/v1/processes/{pi}/steps/complete` → 204/400/404, топик
  `step-completions`, wait-state-нормализация, `task-events`
  `STARTED`/`COMPLETED`/`PROCESS_COMPLETED` с `processInstanceId`/
  `taskDefinitionKey`/`taskName`), код `process-model`
  (`kafka/TaskEventConsumer`, `service/TaskEventService`,
  `service/TaskService`, `controller/TaskController`, `domain/Task`,
  `domain/TaskState`, `dto/Task`, `dto/TaskEntry`, `exception/
  GlobalExceptionHandler`, `TaskProperties`, `application.yml`, `pom.xml`,
  IT), `process-engine` (`controller/ProcessController`,
  `service/StepCompletionService`, `dto/ProcessStep`,
  `application.yml`), `process-ui/frontend` (`components/TaskListView.tsx`,
  `components/LaunchControl.tsx`, `types/task.ts`, `api/tasksApi.ts`,
  `api/processesApi.ts`, `App.tsx`), `process-gateway`
  (`application.yml`, `gateway-routes.yml`), `docker-compose.yml`,
  `references/stacks/java-spring.md`, `references/stacks/frontend-react.md`,
  `project-rules`
- Статус: READY_FOR_APPROVAL

## История ревизий

- **Ревизия 1** (2026-12-20): исходный дизайн. Реализует DEC-001..003.
  ADR-001..005.

---

## 1. Контекст и цели

Текущее состояние (после TASK-012, DONE):

- **process-engine** (Camunda 7, H2, порт 8082): все шаги (serviceTask и
  userTask) при деплое нормализуются в персистентный wait-state
  (userTask) и завершаются **только** внешним сигналом «закончить шаг»:
  REST `POST /api/v1/processes/{processInstanceId}/steps/complete`
  (тело `{"step":{"id","name"},"comment"?}` → 204/400/404) и Kafka-топик
  `step-completions` (та же `StepCompletionService`). Контракт — NFR-04:
  **не меняется**, только используется.
- **process-model** (JPA + файловый H2, порт 8081): задачи с append-only
  историей состояний (`TaskState`); Kafka-консьюмер `TaskEventConsumer`
  (топик `task-events`, ручной ack, дедупликация по `sourceEventId`);
  состояния — явный маппинг по типу события (`STARTED` → имя шага
  `taskName`, `COMPLETED` → «НЕ ОПРЕДЕЛЕНО», `PROCESS_COMPLETED` →
  «ЗАВЕРШЕНО»); у задачи — `processKey`/`processInstanceId` (обратная
  связь `POST /api/v1/tasks/{id}/process`, резервная запись из события).
  **Кafka-продюсера нет** (проверено: `kafka/` — только consumer,
  `application.yml` — только consumer-блок), **межсервисного HTTP-клиента
  к движку нет**.
- **process-ui** (React 18/TS/Vite, через gateway :8080 same-origin):
  таблица задач (`TaskListView` + `LaunchControl`: текст состояния +
  иконка «Запуск» по `task.launchable`); `launchable = state==initial &&
  processInstanceId==null`.
- **process-gateway** (:8080): `Path=/api/v1/processes/**` → engine
  (order −1), `Path=/api/v1/**` → model (`gateway-routes.yml`,
  `application.yml`).

Цели (FR-01..05, DEC-001..003):

1. Ячейка «Состояние» в «Задачах» — кликабельна **только** у задач с
   `processInstanceId != null` **и** активным (ожидающим) шагом,
   известным модели (DEC-001/FR-01).
2. По клику модель (а **не** UI) завершает у движка **именно текущий**
   активный шаг конкретного инстанса (`processInstanceId` + `step.id`/
   `step.name` — знает модель; UI id шага не знает, DEC-002/FR-02).
3. Модель отслеживает активные шаги инстанса по `task-events`
   (`STARTED` — добавляет, `COMPLETED` — снимает, `PROCESS_COMPLETED` —
   снимает все), идемпотентно (NFR-06/FR-03).
4. После успешного клика — не кликабельно: в полёте — блокировка ячейки;
   после обновления — только если процесс ждёт на (следующем) шаге;
   завершён — нет (DEC-003/FR-04).
5. Ошибки — видимы в UI, без «молчаливого бездействия», повторный клик
   возможен (FR-05).

---

## 2. Границы решения и что вне scope

Входит:

- `process-model/src/main/**` (зона разработчика):
  - `domain/ActiveProcessStep` (новая сущность) +
    `repository/ActiveProcessStepRepository` (новый);
  - `service/ActiveStepService` (новый) — операции трекера;
  - `service/TaskEventService` — хук обновления трекера в
    `applyProcessEvent` (одна транзакция с append состояния);
  - `service/CompleteStepService` (новый) — оркестрация «клик →
    завершение шага у движка»;
  - `client/ProcessEngineClient` (новый) — REST-клиент к движку
    (`RestClient`, ADR-001);
  - `TaskProperties` — подгруппа `Engine` (`baseUrl`, таймауты);
  - `dto/Task` — `+ hasActiveStep` (ADR-004); `domain/Task.toDto` —
    сигнатура `+ hasActiveStep`; `service/TaskService` — вычисление
    поля (+1 запрос к БД на страницу, без N+1);
  - `controller/TaskController` — `POST /{id}/complete-step` (ADR-003);
  - `exception/`: +4 exception + обработчики в `GlobalExceptionHandler`
    (409/409/502/503);
  - `resources/application.yml` — блок `process-model.engine.*`.
- `process-model/src/test/**` (кроме `*IT.java`) — unit-тесты
  (разработчик): `ActiveStepServiceTest`, `ProcessEngineClientTest`,
  `CompleteStepServiceTest`; обновление `TaskEventServiceTest`,
  `TaskServiceTest`, `TaskDtoTest`, `TaskControllerTest`,
  `GlobalExceptionHandlerTest`.
- `process-ui/frontend` (зона frontend): `types/task.ts`,
  `api/tasksApi.ts`, `components/TaskListView.tsx` +
  `components/LaunchControl.tsx` (кликабельная ячейка), `App.tsx`
  (обработчик клика: busy/ошибки/ожидание событий/обновление),
  `styles.css` (аффорданс).
- Зона тестировщика (`*IT.java`): новые IT process-model (сквозные
  сценарии, ADR-003) — список в tasks.md T-07.

**Не меняется (явные «0 изменений»):**

- **process-engine** — весь модуль (0 строк): REST «закончить шаг»
  TASK-012 используется как есть (NFR-04). Задачей предусмотрено «+
  process-engine при необходимости» — **не требуется** (обоснование:
  всё нужное модель берёт из `task-events` и уже существующего endpoint;
  новых потребностей у движка нет, ADR-001/ADR-002).
- **process-gateway** — 0 изменений: `POST /api/v1/tasks/{id}/
  complete-step` покрывается существующим маршрутом `Path=/api/v1/**` →
  model (проверено по `gateway-routes.yml` и `application.yml`);
  модель→движок — напрямую (не через gateway), ADR-001.
- Контракты TASK-012 (`steps/complete`, `step-completions`) и
  `task-events` — без изменений (NFR-04/внешний контракт).
- Состояния задач/стейт-машина process-model — без изменений (история
  состояний пополняется **только** событиями движка; клик записи
  состояния **не добавляет** — вне scope по intake).
- CRUD задач, детали задачи, BPMN-визуализация, `PUT /state` — без
  изменений.

Вне scope (из intake, повтор): изменение стейт-машины, CRUD/детали/
BPMN, контракты TASK-012 и `task-events`.

---

## 3. Архитектурные соображения

- **Модель — единый «мозг» шага процесса задачи** (DEC-002): UI шлёт
  команду без параметров (только id задачи); модель знает `pi` (на
  задаче) и активный шаг (трекер из `task-events`) и сама адресует
  движок. UI ничего не «узнаёт» про шаги (DEC-002 соблюдён в DTO —
  ADR-004).
- **Трекер — персистентное состояние, производное от событий**
  (ADR-002): строка на `(processInstanceId, stepId)` + `activeCount`;
  обновляется атомарно с append состояния в одной транзакции
  `applyProcessEvent`; идемпотентен к повторным доставкам (dedup по
  `sourceEventId` + атомарные инкременты).
- **Канал модель→движок — существующий REST TASK-012** (ADR-001):
  синхронный, детализированные ошибки на UI (FR-05), движок не
  меняется, 0 новых зависимостей.
- **Кликабельность — вычисляемый сигнал `hasActiveStep`** (ADR-004):
  один булевый флаг в DTO задачи, 1 запрос к БД на страницу (без N+1),
  аддитивно (нерегрессия AC-06).
- **Минимум новых элементов**: переиспользуются `RestClient` (spring-
  web), `@ConfigurationProperties`, `GlobalExceptionHandler`/`ApiError`,
  конвенции thin-controller/явных-сервисов, H2+Hibernate
  (`ddl-auto=update` — без SQL-миграций).

---

## 4. Компоненты и их ответственность

### 4.1 process-model (main)

| Компонент | Ответственность | Изменения |
|---|---|---|
| `domain/ActiveProcessStep` (новый) | Строка трекера: `id` (UUID), `processInstanceId` (64), `stepId` (255, = `taskDefinitionKey`), `stepName` (255, nullable), `activeCount` (int ≥1), `startedAt` (первый `STARTED`), `updatedAt`; `UNIQUE(process_instance_id, step_id)`, индекс по `process_instance_id` | **новый** (T-01) |
| `repository/ActiveProcessStepRepository` (новый) | `findFirstByProcessInstanceIdOrderByStartedAtAscIdAsc(pi)` (ADR-005); `findByProcessInstanceIdAndStepId`; `existsByProcessInstanceId(pi)` / `existsByProcessInstanceIdIn(pis)` (ADR-004); атомарные `@Modifying` JPQL `activeCount = activeCount + 1 / - 1`; `deleteByProcessInstanceIdAndStepId`; `deleteAllByProcessInstanceId` | **новый** (T-01) |
| `service/ActiveStepService` (новый) | Операции трекера: `recordStarted(pi, stepId, stepName, now)` (upsert: есть → `activeCount+1` + новое имя; нет → insert `activeCount=1`, `startedAt=now`), `recordCompleted(pi, stepId)` (`activeCount-1`; 0 → delete; нет строки → no-op + DEBUG), `clearProcess(pi)` (deleteAll); `@Transactional` REQUIRED (вызывается из транзакции `applyProcessEvent`) | **новый** (T-02) |
| `service/TaskEventService` | `applyProcessEvent`: после проверки dedup и append состояния — обновление трекера по `eventType` (`STARTED` → `recordStarted`; `COMPLETED` → `recordCompleted`; `PROCESS_COMPLETED` → `clearProcess`; только при непустом `pi`; `TASK_*` — не трогает; `STARTED`/`COMPLETED` — только при непустом `taskDefinitionKey`). **Путь дедупликации (early return) трекер не повторяет**. Остальная логика — без изменений | правка (T-02) |
| `service/CompleteStepService` (новый) | Оркестрация клика: задача → guard `pi` → первый активный шаг (ADR-005) → `ProcessEngineClient.completeStep(pi, stepId, stepName)` → маппинг исходов + **самоисцеление** трекера по 404-ошибкам движка (design §9) → `Task`. Один вызов движка на запрос | **новый** (T-04) |
| `client/ProcessEngineClient` (новый) | `RestClient` → `POST {base}/api/v1/processes/{pi}/steps/complete`, тело `{"step":{"id","name"}}` (контакт TASK-012, NFR-04); возвращает типизированный исход: `OK` / `INSTANCE_NOT_FOUND` / `STEP_NOT_FOUND` / `ENGINE_ERROR(status, message)` / `UNAVAILABLE(message)` (разбор 404 по `ApiError.message`/коду — по сообщениям TASK-012: «Активный инстанс процесса не найден…» / «Активный шаг с id … не найден…», robust: не распознал 404 → `STEP_NOT_FOUND`-семантика, см. §5.2); таймауты из конфига (ADR-001) | **новый** (T-03) |
| `TaskProperties` | `+` подгруппа `Engine`: `baseUrl` (default `http://localhost:8082`, env `PROCESS_MODEL_ENGINE_BASE_URL`), `connectTimeout` (5 s), `readTimeout` (10 s) | +подгруппа (T-03) |
| `dto/Task` | `+ Boolean hasActiveStep` (ADR-004; системное, на входе игнорируется, в ответах — всегда true/false) | +поле (T-04) |
| `domain/Task.toDto` | сигнатура `toDto(boolean launchable, boolean hasActiveStep)`; все call-сайте — `TaskService` | правка (T-04) |
| `service/TaskService` | Вычисление `hasActiveStep`: `pi != null && existsByProcessInstanceId(pi)` (`getTask`, `associateProcess`, ответ `complete-step`), `existsByProcessInstanceIdIn(pis)` (`listTasks`, 3-й запрос на страницу), `createTask` → `false`. Остальное — без изменений | правка (T-04) |
| `controller/TaskController` | `+ POST /{id}/complete-step` (тонкий → `CompleteStepService`) → 200 `Task`; 7 существующих эндпоинтов — без изменений | +метод (T-04) |
| `exception/*` | `+TaskNotInProcessException` (409 «У задачи нет запущенного процесса»), `+TaskHasNoActiveStepException` (409 «Активный (ожидающий) шаг не найден: задача {id}»), `+EngineUnavailableException` (503 «Движок процессов временно недоступен»), `+EngineResponseException` (502 «Движок процессов вернул ошибку (код {status})»); `GlobalExceptionHandler` — +4 обработчика (рус. сообщения, единый `ApiError`); существующие — без изменений | расширение (T-04) |
| `resources/application.yml` | `+ process-model.engine.base-url/connect-timeout/read-timeout` (env-переопределение `PROCESS_MODEL_ENGINE_BASE_URL`) | правка (T-03) |

### 4.2 process-ui/frontend

| Компонент | Изменения |
|---|---|
| `types/task.ts` | `Task` `+ hasActiveStep: boolean` (комментарий: системное, `null`/отсутствие → не кликабельно) (T-06) |
| `api/tasksApi.ts` | `+ completeStep(id: string): Promise<Task>` — `POST ${TASKS_URL}/{id}/complete-step` **без тела**, `Accept: application/json`, `parseResponse<Task>` (ошибки → `ApiError` по существующей `checkResponse`) (T-06) |
| `components/LaunchControl.tsx` (или вынесенная ячейка — на усмотрение fe при сохранении структуры) | Ячейка «Состояние»: при `task.processInstanceId !== null && task.hasActiveStep === true` текст состояния рендерится **кнопкой** (`.state-action`: курсор/hover-аффорданс, `title="Закончить текущий шаг процесса"`), клик → `onCompleteStep(taskId)`; иначе — обычный `<span>` (как сейчас). Во время запроса по этой задаче — `disabled` + приглушённый вид. Иконка «Запуск» — без изменений (взаимно исключается с кнопкой: `launchable` требует `processInstanceId == null`) | (T-06) |
| `App.tsx` | Состояние `completingTaskId: string | null` (пер-задаче busy); `onCompleteStep(taskId)`: запоминает `prevState`/`prevHasActiveStep` строки → `completingTaskId=taskId` → `completeStep(taskId)` → при успехе — ожидание смены (см. §10, до 10 × 1 s по `listTasks` текущей страницы) → `refreshCurrent()`; при ошибке — `setError(msg)` (существующий error-блок раздела «Задачи»), ячейка остаётся кликабельной; `finally` — сброс busy (T-06) |
| `styles.css` | `+ .state-action` (подчёркивание/курсор/hover) и состояние `disabled` (T-06) |

### 4.3 process-engine / process-gateway / docker-compose

- **process-engine — 0 изменений** (git diff пустой, AC-06).
- **process-gateway — 0 изменений** (маршрут `/api/v1/**` → model уже
  покрывает новый endpoint; NFR-03).
- **`docker-compose.yml`** — 1 строка: env `PROCESS_MODEL_ENGINE_BASE_URL:
  http://process-engine:8082` у сервиса `process-model` (аналог
  `KAFKA_BOOTSTRAP_SERVERS`). **Вне зоны разработчика** (AGENTS.md:
  docker-compose — зона devops) → Q-ARCH-01 к менеджеру.

---

## 5. API-контракт UI → process-model

### 5.1 Новый эндпоинт «завершить текущий шаг задачи» (ADR-003)

`POST /api/v1/tasks/{id}/complete-step` — **без тела запроса**.

- Идентификатор задачи — UUID в пути; некорректный UUID → существующий
  `MethodArgumentTypeMismatchException`-обработчик → 400.
- Успех — **200 OK** + `Task` (полный DTO; `hasActiveStep` — текущее
  значение трекера **до** применения событий движка — UI дожидается
  смены, §10).
- Ошибки (единый `ApiError`, рус. сообщения, без стектрейсов):

| Ситуация | Код | Сообщение |
|---|---|---|
| Задача с id не найдена | 404 | существующий «Задача не найдена: {id}» |
| Некорректный UUID в пути | 400 | существующий «Некорректный идентификатор задачи» |
| `task.processInstanceId == null` (процесс не запущен/не привязан) | 409 | «У задачи нет запущенного процесса» |
| Трекер пуст по `pi` (активного ожидающего шага модель не знает) | 409 | «Активный (ожидающий) шаг не найден: задача {id}» |
| Движок: активного инстанса нет (404 «инстанс не найден») — после самоисцеления (§9) | 409 | «Процесс уже завершён или удалён: {pi}» |
| Движок: активного шага с `id` нет (404 «шаг не найден») — после самоисцеления (§9) | 409 | «Шаг уже завершён: {pi}» |
| Движок вернул прочие 4xx/5xx | 502 | «Движок процессов вернул ошибку (код {status})» |
| Движок недоступен (соединение/таймаут) | 503 | «Движок процессов временно недоступен» |

- Повторный вызов при том же состоянии — законен (пользовательский
  повтор после ошибки, FR-05); «двойной эффект» исключён (§8).

### 5.2 Расширение DTO задачи (ADR-004)

`Task` (ответы `GET /api/v1/tasks`, `GET /api/v1/tasks/{id}`,
`POST /api/v1/tasks`, `POST /{id}/process`, `POST /{id}/complete-step`):

```json
{
  "id": "…", "name": "…", "urgency": "MEDIUM", "assignee": null,
  "createdAt": "…", "launchable": false,
  "processKey": "sampleProcess", "processInstanceId": "123",
  "hasActiveStep": true
}
```

- `hasActiveStep: boolean` — вычисляется моделью
  (`pi != null && трекер содержит `pi`); в `TaskEntry.currentState`
  ничего не меняется (текст состояния — как сейчас).
- Аддитивное поле: старые потребители JSON не ломаются; новое UI со
  старым бэкендом → поле отсутствует → не кликабельно (безопасно).
- `stepId`/`stepName` **не выводятся** (DEC-002).

### 5.3 Без изменений

`POST /api/v1/tasks` (201), `GET /api/v1/tasks` (200, `TaskPage`),
`GET /{id}` (200), `GET /{id}/history` (200), `GET /{id}/state` (200),
`PUT /{id}/state` (200), `POST /{id}/process` (200/404/409). Контракты
движка TASK-012 — без изменений (NFR-04).

### 5.4 Выходной вызов model → engine (использование, ADR-001)

`POST {process-model.engine.base-url}/api/v1/processes/{pi}/steps/
complete`, тело — ровно контракт TASK-012:

```json
{ "step": { "id": "<stepId из трекера>", "name": "<stepName из трекера, если есть>" } }
```

- 204 → успех; 404 → разбор по сообщениям TASK-012
  («Активный инстанс процесса не найден: …» → `INSTANCE_NOT_FOUND`;
  «Активный шаг с id «…» не найден в инстансе …» → `STEP_NOT_FOUND`;
  нераспознанный 404 → `STEP_NOT_FOUND`-обработка, т.к. инстанс
  проверен трекером); 400/5xx → `ENGINE_ERROR`; IOException/таймаут →
  `UNAVAILABLE`.
- `comment` не передаётся. Вызов — вне HTTP-транзакции модели
  (HTTP-вызов не удерживает БД-транзакцию дольше необходимого: чтение
  задачи/шага → транзакция завершается → HTTP-вызов → при 404 —
  самоисцеление своей транзакцией).

---

## 6. Модель данных, миграции, транзакционные границы

- **Новая таблица** `active_process_step` (process-model, H2):

  | Колонка | Тип | Ограничение |
  |---|---|---|
  | `id` | UUID (VARCHAR(36)) | PK |
  | `process_instance_id` | VARCHAR(64) | NOT NULL, индекс |
  | `step_id` | VARCHAR(255) | NOT NULL |
  | `step_name` | VARCHAR(255) | NULL |
  | `active_count` | INT | NOT NULL, ≥1 |
  | `started_at` | TIMESTAMP(9) | NOT NULL |
  | `updated_at` | TIMESTAMP(9) | NOT NULL |

  `UNIQUE (process_instance_id, step_id)`; индекс на
  `process_instance_id` (поиск по инстансу — hot-path).

- **Миграций/скриптов БД нет**: схема — Hibernate `ddl-auto=update`
  (конвенция process-model, ADR-007/DEC-014 — Flyway удалён, SQL-
  миграции не используются; `task_state.source_event_id` и т.п. тоже
  так). При старте process-model на существующей файловой H2
  (`.data/h2/tasks.mv.db`) таблица создаётся автоматически. В IT —
  временная H2 (`@TempDir`, конвенция существующих IT).
- **Транзакционные границы** (process-model):
  - `TaskEventService.applyProcessEvent` — одна транзакция: задача +
    dedup + append состояния + **операция трекера** (+ резервная запись
    `pi`) — атомарно;
  - `CompleteStepService` — чтение (задача + первый активный шаг) в
    readOnly-транзакции → HTTP-вызов вне транзакции → при 404-само-
    исцелении — короткая write-транзакция (delete строк);
  - engine: `taskService.complete()` — своя транзакция движка
    (без изменений, TASK-012).
- **Concurrent-доступ к трекеру** (поток consumer + поток HTTP-клика):
  атомарные JPQL-инкременты/декременты (`activeCount = activeCount ± 1`)
  — защита от lost update; unique-конфликт при параллельном insert →
  повтор как инкремент (ADR-002).

---

## 7. Последовательность по сценариям

### 7.1 Основной: клик → шаг завершён → процесс продолжается

```text
UI (кнопка «Состояние»)     gateway(:8080)      process-model(:8081)     process-engine(:8082)    Kafka
      |                            |                     |                        |                  |
      |-- POST /api/v1/tasks/{id}/complete-step -------->|                        |                  |
      |   (cell disabled, busy)  |  1. задача (pi)       |                        |                  |
      |                            |  2. первый активный шаг (startedAt ASC)      |                  |
      |                            |  3. HTTP: POST /api/v1/processes/{pi}/steps/complete
      |                            |     body {"step":{"id","name"}} ------------>|                  |
      |                            |                     |                        | taskService.complete()
      |                            |                     |                        | публикует: node COMPLETED
      |                            |                     |                        |   (+ node STARTED следующего / PROCESS_COMPLETED)
      |                            |                     |<--------- 204 ---------|                  |
      |<--- 200 Task (hasActiveStep ещё true) -----------|                        |                  |
      |   [UI: busy → ожидание: listTasks до смены состояния (≤10×1s)]            |     publish ----->|
      |                            |                     |<---- consumer: COMPLETED (state «НЕ ОПРЕДЕЛЕНО», трекер −)
      |                            |                     |<---- consumer: STARTED next (state «<имя>», трекер + next) / PROCESS_COMPLETED (state «ЗАВЕРШЕНО», трекер = ∅)
      |<--- listTasks: новое состояние + hasActiveStep (true для next / false) --|                        |
      |   [UI: cell кликабельна только если processInstanceId && hasActiveStep]   |                        |
```

### 7.2 Ошибка: движок недоступен

```text
UI → model → HTTP-вызов к движку: connection refused/timeout (5s/10s)
model: 503 «Движок процессов временно недоступен»
UI: error-блок (существующий), состояние не меняется, cell кликабельна → повторный клик возможен (FR-05/AC-04)
```

### 7.3 Гонка: процесс уже завершён (внешним REST/топиком TASK-012 или «дошёл» параллельно)

```text
UI → model: трекер не пуст (события ещё не применились) → HTTP-вызов
движок: 404 «шаг не найден» / «инстанс не найден»
model: самоисцеление (§9: delete строки/всех строк pi) → 409 на UI
UI: error-блок; события COMPLETED/PROCESS_COMPLETED прибывают → refresh →
cell не кликабельна (hasActiveStep=false) либо кликабельна на следующем шаге (DEC-003)
```

---

## 8. Идемпотентность, дедупликация и гонки (NFR-06)

| Сценарий | Поведение |
|---|---|
| **Повторная доставка Kafka** (`STARTED`/`COMPLETED`/`PROCESS_COMPLETED` с тем же `CloudEvent.id`) | Dedup по `(task_id, source_event_id)` в `applyProcessEvent` (существующий, ADR-004 TASK-008) → early return **до** операции трекера → счётчик не накручивается; append состояния не дублируется (существующее) |
| **Два разных события на один шаг** (multi-instance: 2 `STARTED` с разными `eventId`) | `activeCount` 1 → 2; 2 `COMPLETED` → 1 → 0 (строка удалена) — трекер сходится с движком |
| **Цикл** (шаг `X` → `COMPLETED` → снова `STARTED` `X`) | `activeCount` 1 → 0 (delete) → 1 (insert, новый `startedAt`) |
| **Двойной клик** (UI) | Ячейка `disabled` на время запроса (FR-04) — повтор невозможен из UI. Два параллельных запроса (напр. повтор F5/сбой сети): оба читают один и тот же первый шаг; движок завершает один экземпляр (у `taskService.complete` один победитель), второй → 404 «шаг не найден» → model 409 + самоисцеление. Двойного эффекта нет |
| **Повторный клик после успешного** (кратковременное окно, §7.1) | События ещё не применились: либо трекер уже обновлён (клик → следующий шаг — intended), либо окно между 200 и событием → 404 движка → 409 + самоисцеление + обновление UI (видимая ошибка, не молчание, FR-05) |
| **COMPLETED раньше STARTED** (гипотетический out-of-order) | `recordCompleted` без строки → no-op (DEBUG); следующий `STARTED` восстанавливает строку. В фактическом контуре out-of-order исключён: 1 партиция (compose `KAFKA_NUM_PARTITIONS=1`; IT `partitions=1`) + 1 потребитель → порядок по инстансу сохраняется (допущение, R3) |
| **`PROCESS_COMPLETED`** | deleteAll по `pi` — идемпотентно; после — `hasActiveStep=false` → cell не кликабельна (DEC-003) |
| **Инстанс удалён каскадно** (`DELETE /api/v1/processes/{key}` — TASK-012) без событий | Первый клик → engine 404 «инстанс не найден» → model самоисцеление (deleteAll по `pi`) + 409; после refresh — не кликабельно (R2) |
| **Restart process-model** | Трекер в H2 — восстанавливается (ADR-002, вариант C отклонён); `task_state` и связь `pi` — без изменений |
| **Клик, когда `hasActiveStep=true` у UI, но модель уже знает об отсутствии шага** (UI-данные устарели) | 409 «Активный шаг не найден» — видимая ошибка + refresh при следующем действии (FR-05) |

**Самоисцеление (self-healing)** при 404 движка (§5.1):
`INSTANCE_NOT_FOUND` → `deleteAllByProcessInstanceId(pi)`;
`STEP_NOT_FOUND` → `deleteByProcessInstanceIdAndStepId(pi, stepId)`;
WARN-лог (taskId, pi, stepId, исход). Безопасность: строка удаляется
только когда движок **авторитетно** заявил, что такого активного
шага/инстанса нет; последующие события (`COMPLETED`/`PROCESS_COMPLETED`)
идемпотентны к отсутствию строк.

---

## 9. Безопасность и разграничение доступа

- Аутентификация/авторизация — вне scope (как во всех модулях).
- Секретов нет: `process-model.engine.base-url` — служебный адрес (не
  секрет), дефолт + env-переопределение (конвенция `KAFKA_BOOTSTRAP_
  SERVERS`).
- Валидация: UUID в пути (существующий обработчик → 400); тела у
  `complete-step` нет → поверхность валидации нулевая.
- Ошибки наружу — без стектрейсов (существующий `GlobalExceptionHandler`);
  502/503 — фиксированные рус. сообщения, детали движка — только в логи.
- Логирование без PII/секретов (NFR-04): taskId, pi, stepId, stepName
  (имя BPMN-узла — не PII), статусы.

---

## 10. UI-состояния (process-ui)

Целевая логика (T-06), единый стиль обработки ошибок — существующий
(error-блок раздела «Задачи» в `App.tsx`):

| Состояние | Рендер | Переходы |
|---|---|---|
| Обычное, не кликабельно (`pi == null` или `hasActiveStep !== true`) | `<span class="state-text">{state}</span>` + иконка «Запуск» по `launchable` (как сейчас) | — |
| Кликабельно (`pi != null && hasActiveStep === true`) | `<button class="state-action">{state}</button>` (курсор/hover; `title="Закончить текущий шаг процесса"`; `aria-label`) | клик → «В полёте» |
| **В полёте** (`completingTaskId === task.id`) | та же кнопка `disabled` + приглушение; другие строки不受 влияют | 200 → «Ожидание событий»; 4xx/5xx → «Ошибка» |
| **Ожидание событий** (после 200) | строка не интерактивна по этой задаче (busy): UI опрашивает текущую страницу (`listTasks`), пока ≤10 × 1 s, пока `currentState.state` **и** `hasActiveStep` строки совпадают с записанными до клика; при смене — останов | смена → refresh текущей страницы → «Обновлено»; тайм-аут → refresh (данные как есть — cell кликабельна, если по данным так; повторный клик → 409/самоисцеление, §8) |
| **Ошибка** (409/502/503/сеть) | `setError(ApiError.message)` — существующий error-блок над таблицей; строка не меняется, cell остаётся кликабельной (повторный клик — FR-05) | клик → «В полёте» |
| **Обновлено** | по данным последнего `listTasks`: `PROCESS_COMPLETED` → `hasActiveStep=false` + state «ЗАВЕРШЕНО» → обычный текст (DEC-003); следующий шаг активен → кнопка с новым state (AC-03); «НЕ ОПРЕДЕЛЕНО» при активных параллельных шагах → кнопка (DEC-001 — кликабельность от `hasActiveStep`, не от текста) | — |

Примечания:

- Ожидание (polling) — только текущая страница (`PAGE_SIZE=20`), один
  запрос на тик; не вводятся новые API/таймеры глобально.
- Пер-задача busy (`completingTaskId`) — только кликнувшая строка
  блокируется, остальная таблица не блокируется (FR-04: «ячейка
  заблокирована»).
- НОВЫХ npm-зависимостей нет (NFR-02); тест-раннер на фронтенде не
  настроен (нет vitest) — UI-проверки: `npx tsc --noEmit`, `npm run
  build` (AC-05) + ручной сценарий на Docker-стенде (delivery-report).

---

## 11. Конфигурация и зависимости

### 11.1 `application.yml` (process-model)

```yaml
process-model:
  kafka:
    topic: task-events          # без изменений
  task:
    initial-state: СОЗДАНА      # без изменений
  engine:                       # НОВОЕ (ADR-001)
    base-url: ${PROCESS_MODEL_ENGINE_BASE_URL:http://localhost:8082}
    connect-timeout: 5s
    read-timeout: 10s
```

### 11.2 `docker-compose.yml` (одна строка — Q-ARCH-01, зона devops/
менеджера)

```yaml
process-model:
  environment:
    PROCESS_MODEL_ENGINE_BASE_URL: http://process-engine:8082
```

(`depends_on`/healthchecks — без изменений: модель не требует доступности
движка при старте — HTTP-вызов ленивый.)

### 11.3 Зависимости (NFR-02)

- `process-model/pom.xml`: **без изменений** (`RestClient` — в
  `spring-web` starter-webmvc; `@ConfigurationProperties` — spring-boot;
  H2/JPA — уже есть).
- `process-engine/pom.xml`, `process-gateway/pom.xml`: **без изменений**.
- `process-ui/frontend/package.json`: **без изменений** (нет новых npm-
  пакетов; тест-раннер не добавляется).

---

## 12. Наблюдаемость

- Логи (без PII/секретов):
  - `CompleteStepService`: INFO «Запрошено завершение шага: taskId=…,
    pi=…, stepId=…, stepName=…»; INFO «Движок завершил шаг: pi=…,
    stepId=…» (204); WARN «Движок: нет инстанса/шага → 409,
    самоисцеление: …»; WARN «Движок недоступен: …» (503); WARN «Движок
    вернул {status}» (502);
  - `ActiveStepService`: DEBUG «Трекер: STARTED/COMPLETED/CLEAR
    pi=…, stepId=…, count=…»; DEBUG «COMPLETED без строки (no-op): …»;
  - `TaskEventConsumer`/`TaskEventService` — существующие логи без
    изменений (DEBUG-детали уже есть, ADR-008 TASK-008);
  - `ProcessEngineClient`: DEBUG запроса (pi, stepId), WARN ошибок.
- Метрики: новые не вводятся; actuator `health`/`info` — без изменений.
  Доступность движка на health модели **не** отражается (ленивый вызов).

---

## 13. Нефункциональные требования — как достигаются

| NFR | Механизм | Проверка |
|---|---|---|
| NFR-01 (`./mvnw -B verify` зелёный; `npx tsc --noEmit` + `npm run build` без ошибок) | unit — dev (T-02..T-04), IT — tester (T-07/T-08), UI — fe (T-06) | TESTING: `./mvnw -B verify`, `npx tsc --noEmit`, `npm run build` |
| NFR-02 (без новых внешних зависимостей) | §11.3: 0 новых Maven/npm-зависимостей | git diff `pom.xml`*, `package.json` |
| NFR-03 (маршруты gateway не менять; UI same-origin) | §4.3: gateway 0 изменений; путь `POST /api/v1/tasks/{id}/complete-step` под существующим `Path=/api/v1/**` → model; UI — относительные пути (конвенция `tasksApi.ts`) | git diff `process-gateway/**` пустой; код UI |
| NFR-04 (контракт TASK-012 не менять) | §5.4: модель **использует** существующий REST как есть; process-engine 0 изменений | git diff `process-engine/**` пустой; IT TASK-012 зелёные |
| NFR-05 (зоны записи; git) | зоны: dev — `process-model/src/main/**`, `src/test/**` (кроме `*IT.java`); fe — `process-ui/**`; tester — `*IT.java`; docker-compose — через менеджера (Q-ARCH-01) | git diff по зонам |
| NFR-06 (идемпотентность/дедупликация в духе `TaskEventConsumer`) | §8: dedup по `sourceEventId` (существующий) + атомарные счётчики + идемпотентные delete; гонки клика — §8/§9 self-healing | unit (T-02), IT (T-07) |

---

## 14. Критерии приёмки — способ проверки

| AC | Способ проверки |
|---|---|
| AC-01 (кликабельна только `pi != null` + активный шаг; иначе текст) | IT `ActiveStepTrackingIT`: `hasActiveStep=true` после `STARTED` (в `GET /tasks` и `GET /tasks/{id}`), `false` у задачи без процесса / после `COMPLETED`/`PROCESS_COMPLETED`; UI: код условия (T-06) + ручной сценарий на стенде (курсор/hover, отсутствие кнопки у «СОЗДАНА»/«ЗАВЕРШЕНО») |
| AC-02 (клик → модель отправляет движку именно текущий шаг: правильный `step.id`/`step.name` для `pi`; процесс продолжается) | IT `TaskCompleteStepApiIT`: фейковый движок (JDK `HttpServer`) фиксирует тело `POST /api/v1/processes/{pi}/steps/complete` — `step.id`/`step.name` == запубликованным `STARTED`; с двумя ветками — именно первая по `startedAt` (ADR-005). Продолжение процесса — поведение движка TASK-012 (IT TASK-012 зелёные, нерегрессия) |
| AC-03 (после успешного клика — не кликабельно: в полёте и в обновлённом; процесс дошёл до конца → не кликабельно; следующий шаг → кликабельно, следующий клик — следующий шаг) | UI: busy-блокировка + polling (T-06, tsc/build + ручной); IT: `hasActiveStep=false` после `PROCESS_COMPLETED`; после `STARTED` следующего шага — `true` (T-07); последовательный второй клик завершает следующий `stepId` (T-07) |
| AC-04 (ошибочные сценарии — видимая ошибка в UI; бездействие молча отсутствует) | IT: 409 (нет процесса / нет активного шага), 404 (нет задачи), 400 (не-UUID), 503 (движок «выключен» — закрытый порт), 502 (движок 500) — коды и `ApiError.message`; UI: error-блок по `ApiError` (T-06) |
| AC-05 (сборка: `./mvnw -B verify` все модули, `npx tsc --noEmit`, `npm run build`) | TESTING (T-08) |
| AC-06 (нерегрессия: запуск из UI, task-events, завершение TASK-012 — без изменений) | git diff `process-engine/**`, `process-gateway/**` — пустой; все существующие IT process-model (`TaskApiIT`, `TaskProcessLinkIT`, `TaskEventConsumerIT`, `TaskListIT`, `PersistenceIT`) и process-engine (включая TASK-012 `StepCompletionApiIT`-сценарии) — зелёные (T-08); DTO-расширение аддитивное (§5.2) |

---

## 15. Риски и снижение

| # | Риск | Влияние | Снижение |
|---|---|---|---|
| R1 | Окно между 200 клика и применением событий: UI-данные (в т.ч. `hasActiveStep`) устаревшие — короткое время cell кликабельна «на старом шаге» | Лишний клик → 409 + видимая ошибка + самоисцеление (не молчание) | UI-ожидание смены состояния ≤10 s (§10); self-healing (§8); IT фиксирует 409-семантику |
| R2 | Инстанс удалён каскадно (`DELETE /api/v1/processes/{key}`) — `PROCESS_COMPLETED` не публикуется, трекер «зависает» | Cell кликабельна, клик → 409 | Self-healing `INSTANCE_NOT_FOUND` → deleteAll по `pi` (§8); после refresh — не кликабельно |
| R3 | Допущение порядка событий: 1 партиция Kafka + 1 потребитель (compose `KAFKA_NUM_PARTITIONS=1`, IT `partitions=1`) | При многопартиционности `COMPLETED` раньше `STARTED` → no-op → временная несходимость до следующего `STARTED` | Допущение зафиксировано (ADR-002); no-op не роняет (DEBUG); при смене топологии Kafka — ревизия дизайна |
| R4 | Multi-instance одного `stepId` (N активных задач с одним `taskDefinitionKey`) | Без счётчика — «зависший» активный шаг после первого `COMPLETED` | `activeCount` (ADR-002); движок завершает один экземпляр на клик (TASK-012 R2); IT-кейс (T-07) |
| R5 | Одна строка env в `docker-compose.yml` вне зоны разработчика (AGENTS.md: devops) | Без строки Docker-стенд: модель не найдёт движок → клики 503 | Q-ARCH-01 к менеджеру (рекомендация: микро-DEV_OPS/исключение); дефолт `localhost:8082` покрывает локальную разработку |
| R6 | Смена сигнатуры `Task.toDto` (`+hasActiveStep`) | Каскад в unit-тестах (`TaskDtoTest`, `TaskServiceTest`) | Запланировано в T-04 (зона разработчика); IT не читают DTO-классы напрямую |
| R7 | Параллельность «consumer (Kafka-поток) + клик (HTTP-поток)» к одной строке трекера | Lost update `activeCount` → преждевременный delete строки | Атомарные JPQL-инкременты/декременты + unique-retry (ADR-002, §6) |
| R8 | Node без label (`taskName` пуст): `stepName=null` в трекере | Мягкая сверка имени в движке не работает (null) — завершение по `id` (корректность не страдает, TASK-012 §5.3); `hasActiveStep` — от existence, не от имени (ADR-004, вариант D отклонён) | Принято: DEC-001 «известный модели» = известен `id` |
| R9 | Синхронный HTTP-вызов в рамках UI-запроса (клик) | Задержка клика = время обработки движка + до 10 s таймаута | Таймауты 5 s/10 s (ADR-001); локальный контур — десятки мс; 503 — видимая ошибка |
| R10 | Разбор 404 движка по тексту `ApiError.message` (контракт TASK-012 не даёт кодов ошибок) | При смене формулировок движка — нераспознанный 404 | Robust-маппинг: любой нераспознанный 404 → `STEP_NOT_FOUND`-обработка (безопасная: строка/инстанс чистится, 409); риск зафиксирован |

---

## 16. Трассировка требований

| Требование | Где | Задачи |
|---|---|---|
| FR-01 (кликабельна только `pi != null` + активный шаг; иначе текст) | §5.2/§10, ADR-004 | T-04, T-06, T-07 |
| FR-02 (клик → модель завершает у движка **конкретный** шаг `pi`+`step.id/name`) | §5.1/§5.4/§7, ADR-001/003/005 | T-02, T-03, T-04, T-07 |
| FR-03 (модель отслеживает активный шаг по `task-events`, идемпотентно; делает известным UI) | §4/§6, ADR-002/004 | T-01, T-02, T-04, T-07 |
| FR-04 (после успешного клика не кликабельно: в полёте блок; после обновления — по данным) | §10/§8, ADR-004 | T-06, T-07 |
| FR-05 (ошибки видимы; бездействие молча отсутствует; повторный клик) | §5.1/§8/§10 | T-04, T-06, T-07 |
| DEC-001 | §5.2/§10, ADR-004 | T-04, T-06, T-07 |
| DEC-002 (модель знает шаг; UI id не знает/не использует) | §3/§4/§5.2, ADR-002/004 | T-01..T-04, T-06 |
| DEC-003 | §8/§10, ADR-002/004 | T-02, T-04, T-06, T-07 |
| NFR-01..06 | §13 | T-01..T-08 |
| AC-01..06 | §14 | T-01..T-08 |

---

## 17. Открытые вопросы

- **Q-ARCH-01** (неблокирующий): одна строка env в `docker-compose.yml`
  (зона devops по AGENTS.md) — см. `questions-to-manager.md`.
- Других вопросов нет: все варианты, по которым требуется выбор, оформлены
  ADR-001..005 с обоснованием.
