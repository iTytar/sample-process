# Tasks: TASK-013 (round-01)

Декомпозиция для реализации. Основание — `design.md` (рев. 1) и
ADR-001..005. Роли: **dev** — разработчик (process-model; process-engine —
**не требуется**, обоснование design §2/ADR-001), **fe** —
frontend-разработчик (process-ui/frontend), **test** — тестировщик
(`*IT.java`), **devops/менеджер** — 1 строка в `docker-compose.yml`
(Q-ARCH-01). Зоны записи — по AGENTS.md.

## Зависимости

```text
T-01 ──► T-02 ──► T-04          (сущность/репозиторий → трекер → оркестрация)
T-03 ───────────► T-04          (клиент движка → оркестрация)
T-04 ──► T-07                    (endpoint → IT)
T-02 ──► T-07                    (трекер → IT)
T-06 — независимо (frontend; контракт зафиксирован в design §5/§10)
T-05 — независимо (1 строка docker-compose; Q-ARCH-01)
T-07 ──► T-08                    (IT → финальная регрессия/вердикт)
```

---

## Backend (developer — process-model)

### T-01. Сущность трекера + репозиторий (ADR-002)

- Новый `domain/ActiveProcessStep` (таблица `active_process_step`):
  `id` (UUID, система), `processInstanceId` (64, NOT NULL), `stepId`
  (255, NOT NULL), `stepName` (255, NULL), `activeCount` (int, NOT NULL,
  ≥1), `startedAt` (Instant, NOT NULL), `updatedAt` (Instant, NOT NULL);
  `UNIQUE (process_instance_id, step_id)` + индекс по
  `process_instance_id` (имена колонок/таблицы — snake_case, конвенция
  `task`/`task_state`).
- Новый `repository/ActiveProcessStepRepository` (Spring Data JPA):
  - `findFirstByProcessInstanceIdOrderByStartedAtAscIdAsc(String pi)`;
  - `findByProcessInstanceIdAndStepId(String pi, String stepId)`;
  - `existsByProcessInstanceId(String pi)`,
    `existsByProcessInstanceIdIn(Collection<String> pis)`;
  - `@Modifying` JPQL атомарные `activeCount = activeCount + 1` /
    `activeCount = activeCount - 1` (по `(pi, stepId)`, декремент — с
    условием `activeCount > 0`);
  - `deleteByProcessInstanceIdAndStepId`, `deleteAllByProcessInstanceId`
    (`@Modifying`).
- **DoD**: сущность/репозиторий компилируются, контекст поднимается
  (таблица создаётся Hibernate `ddl-auto=update` — миграций нет,
  конвенция ADR-007/DEC-014 process-model).

### T-02. `ActiveStepService` + хук в `TaskEventService` (ADR-002, NFR-06)

- Новый `service/ActiveStepService` (конструктор-DI, без `@Value`;
  `@Transactional` REQUIRED — работает в транзакции вызывающего):
  - `recordStarted(pi, stepId, stepName, Instant now)`: строка есть →
    атомарный `activeCount+1`, `stepName` = последнее имя, `updatedAt`;
    нет → insert (`activeCount=1`, `startedAt=now`); unique-конфликт при
    параллельном insert → повтор как инкремент;
  - `recordCompleted(pi, stepId)`: строка есть → атомарный `activeCount-1`;
    стало 0 → удалить строку; строки нет → no-op + DEBUG-лог;
  - `clearProcess(pi)`: `deleteAllByProcessInstanceId` (идемпотентно).
  - Guards: `pi`/`stepId` blank → no-op.
- `service/TaskEventService.applyProcessEvent` (канонический 6-арг
  метод): **после** append состояния (т.е. **после** early return
  дедупликации по `sourceEventId` — повторная доставка трекер **не
  повторяет**) и только при непустом `pi`:
  - `STARTED` + непустой `taskDefinitionKey` → `recordStarted(pi,
    taskDefinitionKey, taskName, clock.instant())`;
  - `COMPLETED` + непустой `taskDefinitionKey` → `recordCompleted(pi,
    taskDefinitionKey)`;
  - `PROCESS_COMPLETED` → `clearProcess(pi)`;
  - прочие (`TASK_*`, `STARTED`/`COMPLETED` без `taskDefinitionKey`) —
    трекер не меняют.
  Инжект `ActiveStepRepository`/`ActiveStepService` в конструктор
  (существующая логика метода — без изменений).
- **Unit-тесты**:
  - новый `ActiveStepServiceTest`: insert → `activeCount=1`, `startedAt`;
    повторный `recordStarted` → `activeCount=2`, `startedAt` не сбрасывается;
    `recordCompleted` → 1 → 0 → строка удалена; `recordCompleted` без
    строки → no-op; `clearProcess` → пусто; blank-guards.
  - `TaskEventServiceTest` — обновить конструктор + новые кейсы:
    `STARTED` → строка в трекере; `COMPLETED` → строка снята;
    `PROCESS_COMPLETED` → все строки `pi` сняты; **дедупликация
    (`sourceEventId` повтор) → трекер НЕ повторяется**; `pi=null` →
    трекер не трогается; `STARTED` без `taskDefinitionKey` → не трогается.
- **DoD**: unit-тесты зелёные; идемпотентность счётчика подтверждена.

### T-03. `ProcessEngineClient` + конфигурация (ADR-001)

- Новый `client/ProcessEngineClient` (конструктор-DI): `RestClient`
  (spring-web, 0 новых зависимостей), base URL/таймауты из
  `TaskProperties.Engine`; метод
  `completeStep(String pi, String stepId, String stepName)` →
  типизированный результат `record EngineCompleteResult` (либо enum +
  поле): `OK` / `INSTANCE_NOT_FOUND` / `STEP_NOT_FOUND` /
  `ENGINE_ERROR(int status, String message)` / `UNAVAILABLE(String
  message)`.
  - Запрос: `POST {base}/api/v1/processes/{pi}/steps/complete`,
    `Content-Type: application/json`, тело `{"step":{"id":"…",
    "name":"…"}}` (`step.name` — только если непусто, контракт TASK-012);
  - 204 → `OK`; 404 → разбор `ApiError.message` по формулировкам TASK-012
    («Активный инстанс процесса не найден…» → `INSTANCE_NOT_FOUND`,
    «Активный шаг с id … не найден…» → `STEP_NOT_FOUND`; **нераспознанный
    404 → `STEP_NOT_FOUND`** — robust, R10); 400/5xx → `ENGINE_ERROR`;
    `ResourceAccessException`/таймаут → `UNAVAILABLE`.
  - Логи: DEBUG запрос (pi, stepId); WARN ошибки (без PII).
- `TaskProperties`: `+` подгруппа `Engine` (`baseUrl` default
  `http://localhost:8082`, `connectTimeout` default `5s`, `readTimeout`
  default `10s`) — конвенция `@ConfigurationProperties` (без `@Value`).
- `application.yml`: `+ process-model.engine.*` (env
  `PROCESS_MODEL_ENGINE_BASE_URL` для `baseUrl`).
- **Unit-тесты** (`ProcessEngineClientTest`): фейковый HTTP-сервер (JDK
  `com.sun.net.httpserver.HttpServer` в test scope — 0 зависимостей) на
  свободном порту: 204 → `OK` + тело запроса ровно `{"step":{"id","name"}}`
  (path `/api/v1/processes/{pi}/steps/complete`); 404 с каждым сообщением
  TASK-012 → соответствующий исход; 400/500 → `ENGINE_ERROR`; закрытый
  порт → `UNAVAILABLE`; `stepName=null` → в теле нет `name`.
- **DoD**: unit-тесты зелёные; контекст стартует без доступного движка
  (ленивый вызов).

### T-04. `CompleteStepService` + endpoint + DTO `hasActiveStep` + exceptions (ADR-003/004)

- Новый `service/CompleteStepService` (конструктор-DI: `TaskRepository`,
  `ActiveProcessStepRepository`/`ActiveStepService`,
  `ProcessEngineClient`, `TaskStateRepository`, `Clock`):
  1. `TaskNotFoundException` (404) при отсутствии задачи;
  2. `pi == null` → `TaskNotInProcessException` (409);
  3. `findFirstByProcessInstanceIdOrderByStartedAtAscIdAsc(pi)` пусто →
     `TaskHasNoActiveStepException` (409);
  4. `processEngineClient.completeStep(pi, stepId, stepName)`;
  5. маппинг: `OK` → 200 + `Task` (INFO-логи); `INSTANCE_NOT_FOUND` →
     **самоисцеление** `clearProcess(pi)` + `TaskHasNoActiveStepException`
     (409, сообщение «Процесс уже завершён или удалён: {pi}»);
     `STEP_NOT_FOUND` → **самоисцеление** `deleteByProcessInstanceIdAnd
     StepId(pi, stepId)` + `TaskHasNoActiveStepException` (409, «Шаг уже
     завершён: {pi}»); `ENGINE_ERROR` → `EngineResponseException` (502);
     `UNAVAILABLE` → `EngineUnavailableException` (503).
  HTTP-вызов — вне БД-транзакции (чтение → commit → HTTP → при 404 —
  своя write-транзакция), design §6.
- Новые exception-классы (`exception/`, стиль существующих):
  `TaskNotInProcessException`, `TaskHasNoActiveStepException`,
  `EngineUnavailableException`, `EngineResponseException`;
  `GlobalExceptionHandler`: +4 обработчика (409/409/503/502, рус.
  сообщения, единый `ApiError`); существующие — без изменений.
- `dto/Task`: `+ Boolean hasActiveStep` (существующие поля без изменений;
  на входе игнорируется, как `launchable`); `domain/Task.toDto` —
  сигнатура `toDto(boolean launchable, boolean hasActiveStep)`.
- `service/TaskService`: вычисление `hasActiveStep = pi != null &&
  existsByProcessInstanceId(pi)` (`getTask`, `associateProcess`),
  `existsByProcessInstanceIdIn(pis)` (`listTasks` — 3-й запрос на
  страницу, без N+1), `createTask` → `false`; остальные методы — без
  изменений.
- `controller/TaskController`: `+ @PostMapping("/{id}/complete-step")`
  (без тела) → `CompleteStepService` → 200 `Task`; 7 существующих
  эндпоинтов — без изменений.
- **Unit-тесты**:
  - новый `CompleteStepServiceTest` (mock-репозитории/клиент): 200-кейс
    (выбран первый по `startedAt`, переданы правильные `stepId`/`stepName`);
    404 (нет задачи); 409 (pi null); 409 (трекер пуст); `INSTANCE_NOT_FOUND`
    → deleteAll + 409; `STEP_NOT_FOUND` → delete строки + 409;
    `ENGINE_ERROR` → 502; `UNAVAILABLE` → 503.
  - `GlobalExceptionHandlerTest` — +4 обработчика; `TaskControllerTest` —
    новый endpoint (200 + DTO; делегирование); `TaskServiceTest` /
    `TaskDtoTest` — новое поле `hasActiveStep` (вычисление, маппинг,
    `createTask` → `false`).
- **DoD**: unit-тесты зелёные; контракт §5 design (таблица кодов) и DTO
  §5.2 выполнены; git diff `process-engine/**` — пустой.

---

## DevOps / менеджер (Q-ARCH-01)

### T-05. `docker-compose.yml` — 1 строка env (ADR-001)

- Сервис `process-model` → `environment`:
  `PROCESS_MODEL_ENGINE_BASE_URL: http://process-engine:8082`.
- Остальное (depends_on, healthchecks, тома) — без изменений.
- **Зона**: docker-compose.yml не входит в зону разработчика (AGENTS.md) →
  выполняет devops по решению менеджера либо менеджер выдаёт точечное
  исключение (Q-ARCH-01). Локальная разработка (без Docker) не зависит от
  строки (дефолт `http://localhost:8082`).
- **DoD**: `docker compose config` валиден; на стенде клик → 200 (ручной
  сценарий, delivery).

---

## Frontend (frontend-разработчик — process-ui/frontend)

### T-06. Кликабельная ячейка «Состояние» + обработчик клика (FR-01/04/05, DEC-001..003)

- `types/task.ts`: `Task` `+ hasActiveStep: boolean` (документировать:
  системное поле process-model; отсутствие в JSON → не кликабельно).
- `api/tasksApi.ts`: `+ completeStep(id: string): Promise<Task>` —
  `POST ${TASKS_URL}/${encodeURIComponent(id)}/complete-step`, **без
  тела**, `headers: { Accept: 'application/json' }`, `parseResponse<Task>`
  (ошибки — существующий `ApiError`/`checkResponse`).
- `components/LaunchControl.tsx` (или вынесенная ячейка при сохранении
  структуры/именования конвенции): аргументы `+ task` (или
  `processInstanceId`/`hasActiveStep`), `completing: boolean`,
  `onCompleteStep(taskId)`; рендер «Состояния»:
  - кликабельно (`processInstanceId !== null && hasActiveStep === true` &&
    `!completing`) → `<button type="button" className="state-action"
    title="Закончить текущий шаг процесса" aria-label=…>` с текстом
    состояния; клик → `onCompleteStep(taskId)`;
  - `completing` → та же кнопка `disabled` (приглушение);
  - иначе → обычный `<span className="state-text">` (как сейчас).
  Иконка «Запуск» — без изменений (`launchable` ↔ `processInstanceId ==
  null` — взаимоисключение с кнопкой).
- `App.tsx`: `+ const [completingTaskId, setCompletingTaskId] =
  useState<string | null>(null)`; `onCompleteStep(taskId)`:
  - записать `prevState`/`prevHasActiveStep` строки задачи (из
    `page.content`); `setError(null)`; `setCompletingTaskId(taskId)`;
  - `await completeStep(taskId)`;
  - при успехе — **ожидание смены** (design §10): цикл ≤10 итераций ×
    1000 мс: `listTasks(currentPage, PAGE_SIZE)` → искать строку
    `taskId` → останов при `entry.currentState.state !== prevState`
    ИЛИ `entry.task.hasActiveStep !== prevHasActiveStep`; после —
    `setPage(result)` (финальный refresh);
  - при ошибке — `setError(err instanceof Error ? err.message : 'Не удалось
    завершить шаг процесса')` (существующий error-блок), `setPage`
    **не** сбрасывать;
  - `finally` — `setCompletingTaskId(null)`.
- `styles.css`: `+ .state-action` (курсор pointer, hover-подчёркивание/
  цвет — аффорданс кнопки) + состояние `:disabled` (opacity).
- **Проверка**: `npm run build`, `npx tsc --noEmit` (тест-раннер на
  фронтенде не настроен — vitest не добавляется, NFR-02); ручной сценарий
  на Docker-стенде (клик → шаг завершён → состояние обновилось;
  «СОЗДАНА»/«ЗАВЕРШЕНО» — не кликабельны; ошибка → баннер).
- **DoD**: контракт §5/§10 design выполнен; кликабельность — ровно
  `processInstanceId !== null && hasActiveStep === true`; в полёте —
  только эта ячейка заблокирована.

---

## Testing (тестировщик)

### T-07. Новые IT process-model (сквозные сценарии; `*IT.java`, зона тестировщика)

Стек — конвенции существующих IT (`@SpringBootTest(RANDOM_PORT)` +
`@DynamicPropertySource` временная файловая H2 + JDK `HttpClient`;
`@EmbeddedKafka(partitions = 1, topics = "task-events")` там, где нужны
события). Новые IT **не затрагивают** process-engine (его IT — без
изменений, AC-06).

**`ActiveStepTrackingIT`** (FR-03, ADR-002/004; `@EmbeddedKafka`):

- `STARTED` (node-level, `taskDefinitionKey`/`taskName`/`pi`) →
  `hasActiveStep=true` в `GET /api/v1/tasks/{id}` и в `GET /api/v1/tasks`
  (`TaskEntry.task.hasActiveStep`);
- `COMPLETED` того же шага → `hasActiveStep=false`;
- две ветки (`stepA` `STARTED` → `stepB` `STARTED`) → `true`; `COMPLETED`
  `stepA` → `true` (остался `stepB`); `COMPLETED` `stepB` → `false`;
- `PROCESS_COMPLETED` при активных шагах → `false` (все строки сняты);
- **дедупликация**: повторная публикация `STARTED` с тем же
  `CloudEvent.id` → `hasActiveStep` без дубля (проверить через
  последующий единственный `COMPLETED` → `false`, т.е. `activeCount=1`);
- **цикл**: `STARTED` `X` → `COMPLETED` `X` → `STARTED` `X` → снова `true`;
- задача без процесса (`pi == null`) → `hasActiveStep=false` всегда.

**`TaskCompleteStepApiIT`** (FR-02/FR-05, ADR-001/003/005; фейковый
движок — JDK `com.sun.net.httpserver.HttpServer` на свободном порту,
property `process-model.engine.base-url=http://127.0.0.1:{port}`):

- **200 + правильное тело**: задача (создана REST), `associateProcess`
  (`POST /{id}/process`), `STARTED` (embedded Kafka, `stepId`/`stepName`/
  `pi`) → `POST /api/v1/tasks/{id}/complete-step` → **200** `Task`;
  фейковый движок фиксирует: path
  `/api/v1/processes/{pi}/steps/complete`, метод POST, тело
  `{"step":{"id":"<stepId>","name":"<stepName>"}}` (ровно);
- **первый по `startedAt`** (ADR-005): два `STARTED`
  (`stepA` раньше, `stepB` позже — разные `eventId`) → клик → в теле
  движка `step.id == "stepA"`;
- **404** — несуществующий UUID задачи;
- **400** — не-UUID в пути (существующий обработчик);
- **409** — задача без процесса (`pi == null`);
- **409** — задача привязана, но событий не было (трекер пуст);
- **409 + самоисцеление** — фейковый движок отвечает 404 «Активный
  инстанс процесса не найден: …» → ответ 409; после —
  `hasActiveStep=false` (строки `pi` очищены); повторный клик → 409
  «активный шаг не найден» (без вызова движка);
- **409 + самоисцеление** — 404 «Активный шаг с id … не найден…» → 409;
  `hasActiveStep=false` по этому шагу (остальные шаги `pi` — не
  затронуты: кейс с 2 ветками);
- **503** — `base-url` на закрытый порт → 503 + `ApiError.message`
  «Движок процессов временно недоступен»;
- **502** — фейковый движок 500 → 502;
- **идемпотентность/гонка**: последовательный повтор клика после «успеха»
  (движок 204, но трекер уже очищен событиями `COMPLETED`) → 409,
  движок второй раз **не** вызывается (счётчик запросов фейка);
- **нерегрессия**: существующие 7 эндпоинтов `/api/v1/tasks` —
  ассерты кодов/тел без изменений (покрыто существующими IT — T-08).

**Обновление существующих IT**: не требуется — расширение DTO
аддитивное (новые ассерты — только в новых IT); при обнаружении
зависимости тестов от полного JSON-схемного сравнения `Task` — точечная
поправка в рамках T-07 (фиксировать в changes/testing-репорте).

**DoD**: все новые IT зелёные (`mvn -pl process-model -B verify`),
покрытие AC-01..AC-05 зафиксировано в репорте.

### T-08. Финальная регрессия и вердикт (AC-05, AC-06, NFR-01..06)

- `./mvnw -B verify` (все модули: unit + IT process-gateway/process-ui/
  process-model/process-engine) — BUILD SUCCESS;
- `npx tsc --noEmit` + `npm run build` (process-ui/frontend) — без ошибок;
- **нерегрессия**: git diff `process-engine/**` — **пустой**;
  `process-gateway/**` — **пустой**; все существующие IT process-model
  (`TaskApiIT`, `TaskProcessLinkIT`, `TaskEventConsumerIT`, `TaskListIT`,
  `PersistenceIT`) и process-engine (включая TASK-012 «закончить шаг»
  REST/топик) — зелёные без изменений;
- git diff `pom.xml`* и `package.json` — 0 новых зависимостей (NFR-02);
- `docker-compose.yml` — ровно 1 строка (T-05, Q-ARCH-01);
- **DoD/вердикт**: тест-репорт с покрытием AC-01..06; дефекты — `DEF-…`
  в `03-testing`.

---

## Критерии готовности задачи (сводно)

- `./mvnw -B verify` — BUILD SUCCESS (NFR-01/AC-05);
- `npx tsc --noEmit`, `npm run build` — без ошибок (AC-05);
- git diff: `process-engine/**` — 0; `process-gateway/**` — 0;
  `pom.xml`* / `package.json` — 0 новых зависимостей (NFR-02/04);
- `docker-compose.yml` — 1 строка (T-05);
- клик UI → движок получает **конкретный** `step.id`/`step.name` для
  `processInstanceId` (AC-02); после успешного клика — не кликабельно
  (DEC-003);
- артефакты раундов development/frontend/testing заполнены.
