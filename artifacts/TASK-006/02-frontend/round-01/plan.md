# Plan: TASK-006 — FRONTEND_DEVELOPMENT, round-01

- Роль: frontend
- Дизайн: `01-architecture/design.md` (ревизия 1); ADR-001..003;
  `01-architecture/tasks.md` (T-01..T-07); `00-intake/decisions.md` (DEC-001..004).
- Зона: **только** `process-ui/frontend/src/**`. `api/tasksApi.ts`, `types/task.ts`,
  backend-`src/main`/`src/test`, `pom.xml`, `vite.config.ts`, `package.json` —
  **не изменяются** (NFR-05, ADR-003).

## Закрываемые задачи

| ID | Описание | Статус |
|---|---|---|
| T-01 | `components/Modal.tsx` — нативный модал-контейнер (overlay + затемнение, панель, крестик, Esc, клик по фону) | ✅ |
| T-02 | `App.tsx` — кнопка «Новая задача» + модал + удаление под-табличного блока `state-controls`; передача `onStateChanged` | ✅ |
| T-03 | `TaskCreateForm.tsx` — содержимое модала; добавлен `onCancel`, сброс при перемонтировании | ✅ |
| T-04 | `StateChangeControl.tsx` — инлайн-редактор ячейки (просмотр/редактирование + иконка) | ✅ |
| T-05 | `TaskListView.tsx` — иконка/инлайн-редактор в ячейке «Состояние» каждой строки | ✅ |
| T-06 | `styles.css` — стили модала, иконки, инлайн-редактора, заголовочной области | ✅ |
| T-07 | Проверка сборки (`npm ci`, `npm run build`, `npx tsc --noEmit`) | ✅ |

## Порядок реализации

1. Новый `Modal.tsx` (T-01).
2. Рефакторинг `StateChangeControl.tsx` в инлайн-редактор (T-04).
3. `TaskCreateForm.tsx`: добавить `onCancel`, кнопку «Отмена», сброс при
   перемонтировании (T-03).
4. `TaskListView.tsx`: подключить `StateChangeControl` в ячейку «Состояние»,
   пробросить `onStateChanged` (T-05).
5. `App.tsx`: композиция — кнопка «Новая задача», `isCreateOpen`, рендер
   `Modal` + `TaskCreateForm`, удаление старого `TaskCreateForm` и блока
   `state-controls`, передача `onStateChanged={refreshCurrent}` (T-02).
6. `styles.css`: стили модала/иконки/инлайн-редактора/заголовка; удаление
   ставших неактуальными стилей `.state-controls`/`.state-row`/`.state-task` (T-06).
7. Проверка сборки и типов (T-07).

## Затрагиваемые файлы

- `process-ui/frontend/src/components/Modal.tsx` — **новый**.
- `process-ui/frontend/src/components/StateChangeControl.tsx` — рефакторинг.
- `process-ui/frontend/src/components/TaskCreateForm.tsx` — добавлен `onCancel`.
- `process-ui/frontend/src/components/TaskListView.tsx` — ячейка «Состояние».
- `process-ui/frontend/src/App.tsx` — композиция.
- `process-ui/frontend/src/styles.css` — новые классы.

## Реализация по дизайну

- **FR-01..04 / AC-01..03** (DEC-002/003, ADR-001): кнопка «Новая задача» над
  таблицей; `Modal` с overlay+затемнением, панель по центру, крестик, закрытие
  по Esc и клику по фону (без сохранения); внутри — `TaskCreateForm`, после 201 →
  закрыть модал + `load(0)`; ошибки API — внутри модала.
- **FR-05/06 / AC-04/05** (DEC-001, ADR-002): иконка смены состояния в каждой
  строке; клик → инлайн-редактор в ячейке; сохранение `PUT /api/v1/tasks/{id}/state`;
  после 200 → `refreshCurrent` (текущая страница); ошибки — рядом с редактором.
- **ADR-003**: `api/tasksApi.ts` и `types/task.ts` переиспользованы без изменений.
