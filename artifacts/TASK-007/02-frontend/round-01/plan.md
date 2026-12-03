# Plan: TASK-007, FRONTEND_DEVELOPMENT, round-01

## Закрываемые задачи

- **T-10 [ui]** — боковое меню + разделы в `App.tsx` (без регресса «Задачи»).
- **T-11 [ui]** — раздел «Процессы»: список, модал загрузки BPMN.

Соответствие AC: FR-01 (AC-01), FR-02 (AC-01), FR-03 (AC-02), FR-04/05/06
(AC-03/04/05). Backend-часть (AC-02/04/05 данные) — зона разработчика/тестировщика;
здесь реализован только UI-контракт и отображение.

## Порядок работ

1. `src/types/process.ts` — тип `ProcessDefinition` (зеркало `dto.ProcessDefinition`,
   ADR-001) + `ActiveView` (вид раздела).
2. `src/api/processesApi.ts` — `listProcesses()`, `uploadProcess(file, name?)`;
   переиспользуем `ApiError` из `tasksApi` (ADR-005); относительный путь
   `/api/v1/processes` (NFR-03); `uploadProcess` — FormData без ручного
   `Content-Type` (§9.3).
3. `src/components/Sidebar.tsx` — нативное боковое меню «Задачи»/«Процессы»,
   подсветка активного пункта классом `active` (FR-01).
4. `src/components/ProcessListView.tsx` — таблица определений
   (ключ/имя/версия/время деплоя) + кнопки/состояния (loading/error/empty),
   перезагрузка (FR-03, §9.2).
5. `src/components/ProcessCreateModal.tsx` — содержимое модала на базе
   существующего `Modal`: файл (обязат., `accept=".bpmn,.bpmn20.xml"`) + опц. имя
   (≤255); POST multipart; после 201 — закрыть+обновить; ошибки — в модале
   (FR-04/05/06, §9.3-9.4).
6. `src/App.tsx` — рефакторинг: `activeView: 'tasks'|'processes'` (default
   `'tasks'`), рендер `Sidebar` + условный контент; раздел «Задачи» (TASK-006:
   список, модал создания, инлайн-смена состояния, пагинация) — **без изменения
   логики** (FR-02); раздел «Процессы» — `ProcessListView` + `ProcessCreateModal`.
7. `src/styles.css` — стили сайдбара, раскладки (левая колонка + контент),
   активного пункта, разделов процессов (нативные, единый стиль).

## Затрагиваемые файлы

| Файл | Действие |
|---|---|
| `process-ui/frontend/src/types/process.ts` | новый |
| `process-ui/frontend/src/api/processesApi.ts` | новый |
| `process-ui/frontend/src/components/Sidebar.tsx` | новый |
| `process-ui/frontend/src/components/ProcessListView.tsx` | новый |
| `process-ui/frontend/src/components/ProcessCreateModal.tsx` | новый |
| `process-ui/frontend/src/App.tsx` | изменён |
| `process-ui/frontend/src/styles.css` | изменён |

## Не затрагиваются (ADR-005, ADR-004)

`api/tasksApi.ts`, `types/task.ts`, `components/Modal.tsx`,
`components/TaskListView.tsx`, `components/TaskCreateForm.tsx`,
`components/StateChangeControl.tsx`, `package.json`, `vite.config.ts`,
`tsconfig*.json` — без изменений (НЕ трогаю контракт задач).

## Проверка

```bash
cd process-ui/frontend
npm ci          # lock-файл есть
npx tsc --noEmit
npm run build
```
