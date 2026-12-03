# Changes: TASK-007, FRONTEND_DEVELOPMENT, round-01

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `src/types/process.ts` (новый) | `ProcessDefinition` (processKey, name\|null, version, deploymentTime, deploymentId, resourceName\|null) — зеркало `dto.ProcessDefinition` (ADR-001); `ActiveView = 'tasks'\|'processes'` | Тип данных раздела «Процессы»; вид активного раздела | T-11 |
| `src/api/processesApi.ts` (новый) | `listProcesses()` → `GET /api/v1/processes`; `uploadProcess(file, name?)` → `POST /api/v1/processes` (FormData: file + опц. name, `Content-Type` вручную **не** задаётся); переиспользован `ApiError` из `./tasksApi` (ADR-005); относительные пути (NFR-03) | REST-клиент к process-engine через gateway: список + деплой BPMN | T-11 |
| `src/components/Sidebar.tsx` (новый) | Нативное меню слева: кнопки «Задачи»/«Процессы», активный пункт — класс `active` + `aria-current` | Постоянное боковое меню + подсветка (FR-01, DEC-004) | T-10 |
| `src/components/ProcessListView.tsx` (новый) | Таблица определений (ключ/имя/версия/время деплоя), кнопка «Обновить», состояния loading/error/empty | Отображение списка процессов (FR-03, §9.2); перезапрос после деплоя | T-11 |
| `src/components/ProcessCreateModal.tsx` (новый) | Форма загрузки BPMN: `<input type=file accept=".bpmn,.bpmn20.xml">` (обязат.) + опц. имя (≤255); `uploadProcess`; после 201 — `onCreated()`; ошибки (400/404/500/нет файла) — в модале, не закрывается | Модал деплоя BPMN (FR-04/05/06, §9.3-9.4) на базе существующего `Modal` | T-11 |
| `src/App.tsx` | Введено `activeView` (default `'tasks'`); рендер `Sidebar` + условный контент; раздел «Задачи» (TASK-006) вынесен без изменения логики (список, модал создания, инлайн-смена, пагинация); добавлен раздел «Процессы» (`ProcessListView` + `ProcessCreateModal` + `loadProcesses` при активации); шапка → `process-ui` | Композиция разделов, сохранение задачи-функциональности (FR-01/02), подключение раздела «Процессы» (FR-03..06) | T-10, T-11 |
| `src/styles.css` | Добавлены стили `.app-layout` (flex: меню + контент), `.sidebar`, `button.active`, `.process-toolbar`, `.refresh-btn`, `.process-table` | Нативная вёрстка сайдбара, раскладки и раздела «Процессы» (ADR-004, NFR-02) | T-10, T-11 |

## Не изменялось (ADR-005, ADR-004)

`src/api/tasksApi.ts`, `src/types/task.ts`, `src/components/Modal.tsx`,
`src/components/TaskListView.tsx`, `src/components/TaskCreateForm.tsx`,
`src/components/StateChangeControl.tsx`, `package.json`, `vite.config.ts`,
`tsconfig*.json` — без изменений. Контракт задач не тронут (NFR-05, FR-02).

## Примечания

- При добавлении задачи используются **только** существующие нативные примитивы
  (React/TS/CSS); новых зависимостей нет (NFR-02). `package.json` не менялся.
- `ApiError` — единый (импорт из `tasksApi`); `checkResponse`/`parseResponse` —
  минимальные локальные копии (ADR-005, чтобы не править `tasksApi`).
- Время деплоя форматируется локальным хелпером `formatInstant` (как в
  `TaskListView`) — маленькое дублирование `formatInstant` осознанно (ADR-005).
