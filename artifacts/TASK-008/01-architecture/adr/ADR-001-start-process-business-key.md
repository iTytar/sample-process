# ADR-001: Расширение запуска процесса — businessKey + processVariable с id задачи (обратная совместимость)

- Статус: **Proposed** (на подтверждение пользователем на шаге ARCHITECTURE_APPROVAL)
- Дата: 2026-12-05
- Основание: DEC-002, NFR-05, FR-03, AC-03
- Автор: architect (TASK-008)

## Контекст

`process-engine` (8082) публикует `POST /api/v1/processes/{processKey}/start` → `202`
`StartProcessResponse(processInstanceId)` (TASK-003, ADR-005). Эндпоинт **не принимает**
ни задачу, ни переменные: `ProcessService.startProcess(String processKey)` вызывает
`runtimeService.startProcessInstanceByKey(processKey)`.

По DEC-002 запуск процесса должен **передавать задачу в процесс**: `businessKey = id задачи`
+ processVariable (id задачи). Нужно, чтобы потребитель в `process-model` мог **сопоставить
события движка конкретной задаче** (корреляция по businessKey).

## Варианты

- **A) Расширить существующий эндпоинт** `POST /api/v1/processes/{processKey}/start`
  опциональным телом `StartProcessRequest { taskId }`: при наличии `taskId` — `businessKey =
  taskId` + processVariable `taskId = taskId`; при отсутствии — прежнее поведение (без
  businessKey/переменных). Обратная совместимость: существующие вызовы без тела
  продолжают работать (NFR-05). **Выбран.**
- B) Новый эндпоинт `POST /api/v1/processes/{processKey}/start-with-task` — дублирует
  существующий, плодит контракт, требует отдельной маршрутизации в gateway; отклонён.

## Решение

Расширяем существующий эндпоинт (вариант A):

- Тело запроса — **опциональное** (`@RequestBody(required = false)`) `dto/StartProcessRequest`
  (record): `{ "taskId": "<uuid>" }`, `taskId` — `UUID`, опциональный (`null` допустим).
- `ProcessService.startProcess(processKey, taskId)`:
  - `processKey` пустой/blank → `IllegalArgumentException` (400);
  - есть `taskId` (не-null) → `runtimeService.startProcessInstanceByKey(processKey,
    businessKey, variables)`, где `businessKey = taskId.toString()`,
    `variables = Map.of("taskId", taskId.toString())` (имя переменной — `taskId`, значение — id задачи);
  - `taskId == null` → `runtimeService.startProcessInstanceByKey(processKey)`
    (прежнее поведение, бизнес-ключ не задаётся).
- Ответ — **без изменений**: `202` + `StartProcessResponse(processInstanceId)`.

### Соответствие DEC-002

- `businessKey` = строковое представление id задачи (`UUID.toString()`);
- processVariable c именем `taskId` и значением id задачи — «переменная (id задачи)»
  из DEC-002. Значение переменной совпадает с businessKey — единый идентификатор
  задачи для корреляции в событиях (см. ADR-002).

### Валидация

- `taskId` — `UUID`: невалидное значение в JSON → `400` (ошибка десериализации enum/типа,
  единый `GlobalExceptionHandler`, как в TASK-003 §7). Пустой объект `{}` или вообще без
  тела → `taskId = null` → запуск без привязки (обратная совместимость).
- В сам `ProcessService` `taskId` `null` не проверяется на валидность (тип `UUID` уже
  гарантирует корректность при десериализации).

## Последствия

- Контракт `POST .../{processKey}/start` остаётся обратно совместимым: старые клиенты
  без тела работают (NFR-05/AC-06).
- UI передаёт `taskId` при запуске (ADR-006); запуск без `taskId` используется только
  для «ручного»/автономного запуска процесса (не связан с задачей).
- События, порождённые запуском с `taskId`, несут businessKey (ADR-002), что позволяет
  `process-model` коррелировать их с задачей.
- Переменная `taskId` доступна в слушателях через `getVariable("taskId")` — используется
  как источник businessKey в событии (ADR-002).
