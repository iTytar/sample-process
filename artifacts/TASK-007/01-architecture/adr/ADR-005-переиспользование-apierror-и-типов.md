# ADR-005: Переиспользование `api/tasksApi.ts` (в т.ч. `ApiError`) и `types/task.ts`; новые `api/processesApi.ts`, `types/process.ts` — без изменения контракта задач

- Статус: принято
- Дата: 2026-12-03
- Связь: FR-02 (раздел «Задачи» без регресса), NFR-05 (контракт не регрессирует),
  NFR-06 (конвенции), AC-07, design.md §3.3, §9, ADR-004

## Контекст

`process-ui/frontend` уже имеет `api/tasksApi.ts` (listTasks, createTask,
changeState, `ApiError`, `checkResponse`) и `types/task.ts` (Task, TaskState,
TaskEntry, TaskPage, TaskCreateRequest, StateChangeRequest) — контракт задач
TASK-004/TASK-006. Для раздела «Процессы» нужны новые вызовы (`GET`/`POST`
`/api/v1/processes`) и новые типы (`ProcessDefinition`). Требуется решить: менять
ли существующие файлы задач и как переиспользовать `ApiError` (единый формат
ошибок).

## Варианты

- A) Новые `api/processesApi.ts` + `types/process.ts`; `ApiError` переиспользуется
  **импортом** из `tasksApi`; `tasksApi.ts`/`types/task.ts` — **без изменений**.
- B) Вынести общий `ApiError`/`checkResponse`/`parseResponse` в отдельный
  `api/common.ts` и рефакторить `tasksApi` на него.
- C) Продублировать `ApiError`/хелперы в `processesApi` (два отдельных источника
  истины).

## Решение

**A.** `api/processesApi.ts` — `listProcesses()` и `uploadProcess(file, name?)`;
импортирует `ApiError` из `./tasksApi` (единый класс ошибки), а приватный
`checkResponse`/`parseResponse` — локальные копии минимальной логики (иначе пришлось
бы править `tasksApi`). `types/process.ts` — `ProcessDefinition` (зеркало
`dto.ProcessDefinition`, ADR-001).

- `uploadProcess` строит `FormData` (`file`, при наличии `name`) и `fetch` с
  `method: 'POST'`, `Accept: 'application/json'`, **без** `Content-Type` вручную
  (границу multipart ставит браузер).
- `listProcesses` → `GET /api/v1/processes`, `Accept: application/json`.
- Ошибки — `ApiError(status, message)` (тот же класс, что для задач), сообщение —
  из `body.message`.

`tasksApi.ts` и `types/task.ts` — **не изменяются** (ADR-005, NFR-05): контракт
задач остаётся как есть, никакой регрессии (FR-02).

## Обоснование

- **A (имport `ApiError`)** — единый тип ошибки без дублирования против варианта C;
  минимальный размер change-set против B.
- **B отклонён** — рефакторинг `tasksApi` (вынесение `ApiError`/хелперов в
  `common.ts`) трогает работающий код задач и увеличивает риск регресса FR-02/
  NFR-05 ради косметики; текущее требование — новая функциональность, а не
  рефакторинг. Небольшое дублирование `checkResponse` (пара строк) приемлемо и
  не маскируется как «общий хелпер»; при будущем росте — можно ввести `common.ts`
  отдельным решением.
- **C отклонён** — два источника истины для `ApiError` ведут к разночтению.

## Последствия

- Новые файлы: `api/processesApi.ts`, `types/process.ts`. Существующие файлы задач
  — без изменений.
- `ApiError` единый (из `tasksApi`); `processesApi` не зависит от внутренних
  хелперов `tasksApi` (копия `checkResponse`).
- Тип `ProcessDefinition` соответствует полям DTO §4.1 (`processKey`, `name`,
  `version`, `deploymentTime`, `deploymentId`, `resourceName`).
- Пути — относительные (`/api/v1/processes`), same-origin, без порта (NFR-03).

## Альтернативы / статус

- Отклонено: B (рефакторинг `tasksApi` — риск регресса, избыточно), C (дублирование
  `ApiError`/источника истины).
- Статус: **принято**.
