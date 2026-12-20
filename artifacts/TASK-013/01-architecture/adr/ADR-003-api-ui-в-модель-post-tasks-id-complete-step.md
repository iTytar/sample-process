# ADR-003 (TASK-013): API «UI → модель» — `POST /api/v1/tasks/{id}/complete-step` (без тела), 200/404/409/400/502/503; gateway без изменений (существующий маршрут `/api/v1/**` → process-model)

- Статус: принято (**рев. 2** — 2026-12-20, основание DEC-005: путь/
  контракт без изменений; трекер переименован в `ProcessStep` (ADR-002
  рев. 2); поле `hasActiveStep` в DTO задачи **не вводится** —
  кликабельность выводится из состояния `ProcessStep` (ADR-006,
  ADR-004 — superseded))
- Ревизии: 1 — 2026-12-20; **2 — 2026-12-20 (действующая)**
- Связь: FR-02, FR-04, FR-05, NFR-03, design.md §5

## Контекст

По клику UI отправляет в process-model команду «завершить текущий шаг
процесса задачи». Модель сама знает `processInstanceId` (на задаче,
ADR-007 TASK-008) и активный шаг (трекер `ProcessStep`, ADR-002) и сама
завершает его у движка (ADR-001). UI не знает и не передаёт id/имя шага
(DEC-002) — тело команды не нужно.

**Рев. 2 (DEC-005):** форма состояния задачи изменилась (ADR-006:
`state` — `ProcessStep{id, name}`), но на контракт **этого** endpoint'а
влияние нулевое: команда по-прежнему без тела, цель шага — по трекеру
(ADR-005), коды ошибок — те же. Изменены только внутренние имена
(`ActiveProcessStep` → `ProcessStep`) и сообщения 409 приведены к
семантике состояния.

Существующий маршрут gateway `Path=/api/v1/**` → `http://process-model:
8081` (`gateway-routes.yml`) покрывает путь — NFR-03 без правок gateway.

Конвенции process-model: тонкий `TaskController`, логика в сервисах,
единый `ApiError`, path-UUID → существующий
`MethodArgumentTypeMismatchException`-обработчик (400).

## Варианты

- **A — `POST /api/v1/tasks/{id}/complete-step`**, без тела (выбран,
  без изменений с рев. 1): вся информация (pi, шаг) — у модели (DEC-002);
  команда по ресурсу задачи (как `POST /{id}/process`); один маршрут
  gateway.
- **B — `POST /api/v1/tasks/{id}/process/steps/complete`** — отклонено
  (рев. 1): длиннее, не несёт семантики.
- **C — прямой вызов движка из UI** — отклонено (рев. 1): против
  DEC-002.
- **D — тело команды** (`{"comment"?}`) — отклонено (рев. 1): comment не
  в scope.
- **Ответ**: 200 + `Task` (без изменений с рев. 1; DTO `Task` рев. 2 —
  без нового поля, состояние — в `TaskState`, ADR-006).

## Решение

**A** + ответ 200 + `Task` (контракт — без изменений с рев. 1; приведены
имена/сообщения, рев. 2):

- `POST /api/v1/tasks/{id}/complete-step` — **без тела**; id — UUID в
  пути.
- Логика — `service/CompleteStepService` (T-04):
  1. задача: нет → `TaskNotFoundException` (404, существующий);
  2. `task.processInstanceId == null` → 409
     (`TaskNotInProcessException`, «У задачи нет запущенного процесса»);
  3. трекер `ProcessStep` пуст по `pi` (активного ожидающего шага модель
     не знает) → 409 (`TaskHasNoActiveStepException`, «Активный
     (ожидающий) шаг не найден: задача {id}»);
  4. цель — **первый активный шаг по `startedAt ASC`** (ADR-005) →
     `ProcessEngineClient.completeStep(pi, stepId, stepName)`;
  5. исход движка: 204 → 200 + `Task`; 404 «нет инстанса» →
     самоисцеление (`deleteAllByProcessInstanceId(pi)`) + 409
     («Процесс уже завершён или удалён: {pi}»); 404 «нет шага с id» →
     самоисцеление (`deleteByProcessInstanceIdAndStepId(pi, stepId)`) +
     409 («Шаг уже завершён: {pi}»); прочие 4xx/5xx → 502;
     соединение/таймаут → 503.
- Исключение состояния: состояние задачи (`ProcessStep`, ADR-006)
  самоисцелением **не правится** (append-only) — актуализируется
  событиями движка (`COMPLETED`/`PROCESS_COMPLETED`), которые приходят
  за тем же действием; краткое расхождение «состояние-шаг, но трекер
  пуст» → 409 + видимая ошибка + обновление UI (FR-05), design §8.
- Новые exception + обработчики `GlobalExceptionHandler` (4 шт., рус.
  сообщения, без изменений с рев. 1): `TaskNotInProcessException` (409),
  `TaskHasNoActiveStepException` (409), `EngineUnavailableException`
  (503), `EngineResponseException` (502).
- Ответ 200: `Task` (без изменений в рев. 2); текущее состояние —
  `GET /{id}/state` / `TaskEntry.currentState` (формат — ADR-006).
- Gateway: **без изменений**. Конфигурация — только
  `process-model.engine.base-url` (ADR-001; DEC-004 — строка env в
  docker-compose вносится devops-шагом T-05).

## Последствия

- Новый endpoint process-model (T-04) — единственный новый маршрут API
  задач; 7 существующих эндпоинтов — без изменений **по путям и кодам**
  (тело/ответ `PUT /{id}/state` меняется — ADR-006, T-04/T-07).
- UI: `completeStep(id)` без тела (T-06); 409/502/503 → `ApiError` →
  видимый error-блок (FR-05).
- Контракт TASK-012 не меняется (только использование, NFR-04).
- Идемпотентность/гонки — design §8 (двойной клик, self-healing 409).
