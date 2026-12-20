# ADR-003 (TASK-013): API «UI → модель» — `POST /api/v1/tasks/{id}/complete-step` (без тела), 200/404/409/400/502/503; gateway без изменений (существующий маршрут `/api/v1/**` → process-model)

- Статус: принято (2026-12-20)
- Ревизии: 1 — 2026-12-20 (действующая)
- Связь: FR-02, FR-04, FR-05, NFR-03, design.md §5

## Контекст

По клику UI отправляет в process-model команду «завершить текущий шаг
процесса задачи». Модель сама знает `processInstanceId` (на задаче, ADR-007)
и активный шаг (трекер, ADR-002) и сама завершает его у движка (ADR-001).
UI не знает и не передаёт id/имя шага (DEC-002) — тело команды не нужно.

Существующий маршрут gateway `Path=/api/v1/**` → `http://process-model:8081`
(`gateway-routes.yml`) покрывает любой новый путь под `/api/v1/tasks/**` —
NFR-03 (маршруты не менять) выполняется без правок gateway.

Конвенции process-model: тонкий `TaskController` (префикс
`/api/v1/tasks`), бизнес-логика в сервисах, единый `ApiError` через
`GlobalExceptionHandler`, path-UUID валидируется существующим
`MethodArgumentTypeMismatchException`-обработчиком (→ 400).

## Варианты

- **A — `POST /api/v1/tasks/{id}/complete-step`**, без тела (выбран):
  - вся информация (pi, шаг) — у модели (DEC-002) → тело лишнее;
  - команда по ресурсу задачи — соответствует REST-семантике существующих
    действий (`POST /{id}/process` — обратная связь запуска);
  - один маршрут gateway (существующий) — NFR-03.
- **B — `POST /api/v1/tasks/{id}/process/steps/complete`** (зеркально
  движку). Отклонено: путь длиннее, «process» уже вложен ресурсом
  инстанса (id процесса UI не знает) — не несёт семантики.
- **C — `POST /api/v1/processes/{pi}/steps/complete` прямо в движок из UI**
  (UI узнал бы pi). Отклонено: прямо против DEC-002 («модель знает всю
  информацию», UI id шага не знает — пришлось бы передавать `step.id`/
  `step.name` в UI, расширяя DTO и контракт); модель не участвовала бы в
  выборе шага (ADR-005) и самоисцелении (design §9).
- **D — тело команды** (`{"comment"?}`). Отклонено: comment в scope
  нет (требования его не вводят); расширяемый контракт на будущее — новая
  задача.
- **Ответ**: 200 + `Task` (выбран) против 204. 200 + DTO задачи: UI
  получает актуальный `hasActiveStep`/`processInstanceId` мгновенно
  (до событий движка) — один источник для блокировки ячейки (ADR-004);
  конвенция `POST /{id}/process` → 200 + `Task`.

## Решение

**A** + ответ 200 + `Task`:

- `POST /api/v1/tasks/{id}/complete-step` — **без тела**
  (`Content-Type` не требуется); id задачи — UUID в пути.
- Логика — новый `service/CompleteStepService` (T-04):
  1. задача: нет → `TaskNotFoundException` (404, существующий);
  2. `task.processInstanceId == null` → 409 («У задачи нет запущенного
     процесса»);
  3. трекер пуст по `pi` → 409 («Активный (ожидающий) шаг не найден»);
  4. первый активный шаг (ADR-005) → `ProcessEngineClient` (ADR-001) →
     движок `POST {base}/api/v1/processes/{pi}/steps/complete`, тело
     `{"step":{"id","name"}}`;
  5. исход движка (маппинг — design §5.2): 204 → 200 + `Task`;
     404 «нет инстанса» → самоисцеление (clear трекера по `pi`) + 409;
     404 «нет шага с id» → самоисцеление (удалить строку `pi`+`stepId`) +
     409; прочие 4xx/5xx → 502; соединение/таймаут → 503.
- Новые exception + обработчики `GlobalExceptionHandler` (4 шт., рус.
  сообщения): `TaskNotInProcessException` (409),
  `TaskHasNoActiveStepException` (409), `EngineUnavailableException` (503),
  `EngineResponseException` (502). Существующие обработчики — без изменений.
- Ответ 200: `Task` (полный DTO; `hasActiveStep` — текущее значение трекера,
  до применения событий движка — UI дожидается смены, ADR-004).
- Gateway: **без изменений** (проверено по `gateway-routes.yml`:
  `process-model-api`, `Path=/api/v1/**`).
- Конфигурация/секреты: только `process-model.engine.base-url`
  (не секрет), ADR-001.

## Последствия

- Новый endpoint process-model (T-04) — единственный новый маршрут API
  задачи; существующие 7 эндпоинтов `/api/v1/tasks` — без изменений
  (AC-06).
- UI: один вызов `completeStep(id)` без тела (T-06, `tasksApi.ts`);
  коды 409/502/503 → `ApiError` с сообщением → видимый error-блок (FR-05).
- Контракт TASK-012 не меняется (только использование, NFR-04).
- Идемпотентность/гонки — design §8 (двойной клик, self-healing 409).
