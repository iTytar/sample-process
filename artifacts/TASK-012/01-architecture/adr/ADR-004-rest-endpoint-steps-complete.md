# ADR-004 (TASK-012): REST-эндпоинт «закончить шаг» — `POST /api/v1/processes/{processInstanceId}/steps/complete`, 204/400/404, gateway без изменений

- Статус: принято
- Дата: 2026-12-20
- Связь: FR-07, AC-07, DEC-005, ADR-005

## Контекст

DEC-005: маленький POST-эндпоинт `process-engine` (processInstanceId + шаг),
дублирующий механизм входного топика (одна общая обработка), доступный через
`process-gateway` (AC-07). Существующая конвенция API: тонкий
`ProcessController` на префиксе `/api/v1/processes` (path-параметры
валидируются в сервисе), явные сервисы, единый `ApiError` через
`GlobalExceptionHandler` (TASK-003/007/009). Gateway маршрутизирует
`Path=/api/v1/processes/**` → `http://process-engine:8082` (order −1,
`gateway-routes.yml`, DEF-002/DEC-003) — новый путь под этот префикс
покрывается автоматически.

## Варианты

- **A — `POST /api/v1/processes/{processInstanceId}/steps/complete`**,
  тело `{"step","comment"?}` (выбран).
- **B — `POST /api/v1/processes/{processInstanceId}/steps/{step}/complete`**
  (шаг в пути). Отклонено: имя шага — свободный label (пробелы, кириллица,
  спецсимволы) → URL-encoding-хрупкость; тело чище для контракта DEC-004.
- **C — отдельный контроллер/префикс** (напр. `/api/v1/steps`). Отклонено:
  выход за префикс `/api/v1/processes/**` потребовал бы новый маршрут
  gateway (NFR-03 «при необходимости»); нарушает REST-семантику
  «шаг — ресурс инстанса процесса».
- **D — ответ 200 + тело (инфо о завершённом шаге)**. Отклонено:
  команда идемпотентна; состояние инстанса наблюдаемо через существующие
  эндпоинты/события; `204 No Content` — конвенция модуля (DELETE → 204),
  меньше контракта, который можно сломать.

## Решение

**A.**

- `POST /api/v1/processes/{processInstanceId}/steps/complete`,
  `Content-Type: application/json`, тело `CompleteStepRequest`
  (`step: @NotBlank @Size(max=512)`, `comment: опц. @Size(max=1000)`,
  неизвестные поля игнорируются).
- Успех — **204 No Content**. Ошибки (единый `ApiError`, рус. сообщения):
  400 — blank path-параметр (сервис), blank `step` (Bean Validation, новый
  обработчик `MethodArgumentNotValidException` в `GlobalExceptionHandler`,
  `ApiError.fields`), невалидное тело (`HttpMessageNotReadableException` —
  существующий); 404 — `ProcessInstanceNotFoundException` (нет активного
  инстанса) / `ActiveStepNotFoundException` (нет активного ожидающего шага
  с именем) — новые exception-классы + 404-обработчики; 500 — generic
  (существующий, «не маскировать»).
- Контроллер — тонкий: делегирование в `StepCompletionService` (ADR-005);
  логика/ошибки — в сервисе (конвенция TASK-003/009).
- Gateway: **без изменений** — путь покрывает существующий маршрут
  `process-engine-processes` (проверено по `gateway-routes.yml`).

## Последствия

- AC-07: REST завершает шаг так же, как топик (общий сервис); ошибки
  404/400 — по таблице выше; «через gateway» — маршрут без изменений
  (ручная проверка на Docker-стенде; IT — напрямую на engine, §12 design).
- Расширение `GlobalExceptionHandler` (+3 обработчика) — единственное
  изменение в `exception/`; существующие маппинги не меняются.
- Без изменений: `POST /api/v1/processes`, `GET /api/v1/processes`,
  `GET .../bpmn`, `POST .../start`, `DELETE .../{key}`.
