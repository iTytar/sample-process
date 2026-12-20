# Review: TASK-013 — ARCHITECTURE_REVIEW, round-01

- Роль: architect
- Шаг: ARCHITECTURE_REVIEW (round-01)
- Дата: 2026-12-20
- Основание: `design.md` (рев. 3), `tasks.md` (T-01..T-08, рев. 3),
  ADR-001 (р.1), ADR-002 (р.2), ADR-003 (р.2), ADR-004 (superseded),
  ADR-005 (р.2), ADR-006 (р.2 по DEC-006), `00-intake/requirements.md`
  (FR-01..05, NFR-01..06, AC-01..06), `decisions.md` (DEC-001..007)
- Проверены: код process-model (main + unit), process-ui/frontend,
  `docker-compose.yml`, артефакты `02-development/round-01/`
  (plan/changes/self-check/step.json), `02-frontend/round-01/` (T-06),
  `00-devops/round-01/` (T-05), git-статус по коммитам
  `472f0ad` (DEV_OPS), `1c4759d` (FRONTEND), `d2489cf` (DEVELOPMENT),
  `eb02dbc` (сводный)

## Вердикт

**APPROVED** — реализация соответствует design рев. 3 и ADR-001..006.
Нарушений (violations), требующих REWORK, нет. Три осознанные
отклонения разработчика (§5) приняты: (а) как совместимое с дизайном
решение, (б)/(в) — как git-механика (не дефект). IT не прогонялись
(T-07/T-08 — зона тестировщика, допустимо для данного шага); готовность
T-07 проверена — всё необходимое на месте (§8).

---

## 1. Покрытие требований

| Требование | Покрытие | Статус |
|---|---|---|
| FR-01 (кликабельна только при процессе + активном шаге) | `LaunchControl.tsx`: `isProcessStep = processInstanceId !== null && currentState.id !== null && !SYSTEM_STATE_IDS.includes(currentState.id)` → `<button class="state-action">`; иначе `<span class="state-text">`. Сигнал — из состояния `ProcessStep` (ADR-006 §5; ADR-004 superseded — отдельного флага `hasActiveStep` нет) | ✅ |
| FR-02 (клик → конкретный шаг конкретного процесса) | `CompleteStepService.completeStep`: цель — `firstActiveStep(pi)` (`startedAt ASC`, ADR-005) → `ProcessEngineClient.completeStep(pi, stepId, stepName)` → `POST /api/v1/processes/{pi}/steps/complete`, тело ровно `{"step":{"id","name"}}` (контракт TASK-012, `comment` не передаётся) | ✅ |
| FR-03 (модель отслеживает активные шаги по task-events, идемпотентно) | Трекер `ProcessStep`/`process_step` (ADR-002): `recordStarted`/`recordCompleted`/`clearProcess`, `activeCount` (multi-instance), атомарные `@Modifying` JPQL; дедупликация по `sourceEventId` — early return **до** трекера и append (NFR-06); состояние задачи = `ProcessStep{id, name}` (ADR-006 §3) | ✅ |
| FR-04 (после клика не кликабельно: в полёте и в обновлённом) | UI: `completingTaskId` (per-задача busy) → кнопка `disabled`; после 200 — опрос `listTasks` ≤10 × 1 s по `state.id` **и** `state.name`; кликабельность пересчитывается из состояния (`{completed,…}`/`{undefined,…}` → текст; следующий шаг → кнопка) | ✅ |
| FR-05 (ошибки видимы; бездействие молча отсутствует) | Backend: 404/400/409×3/502/503 (таблица design §5.1) + `ApiError`; UI: `setError(err.message)` в существующий error-блок, `setPage` не сбрасывается, повторный клик возможен; self-healing по 404 движка (design §8) | ✅ |
| NFR-01 (сборка) | Unit: self-check — 143/143 (working tree), 139/139 (коммит-снапшот); frontend `tsc` 0 / `build` SUCCESS. Полный `mvn verify` + IT — T-08 (тестировщик); повторная сборка в роли архитектора не выполнялась (нет прав на запуск; зона — тест) | ✅ (итоговая — T-08) |
| NFR-02 (0 зависимостей) | `git diff 869dbaa..eb02dbc -- pom.xml process-*/pom.xml package.json package-lock.json` — **пусто**; `RestClient`/`SimpleClientHttpRequestFactory` — spring-web (уже в BOM), `ObjectMapper` — автоконфиг (Jackson 3), `HttpServer` в тестах — JDK | ✅ |
| NFR-03 (gateway без изменений) | `git diff 869dbaa..eb02dbc -- process-gateway/**` — **пусто**; путь `complete-step` под существующим `Path=/api/v1/**` → model; UI — relative-пути | ✅ |
| NFR-04 (контракт TASK-012 не меняется) | `git diff 869dbaa..eb02dbc -- process-engine/**` — **пусто**; клиент использует контракт как есть (ADR-001) | ✅ |
| NFR-05 (зоны) | Developer — `process-model/src/**` (0 изменений `pom.xml`; `*IT.java` не трогал — 0 маркеров TASK-013 в diff `TaskEventConsumerIT`); frontend — только `process-ui/frontend/**`; devops — `docker-compose.yml` + артефакты | ✅ |
| NFR-06 (идемпотентность/дедупликация) | Early return дедупликации до записей; атомарные счётчики; идемпотентные delete; unit `TaskEventServiceTest.deduplicationSkipsTrackerAndHistory` | ✅ |
| DEC-001 | Кликабельность — только `pi != null` + процессный (не-системный) `state.id` | ✅ |
| DEC-002 | UI id шага не знает; `completeStep(id)` — без тела; модель сама знает pi + шаг | ✅ |
| DEC-003 | busy-блокировка только кликнувшей строки; после обновления — по данным | ✅ |
| DEC-004 | Строка env внесена devops (T-05) | ✅ |
| DEC-005 п.1 | Сущность `ProcessStep` / таблица `process_step` (в унисон с DTO движка) | ✅ |
| DEC-005 п.2 | Состояние — `ProcessStep{id, name}`: `task_state.state` (name, 100) + новая `state_id` (255, nullable); `dto/TaskState.state: ProcessStep`; state-машина — таблица design §5.3 | ✅ |
| DEC-005 п.3 | Кликабельность — из состояния (константа `SYSTEM_STATE_IDS` в UI) | ✅ |
| DEC-006 | `launchable` → `acknoledged` — чистое переименование: `dto/Task.acknoledged` (boxed `Boolean`), `TaskService.isAcknoledged` (логика — `stateId == "initial" && pi == null`, без изменений), `Task.toDto(acknoledged)`, UI-тип/проп, передача `acknoledged={entry.task.acknoledged}`; кнопка «Запуск» — без изменений | ✅ |
| AC-01..AC-06 | Способы проверки — design §14. AC-01/02/03/04 — по коду unit+UI соответствуют; AC-05 — T-08; AC-06 — diff engine/gateway пустые, `Task` (DTO) изменён только переименованием (DEC-006), 5 IT обновит тестировщик (T-07 — ожидаемое следствие DEC-005, R13). Итоговое подтверждение — IT T-07/T-08 | ✅ (подтверждение IT — T-07/T-08) |

---

## 2. Проверка по задачам (детали)

### T-01 — `ProcessStep` + репозиторий — ✅
`domain/ProcessStep.java`: таблица `process_step`; `id` UUID (система);
`process_instance_id` VARCHAR(64) NOT NULL + индекс `ix_process_step_pi`;
`step_id` VARCHAR(255) NOT NULL; `step_name` VARCHAR(255) NULL;
`active_count` INT NOT NULL (инвариант ≥1 — конструктор/декремент);
`started_at`/`updated_at` NOT NULL; `UNIQUE(process_instance_id, step_id)`.
`ProcessStepRepository`: `findFirstByProcessInstanceIdOrderByStartedAtAscIdAsc`
(ADR-005), `findByProcessInstanceIdAndStepId`, атомарные `@Modifying`
`incrementActiveCount`/`decrementActiveCount` (декремент — с условием
`activeCount > 0`), `deleteByProcessInstanceIdAndStepId`,
`deleteAllByProcessInstanceId`. `clearAutomatically=true` — обосновано
(свежее чтение остаточного шага в той же транзакции) — приемлемо.

### T-02 — `ProcessStepService` + state-машина — ✅
- `recordStarted`: нет строки → insert `activeCount=1`/`startedAt=now`;
  есть → атомарный `+1` + последнее имя + `updatedAt`; unique-конфликт →
  повтор как инкремент (ADR-002); blank `pi`/`stepId` → no-op;
  blank `stepName` → `null`; тримминг 255.
- `recordCompleted`: нет строки → no-op + DEBUG (out-of-order, R3);
  декремент; счётчик ≤0 → delete.
- `clearProcess` — deleteAll (идемпотентно); `removeStep` — self-heal
  (WARN-лог).
- State-машина `TaskEventService.transitionFor` — по таблице
  design §5.3/ADR-006 §3: `STARTED`(+key) → `recordStarted` +
  `{key, taskName ?? "! " + key}`; `COMPLETED`(+key) → `recordCompleted`
  (сначала!) → остаточный `firstActiveStep` → `{stepId, stepName ??
  "! " + stepId}`, иначе `{undefined, «НЕ ОПРЕДЕЛЕНО»}`;
  `PROCESS_COMPLETED` → `clearProcess` + `{completed, «ЗАВЕРШЕНО»}`;
  `TASK_*`/прочие → `{unknown, "! " + key}`, трекер не трогает;
  дедупликация — early return **до** трекера и append; guards
  blank/null `pi` → трекер не трогает; `seq = max+1`; резервная запись
  `pi` — сохранена.
- `TaskState`: `+ state_id` (VARCHAR(255), nullable), `state` — name;
  `toDto`/`fromDto` — `ProcessStep{stateId, state}`.
- Системные id — константы `TaskProperties.STATE_ID_INITIAL/UNDEFINED/
  COMPLETED/UNKNOWN` (не конфигурируются, ADR-006 §1).

### T-03 — `ProcessEngineClient` + конфигурация — ✅
`RestClient` + `SimpleClientHttpRequestFactory` (таймауты из
`TaskProperties.Engine`: connect 5 s / read 10 s);
`POST {base}/api/v1/processes/{pi}/steps/complete`, тело
`{"step":{"id","name"}}` (record `CompleteStepRequest`, `comment` не
передаётся — NFR-04); исходы: 204 → `OK`; 404 + маркер «инстанс
процесса не найден» → `INSTANCE_NOT_FOUND`; **любой** нераспознанный/
неразparsable 404 → `STEP_NOT_FOUND` (R10 — безопасное); прочие
4xx/5xx → `ENGINE_ERROR(status)`; соединение/таймаут → `UNAVAILABLE`.
Контекст стартует без доступного движка (соединение — только при вызове).
`application.yml`: `process-model.engine.base-url`
(`${PROCESS_MODEL_ENGINE_BASE_URL:http://localhost:8082}`),
`connect-timeout: 5s`, `read-timeout: 10s`; `initial-state: СОЗДАНА`
сохранена (имя; id — константа, комментарий уточнён).

### T-04 — `CompleteStepService` + endpoint + DTO + `acknoledged` + exceptions — ✅
Порядок `CompleteStepService.completeStep` — ровно по ADR-003:
404 (`TaskNotFoundException`) → guard `pi == null` → 409
(`TaskNotInProcessException`, «У задачи нет запущенного процесса») →
`firstActiveStep(pi)` (первый по `startedAt ASC`, ADR-005); пусто → 409
(`TaskHasNoActiveStepException(taskId)`, «Активный (ожидающий) шаг не
найден: задача {id}») → клиент → маппинг: `OK` → 200 `Task`
(`toDto(false)` — корректно: `pi != null` ⇒ `acknoledged = false`);
`INSTANCE_NOT_FOUND` → `clearProcess(pi)` + 409 «Процесс уже завершён
или удалён: {pi}»; `STEP_NOT_FOUND` → `removeStep(pi, stepId)` + 409
«Шаг уже завершён: {pi}»; `ENGINE_ERROR` → 502; `UNAVAILABLE` → 503.
Без собственного `@Transactional`: чтение — readOnly-репозиторий,
HTTP — вне БД-транзакции, self-heal — write-транзакция
`ProcessStepService` (design §6). Состояние самоисцелением не правится
(append-only — проверено: только `clearProcess`/`removeStep`).
- Endpoint `POST /api/v1/tasks/{id}/complete-step` — без тела, 200
  `Task` (тонкий контроллер); 7 существующих путей — без изменений.
- `PUT /{id}/state` — новое тело `{"state":{"id"?,"name"}}`:
  `dto/ProcessStep` (`id` `@Size(255)` опц.; `name`
  `@NotBlank @Size(100)`), `@Valid` на контроллере; `changeState` —
  append `seq = max+1`, тримминг 100, трекер не трогает, системные
  поля из тела игнорируются.
- 4 новых exception + ровно 4 новых `@ExceptionHandler` (409/409/502/503),
  русские сообщения, единый `ApiError` — по таблице design §5.1.
  Self-heal-сообщения 409 переиспользуют
  `TaskHasNoActiveStepException(String)` — сохранено «ровно 4 класса +
  4 обработчика» (принято, §5(а)-класс решений реализации).
- `launchable` → `acknoledged`: `dto/Task.acknoledged` (boxed
  `Boolean`, DEC-009 — null при создании), `isAcknoledged(stateId, pi) =
  stateId != null && "initial".equals(stateId) && pi == null`
  (ADR-006 §4; legacy `state_id = null` → false, R12); `createTask` →
  `{initial, <process-model.task.initial-state>}` `seq=1`;
  `getTask`/`listTasks`/`associateProcess` — через `isAcknoledged`.
  Логика без изменений — подтверждено (DEC-006).

### T-05 (devops) — ✅
`docker-compose.yml`: ровно 1 новая строка T-05 —
`PROCESS_MODEL_ENGINE_BASE_URL: http://process-engine:8082` у
`process-model`; `docker compose config` — OK. Вместе со строкой в
коммит `472f0ad` вошли **предшествующие незакоммиченные строки
TASK-010/devops round-02** (файловые логи, тома `.data/logs`) —
зафиксировано devops-ролью как R-1 (git-механика, коммит по файлу
целиком) — принято (§5(в)).

### T-06 (frontend) — ✅
- `types/task.ts`: `ProcessStep { id: string | null; name: string }`,
  `TaskState.state: ProcessStep`, `StateChangeRequest.state:
  ProcessStep`, `SYSTEM_STATE_IDS = ['initial','undefined','completed',
  'unknown']` (со ссылкой на ADR-006 §5/design §5), `Task.acknoledged`
  (чистое переименование).
- `tasksApi.ts`: `completeStep(id)` — `POST /api/v1/tasks/{id}/
  complete-step`, **без тела**, `parseResponse<Task>`; `changeState` —
  только тип (в UI не вызывается — проверено).
- `LaunchControl.tsx`: текст — `currentState.name`; кнопка
  `state-action` (`title`/`aria-label` «Закончить текущий шаг
  процесса») **ровно** при `pi !== null && state.id !== null &&
  !SYSTEM_STATE_IDS.includes(state.id)`; `completing` → `disabled`
  (приглушение — глобальное `button:disabled`); иначе `<span
  class="state-text">`. Иконка «Запуск» — проп `acknoledged`,
  поведение без изменений.
- `TaskListView.tsx`: провайдинг `completingTaskId`/`onCompleteStep`/
  `acknoledged={entry.task.acknoledged}` — per-задача busy.
- `App.tsx`: `onCompleteStep` — запомнить `state.id`/`state.name`
  кликнутой строки → `setError(null)` → busy → `completeStep` →
  опрос текущей страницы ≤10 × 1 s, пока id **и** name совпадают →
  `setPage`; ошибка → `setError(err.message)`, `setPage` не
  сбрасывается; `finally` — сброс busy.
- `styles.css`: `.state-action` (курсор/hover) + `:disabled`.
- `tsc --noEmit` 0 / `vite build` SUCCESS / `package.json` без изменений.

---

## 3. Соответствие ADR

| ADR | Проверено | Статус |
|---|---|---|
| ADR-001 (REST модель→движок) | `ProcessEngineClient` — контракт TASK-012, исходы, таймауты 5/10 s, 0 зависимостей, конфиг `process-model.engine.*` + env | ✅ |
| ADR-002 р.2 (трекер `ProcessStep`) | Сущность/таблица `process_step`, UNIQUE(pi, step_id), индексы, `activeCount`, атомарные JPQL; точка обновления — `applyProcessEvent` (одна транзакция с append); дедуп — не повторяет трекер | ✅ |
| ADR-003 р.2 (`complete-step`) | Путь/метод/коды/сообщения/self-healing/append-only состояния/4 exception/4 обработчика; gateway без изменений | ✅ |
| ADR-004 (superseded) | Поля `hasActiveStep` **нет** в DTO `Task`; кликабельность — из состояния | ✅ |
| ADR-005 р.2 (первый по `startedAt ASC`) | `findFirstByProcessInstanceIdOrderByStartedAtAscIdAsc` — и для цели клика, и для остаточного шага; детерминированный tiebreak по `id` | ✅ |
| ADR-006 р.2 (состояние = `ProcessStep`) | Тип/DTO §1, `state_id`-колонка §2, state-машина §3 (вкл. `COMPLETED` → остаточный шаг, суперседа DEC-020 для in-process), `acknoledged` §4 (логика по `stateId`, переименование DEC-006), кликабельность §5, `PUT /state` §6, UI-контракт §7; legacy `state_id = null` → `id: null` → не кликабельно/не acknoledged | ✅ |

---

## 4. Unit-тесты — соответствие спискам tasks.md

| Класс (tasks.md) | Ожидание | Факт | Статус |
|---|---|---|---|
| `ProcessStepServiceTest` (новый) | insert/инкремент/декремент/удаление/no-op/blank-guards/unique-конфликт | 17 тестов; все кейсы | ✅ |
| `TaskEventServiceTest` (переписать) | state-машина: STARTED±имя; COMPLETED → остаточный/`undefined`; PROCESS_COMPLETED + трекер чист; TASK_* → `unknown`, трекер не трогает; дедуп → трекер+история не повторяются; `pi=null` → трекер не трогает | 19 тестов; все кейсы, вкл. `completedWithRemainingMapsToRemainingStep` (DEC-005) и `deduplicationSkipsTrackerAndHistory` | ✅ |
| `ProcessEngineClientTest` (новый) | JDK `HttpServer`; 204/404-маркеры/нераспознанный 404 → STEP_NOT_FOUND/500, 400 → ENGINE_ERROR (http-код сохранён)/мёртвый порт → UNAVAILABLE; тело ровно `{"step":{"id","name"}}` | 10 тестов; все кейсы | ✅ |
| `CompleteStepServiceTest` (новый) | 200/404/409×3/502/503; выбор цели по `startedAt ASC`; self-heal-вызовы (`clearProcess`/`removeStep`) | 10 тестов; все кейсы | ✅ |
| `TaskServiceTest` (переписать) | acknoledged по `stateId` (`{initial}`+pi=null → true; `{undefined}`/`{stepA}`/legacy null/`pi != null` → false); `createTask` → `{initial, config}`; `changeState` новое тело; трекер не трогает | 30 тестов; все кейсы | ✅ |
| `TaskControllerTest` | complete-step (без тела) + проброс 6 исключений; `PUT /state` новое тело | 12 тестов | ✅ |
| `GlobalExceptionHandlerTest` | +4 (409×2/502/503) | 7 тестов; все 4 маппинга + self-heal-сообщения | ✅ |
| `TaskDtoTest` | `acknoledged` (переименование, boxed null — DEC-009) | 12 тестов | ✅ |
| `TaskStateDtoTest` | маппинг `ProcessStep` в обе стороны; legacy `state_id = null` | 10 тестов | ✅ |
| `TaskEventConsumerTest` | форма state → `ProcessStep` | «мостовая» версия в коммите — см. §5(б) | ✅ (принято) |

Числа self-check (143/143 working tree; 139/139 коммит-снапшот)
сходится с перечнем классов. Повторный прогон сборки мною не
выполнялся (нет прав на запуск в этой роли; итоговая верификация —
T-08), расхождений с кодом не обнаружено.

---

## 5. Осознанные отклонения разработчика — оценка

### (а) Носитель http-кода в `EngineOutcome` (record `Kind` +
`Integer httpStatus`) — **принято, совместимо с дизайном**
Дизайн/ADR-001 задают **исходы** (`OK`/`INSTANCE_NOT_FOUND`/
`STEP_NOT_FOUND`/`ENGINE_ERROR`/`UNAVAILABLE`), но не форму их
переноса; сообщение 502 по design §5.1 — «Движок процессов вернул
ошибку (код {status})» — **требует** http-кода ответа движка.
`httpStatus` — минимальный носитель; наружу контракт (`ApiError`,
коды, сообщения) не меняется. Documented deviation — корректно
зафиксирован в changes.md/step.json. Альтернатива (код в
exception-сообщении) только хуже (разбор строки).

### (б) «Мостовая» версия `TaskEventConsumerTest` в коммите —
**принято как git-механика (не дефект)**
Проверено: diff файла в коммите `d2489cf` — ровно 5 вставок/5
удалений (только shape-правки `String` → `ProcessStep`), без
taskName-правок TASK-010; остаточный diff working tree (72 строки) —
чистые TASK-010 hunk'и (taskName-тесты), зависимые от незакоммиченного
TASK-010 `TaskEventConsumer`. Коммит-снапшот самосогласован
(компилируется, 139/139). Дефекта нет.

### (в) 4 файла с неотделимыми TASK-010 hunk'ами — **принято как
git-механика (не дефект)**
Git коммитит файлы целиком; hunk'и TASK-010 (javadoc `TaskProperties`,
`logging.*` в `application.yml`, параметр `taskName` в
`TaskEventService` — на нём построена state-машина, стабы
`TaskEventServiceTest`) физически неотделимы без поломки компиляции
working tree. Чистые TASK-010 файлы (`TaskEventConsumer`,
`TaskEventPayload`, их тесты/IT, `process-engine/**`, root-файлы) в
коммит **не включены** — проверено. Аналогичная механика в
devops-коммите T-05 (`docker-compose.yml` + предшествующие строки
TASK-010, зафиксировано R-1). Всё задокументировано
(self-check/changes/step.json).

---

## 6. Нарушения (violations)

**Нет.**

Мелкие наблюдения (не блокируют, не в scope данной ревизии):

1. Javadoc 5-арг. overload'а `TaskEventService.applyProcessEvent` —
   «существующий 5-аргументный вызов делегирует…»: overload введён
   именно TASK-013 (в 869dbaa его не было) — формулировка неточна
   (косметика; файл в целом несёт TASK-010 hunk'и).
2. Javadoc `TaskController.associateProcess` — «+ запись «НЕ
   ОПРЕДЕЛЕНО»» — устарел ещё в TASK-008 (DEC-012: запись не
   добавляется). Не изменён в данной задаче — предсуществующее.
3. Frontend: `LaunchControl` при `completing && !isProcessStep`
   рендерит `<span>` (кнопка `disabled` — когда состояние ещё
   шаговое) — в типовом сценарии поведение корректное (busy всё равно
   сбрасывается `finally`); не нарушение design §10.

---

## 7. Наблюдения менеджеру

1. **Семантический сдвиг в коммит-снапшоте (Kafka-путь) — требуется
   внимание при докоммите TASK-010.** Committed `TaskEventService`
   (d2489cf) — каноническая 6-арг. сигнатура
   `(taskId, eventType, eventId, pi, taskDefinitionKey, taskName)`;
   committed `TaskEventConsumer` — версия 869dbaa, вызывающая
   `(…, pi, taskStatus, taskDefinitionKey)`. Коммит компилируется и
   unit-зелёный (consumer-тесты стабят собственный вызов consumer'а),
   но **runtime-семантика коммит-снапшота в изоляции неверна**:
   `taskStatus` из события попадает в параметр `taskDefinitionKey`,
   а `taskDefinitionKey` — в `taskName` (state-машина трактовала бы
   status как id шага). Working tree (с TASK-010 consumer'ом) —
   **полностью консистентен**. Это та же git-механика, что §5(б)/(в),
   но следствием является **зависимость коммита TASK-013 от
   незакоммиченного TASK-010** не только для компиляции, но и для
   корректного поведения. Рекомендация: при докоммите TASK-010
   убедиться, что `TaskEventConsumer`/`TaskEventPayload` (model +
   engine) уходят одним коммитом; не строить/деплоить состояние из
   чистого коммита `eb02dbc` до этого момента.
2. **IT не прогонялись** (T-07/T-08 — тестировщик) — ожидаемо для
   данного шага. Коммит-снапшот несёт устаревшие `*IT.java`
   (869dbaa-версии, ассерты на старом строковом `state`) — приведение
   — зона T-07, как зафиксировано design R13/tasks.md.
3. **Ручной UI-сценарий на стенде не выполнялся** (frontend, T-06 —
   разрешено вызовом; backend развивался параллельно) — зафиксировано
   в self-check frontend; на стенде нужен подъём с новым образом —
   тестировщику/T-08.
4. **Окружение**: все роли отчитались «ничего не запускали/не
   оставляли» (dev-серверы, Docker, временные файлы — нет; стенд к
   началу DEV_OPS был остановлен, контейнеры не поднимались).
   Итоговое подтверждение очистки — менеджер в delivery-report.
5. **`manifest.json`/`history.md`** обновлены на диске, но в коммиты
   шагов не включены (зона менеджера) — за менеджером.

---

## 8. Готовность к T-07 (зона тестировщика)

Всё необходимое для новых IT на месте:

- `TaskCompleteStepApiIT`: endpoint `POST /api/v1/tasks/{id}/
  complete-step` существует; клиент сконфигурирован
  `process-model.engine.base-url` (property — переопределяем
  `process-model.engine.base-url=http://127.0.0.1:{port}` для
  фейкового движка, JDK `HttpServer`); body-контракт движка —
  контракт TASK-012 (нерегрессия).
- `ProcessStepStateIT`: `ProcessStepRepository`/`ProcessStepService`
  — публичные; state-машина — по ADR-006 §3; `@EmbeddedKafka`-паттерн
  и хелперы — в существующих IT.
- Форма DTO: `state: {id, name}` во всех GET-ответах (`TaskEntry.
  currentState`, `/history`, `/state`); `acknoledged` в `Task` (для
  ассертов ①②④⑤ T-07).
- Обновление 5 существующих IT (①..⑤) — список в tasks.md T-07 без
  изменений; ожидаемое следствие DEC-005 (R13), не регрессия.

---

## 9. Итог

- **Вердикт: APPROVED** → переход в TESTING (T-07/T-08).
- Дефектов, требующих REWORK, нет; REWORK-пакет пуст.
- Вопросы менеджеру (блокирующие) — нет; наблюдения — §7.
