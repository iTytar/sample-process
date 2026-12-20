# Changes: TASK-013 — DEVELOPMENT (backend), round-01

Зона: `process-model/src/main/**`, `process-model/src/test/**` (unit, без `*IT.java`).
`pom.xml` — **0 изменений** (0 новых зависимостей, NFR-02). `process-engine/**`,
`process-gateway/**`, `process-ui/**` — не трогать.

## Файлы (git-статус → изменение)

| Файл (process-model/src/…) | Статус | Что изменено | Зачем | Задача |
|---|---|---|---|---|
| `main/.../domain/ProcessStep.java` | **новый** | JPA-сущность: таблица `process_step` (id UUID PK, `process_instance_id` + `step_id` UNIQUE, `step_name` VARCHAR(255) nullable, `active_count` INT, `started_at`, `updated_at`), индекс по `process_instance_id` | Трекер активных шагов (ADR-002) | T-01 |
| `main/.../repository/ProcessStepRepository.java` | **новый** | `findByProcessInstanceIdAndStepId`, `findFirstByProcessInstanceIdOrderByStartedAtAscIdAsc`, `@Modifying(clearAutomatically=true)` `incrementActiveCount`/`decrementActiveCount`, `deleteByProcessInstanceIdAndStepId`, `deleteAllByProcessInstanceId` | CRUD трекера; `clearAutomatically` — чтобы в той же транзакции после инкремента/декремента `firstActiveStep` видел свежие данные | T-01 |
| `main/.../service/ProcessStepService.java` | **новый** | `recordStarted` (нет строки → insert count=1; есть → `incrementActiveCount`; unique-конфликт при параллельном insert → повтор как инкремент; blank pi/stepId → no-op; blank stepName → null), `recordCompleted` (нет строки → no-op + DEBUG; count>1 → decrement; count=1 → decrement + delete), `clearProcess`, `removeStep`, `firstActiveStep`; blank-guards во всех | Счётчик активных задач на шаг, multi-instance (ADR-002); self-heal-операции для T-04 | T-02 |
| `main/.../domain/TaskState.java` | изменён | +колонка `state_id` VARCHAR(255) nullable (ddl-auto=update); конструкторы → `(task, stateId, state, startedAt, seq[, sourceEventId])`; `toDto`/`fromDto` — `state` как `dto.ProcessStep{stateId, state}` | Единый тип состояния `ProcessStep{id, name}` (ADR-006); legacy-записи — `state_id = null` (R12) | T-02 |
| `main/.../service/TaskEventService.java` | изменён (переписан) | Конструктор +`ProcessStepService`. Новая state-машина (ADR-006 §3): STARTED(+key) → `{key, taskName ?? "! " + key}` + `recordStarted`; COMPLETED(+key) → `recordCompleted` + `firstActiveStep` → `{stepId, stepName ?? "! " + stepId}` либо `{undefined, «НЕ ОПРЕДЕЛЕНО»}`; PROCESS_COMPLETED → `{completed, «ЗАВЕРШЕНО»}` + `clearProcess`; TASK_*/прочие → `{unknown, "! " + key}`, трекер не трогает. Дедупликация по `sourceEventId` → early return **до** трекера и append (NFR-06, ADR-002). `truncateState` → 100 (лимит колонки `state`), stepName → 255 (лимит колонки трекера). blank `pi` → трекер не трогает (guard). Сохранён 5-арг overload (`taskName = null`) | Состояние задачи из события движка = реальный шаг (DEC-005), трекер для кликабельности (ADR-002/005) | T-02 |
| `main/.../TaskProperties.java` | изменён | +`public static final` системные id: `STATE_ID_INITIAL="initial"`, `STATE_ID_UNDEFINED="undefined"`, `STATE_ID_COMPLETED="completed"`, `STATE_ID_UNKNOWN="unknown"` (ADR-006 §1, не конфигурируются); +подгруппа `Engine` (`baseUrl`, `connectTimeout=5s`, `readTimeout=10s`) | Системные id состояний; конфигурация REST-канала (DEC-019 — без отдельного config-пакета) | T-02, T-03 |
| `main/.../client/ProcessEngineClient.java` | **новый** | `RestClient` + `SimpleClientHttpRequestFactory` (таймауты из `TaskProperties.Engine`); `POST {base}/api/v1/processes/{pi}/steps/complete`, тело `{"step":{"id","name"}}` (контракт TASK-012; `comment` не передаётся); маппинг: 204 → `OK`; 404 + маркер «инстанс процесса не найден» → `INSTANCE_NOT_FOUND`; **любой другой/нераспознанный 404** (вкл. неразparsable-тело) → `STEP_NOT_FOUND` (R10 — безопасное самоисцеление); прочие 4xx/5xx → `ENGINE_ERROR(httpStatus)`; `ResourceAccessException` → `UNAVAILABLE`; ObjectMapper — автоконфиг `tools.jackson.databind.ObjectMapper` (Jackson 3, как в `TaskEventConsumer`) | Канал модель → движок (ADR-001); 0 новых зависимостей (spring-web уже в BOM) | T-03 |
| `main/.../client/EngineOutcome.java` | **новый** | `record (Kind kind, Integer httpStatus)`, `Kind {OK, INSTANCE_NOT_FOUND, STEP_NOT_FOUND, ENGINE_ERROR, UNAVAILABLE}` + статические фабрики (`ok()`, `instanceNotFound()`, `stepNotFound()`, `engineError(int)`, `unavailable()`) | Различение исходов REST-вызова; http-код — для сообщения 502 «…(код N)» (ADR-001). *Documented deviation:* дизайн задаёт только исходы, носитель кода — решение реализации | T-03 |
| `main/.../dto/ProcessStep.java` | **новый** | `record (String id, String name)` | REST-форма состояния задачи/шага (ADR-006 §6) | T-04 |
| `main/.../dto/TaskState.java` | изменён | `state: @NotNull @Valid ProcessStep` (вместо `String`) | Новое тело `PUT /state` и ответы с историей (ADR-006 §6) | T-04 |
| `main/.../dto/Task.java` | изменён | `launchable` → **`acknoledged`** (чистое переименование, DEC-006; boxed `Boolean`, логика без изменений) | Переименование флага (REV-3) | T-04 |
| `main/.../domain/Task.java` | изменён | `toDto(boolean acknoledged)` (параметр переименован; acknoledged — вычисляемое, в сущности не хранится) | DEC-006/ADR-006 §4 | T-04 |
| `main/.../service/TaskService.java` | изменён (переписан) | `isAcknoledged(stateId, pi)` = `stateId != null && "initial".equals(stateId) && pi == null` (ADR-006 §4, legacy `state_id=null` → false, R12); `createTask` → начальная запись `{initial, process-model.task.initial-state}` (id — константа, name — из конфига); `changeState` → новое тело `{"state":{"id"(опц., 1..255), "name"(обяз., trim, ≤100)}}`, `seq = max+1`, трекер активных шагов **не трогает**; `getTask`/`getHistory`/`getCurrentState`/`associateProcess`/`listTasks` → `acknoledged` | Логика acknoledged по `stateId` (REV-3), начальная запись, ручная смена состояния | T-04 |
| `main/.../service/CompleteStepService.java` | **новый** | `completeStep(id)`: 404 задача; `pi == null` → 409 `TaskNotInProcessException`; `firstActiveStep(pi)` пусто → 409 `TaskHasNoActiveStepException(taskId)`; REST: `INSTANCE_NOT_FOUND` → `clearProcess(pi)` + 409 «Процесс уже завершён или удалён: {pi}»; `STEP_NOT_FOUND` → `removeStep(pi, stepId)` + 409 «Шаг уже завершён: {pi}» (self-healing, design §8); `ENGINE_ERROR` → 502 (с кодом движка); `UNAVAILABLE` → 503; OK → `task.toDto(false)` (pi != null ⇒ не acknoledged). Без собственного `@Transactional`: чтение — через репозиторий, HTTP — вне DB-транзакции, self-heal — через `ProcessStepService` (ADR-001/003) | Эндпоинт `POST /{id}/complete-step` (ADR-003/005) | T-04 |
| `main/.../exception/TaskNotInProcessException.java` | **новый** | 409, «У задачи нет запущенного процесса» | AC-02 (FR-03) | T-04 |
| `main/.../exception/TaskHasNoActiveStepException.java` | **новый** | 409; конструктор `(UUID taskId)` → «Активный (ожидающий) шаг не найден: задача {id}»; конструктор `(String message)` → self-heal-сообщения | AC-03 + self-healing (design §8); переиспользование класса сохраняет «ровно 4 exception-класса + 4 обработчика» | T-04 |
| `main/.../exception/EngineResponseException.java` | **новый** | 502, «Движок процессов вернул ошибку (код {N})», `getHttpStatus()` | ADR-001 (кодовый срез 502) | T-04 |
| `main/.../exception/EngineUnavailableException.java` | **новый** | 503, «Движок процессов временно недоступен» | ADR-001 | T-04 |
| `main/.../exception/GlobalExceptionHandler.java` | изменён | +4 `@ExceptionHandler`: `TaskNotInProcessException` → 409, `TaskHasNoActiveStepException` → 409, `EngineResponseException` → 502, `EngineUnavailableException` → 503; javadoc таблицы кодов | Единый обработчик, русский текст + `ApiError` (конвенция) | T-04 |
| `main/.../controller/TaskController.java` | изменён | +`CompleteStepService` в конструкторе (DI); `POST /{id}/complete-step` → 200 `Task` (без тела); javadoc `PUT /state` — новое тело | Эндпоинт завершения шага (ADR-003); тонкий контроллер | T-04 |
| `main/resources/application.yml` | изменён | +`process-model.engine.*`: `base-url` (`PROCESS_MODEL_ENGINE_BASE_URL`, дефолт `http://localhost:8082`), `connect-timeout: 5s`, `read-timeout: 10s`; комментарий `initial-state` — это ИМЯ, id — константа | Конфигурация REST-канала (ADR-001, R9) | T-03 |

## Unit-тесты (`src/test`, только `*Test.java`)

| Файл (process-model/src/test/…) | Статус | Что изменено | Зачем | Задача |
|---|---|---|---|---|
| `.../service/ProcessStepServiceTest.java` | **новый** (17) | insert/increment, blank stepName → null, no-op на blank pi/stepId, unique-конфликт → повтор как инкремент; decrement (count 2→1 без удаления, 1→0 + delete), no-op без строки/blank; `clearProcess`, `removeStep`; `firstActiveStep` (делегирование, blank pi → empty) | DoD T-02; ADR-002 | T-02 |
| `.../service/TaskEventServiceTest.java` | переписан (19) | Новая state-машина: STARTED → `{key, name}` (+`recordStarted`), без имени → `{key, "! " + key}`; COMPLETED → остаточный шаг `{stepB, …}` / без остатка → `{undefined, «НЕ ОПРЕДЕЛЕНО»}`; PROCESS_COMPLETED → `{completed, «ЗАВЕРШЕНО»}` + `clearProcess`; TASK_* → `{unknown, "! " + key}`, трекер не трогает; дедупликация → трекер и история не повторяются; blank/null `pi` → трекер не трогает; `seq = max+1`/1; 404; резервная запись `pi`; 5-арг overload | DoD T-02; ADR-006 §3, ADR-002, NFR-06 | T-02 |
| `.../client/ProcessEngineClientTest.java` | **новый** (10) | Фейковый движок — JDK `HttpServer` (0 новых зависимостей): 204 → OK (+путь/метод контракта TASK-012); тело ровно `{"step":{"id","name"}}` (без `comment`); null-имя → JSON null; 404 instance-маркер → INSTANCE_NOT_FOUND; 404 step-сообщение → STEP_NOT_FOUND; 404 нераспознанный/неразparsable → STEP_NOT_FOUND (R10); 500/400 → ENGINE_ERROR (http-код сохранён); мёртвый порт → UNAVAILABLE | DoD T-03; ADR-001, R10 | T-03 |
| `.../service/CompleteStepServiceTest.java` | **новый** (10) | 200 (цель клика — первый активный шаг, id/имя в движок, `acknoledged=false`); 404; 409 нет процесса; 409 пустой трекер; 404-инстанс → `clearProcess` + 409; 404-шаг → `removeStep` + 409; 502 (сообщение + сохранение кода); 503; null-имя шага передаётся движку | DoD T-04; ADR-003/005, design §8 | T-04 |
| `.../service/TaskServiceTest.java` | переписан (30) | `acknoledged` по `stateId`: `{initial}` + `pi=null` → true; `{undefined}`/`{stepA}`/`state_id=null` → false; `{initial}` + `pi!=null` → false; `createTask` → `{initial, <initial-state>}`, `seq=1`; `changeState` → новое тело, `state_id` из тела/null, trim+обрезка 100, системные поля из запроса игнорируются, трекер не трогает, UNIQUE(seq) пробрасывается; `getHistory`/`getCurrentState`/`listTasks`/`associateProcess` | DoD T-04; ADR-006 §4/§6, DEC-006 | T-04 |
| `.../controller/TaskControllerTest.java` | изменён (12) | +`completeStep` делегирование (без тела) + проброс 6 исключений; `PUT /state` — новое тело (id опционален/null); `associateProcess` | Тонкий контроллер, ADR-003/006 §6 | T-04 |
| `.../exception/GlobalExceptionHandlerTest.java` | изменён (7) | +409 `TaskNotInProcessException`, +409 `TaskHasNoActiveStepException` (оба сообщения: по taskId и self-heal), +502 `EngineResponseException`, +503 `EngineUnavailableException` | Маппинг кодов (design §7.3) | T-04 |
| `.../domain/TaskDtoTest.java` | изменён (12) | `acknoledged` (rename, boxed null — DEC-009/DEF-001); round-trip; process-поля | DEC-006, ADR-006 §4 | T-04 |
| `.../domain/TaskStateDtoTest.java` | изменён (10) | Маппинг `ProcessStep{id, name}` в обе стороны; `state_id = null` (legacy); `sourceEventId` не выводится (NFR-05); round-trip | ADR-006, ADR-008 | T-04 |
| `.../kafka/TaskEventConsumerTest.java` | изменён | Форма state в стабах — `ProcessStep` (форма `TaskState` DTO/сущности изменилась). **В коммит — «мостовая» версия** (HEAD + только 5 shape-правок, 11 тестов): taskName-тесты TASK-010 (2 шт.) остались в working tree (13 тестов) — они зависят от незакоммиченного `TaskEventConsumer` TASK-010 (см. self-check.md) | Обратная совместимость unit-тестов с новым `TaskState` | T-04 |

**Итого unit:**
- working tree: **143 теста, 0 failures, 0 errors** (`./mvnw -B -pl process-model -am test`);
- коммит-снапшот (HEAD + мои файлы, проверено в git-worktree): **139 тестов, 0 failures, 0 errors**.

## Примечания по зонам и «чужим» hunk'ам

1. **`TaskEventConsumerIT.java` (`*IT.java`) — Я НЕ ТРОГАЛ.** В diff файла (346 строки) 0 маркеров
   TASK-013 (`acknoledged`/`ProcessStep`/`complete-step`) — это **предшествующие незакоммиченные
   правки TASK-010** (taskStatus→taskName, ревизия round-03). Для компиляции тестов моих правок
   не потребовалось (IT используют JSON-ассерты + `TaskEventPayload`). Файл в коммит **не
   включён**; финальное приведение IT под новый контракт — за тестировщиком (T-07).
2. **Микс TASK-010 hunk'ов в моих файлах** (git-механика: коммит идёт по файлам, а не по
   hunk'ам; разнесение `git add -p` не выполнено — см. self-check.md):
   - `TaskProperties.java` — чужой hunk: javadoc taskStatus→taskName;
   - `application.yml` — чужие hunks: блок `logging.level.*` (env-переменные, TASK-010/devops);
   - `TaskEventService.java` — чужой hunk: параметр `taskName` в `applyProcessEvent` (TASK-010
     T-05/T-06 — моя state-машина построена на нём, откат невозможен без сломки working tree);
   - `TaskEventServiceTest.java` / `TaskEventConsumerTest.java` — чужие тесты/стабы taskName
     ( TASK-010), сохранены в моих переписанных версиях.
3. **В коммит НЕ включены** чистые TASK-010 файлы: `main/.../event/TaskEventPayload.java`,
   `main/.../kafka/TaskEventConsumer.java`, `test/.../TaskEventConsumerIT.java`,
   `test/.../event/TaskEventPayloadTest.java`, всё `process-engine/**`, root-файлы
   (`.gitignore`, `.opencode/**`, `opencode.jsonc`, `docker-compose.yml`), `artifacts/TASK-010/**`.
4. **ИТ-компильруемость**: `./mvnw -B -pl process-model -am test` включает `test-compile`
   всех test-исходников (вкл. `*IT.java`) → BUILD SUCCESS, IT компилируются без изменений.
