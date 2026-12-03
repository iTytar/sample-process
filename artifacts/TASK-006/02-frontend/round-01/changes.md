# Changes: TASK-006 — FRONTEND_DEVELOPMENT, round-01

Все правки — только в `process-ui/frontend/src/**` (NFR-05, ADR-003).
`api/tasksApi.ts`, `types/task.ts`, `vite.config.ts`, `package.json`,
backend-`src/main`/`src/test`, `pom.xml` — **не изменялись**.

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `process-ui/frontend/src/components/Modal.tsx` | **Новый** компонент нативного модала: overlay (`position:fixed` + затемнение), панель в центре, кнопка-крестик, закрытие по Esc (`keydown`-слушатель, добавляется/снимается) и по клику на фон (`event.target === currentTarget`); `role="dialog"`/`aria-modal`; рендер только при `open` | Реализация модального окна создания задачи по ADR-001/FR-01/FR-02/AC-01..03 | T-01 |
| `process-ui/frontend/src/components/TaskCreateForm.tsx` | Добавлены проп `onCancel` и кнопка «Отмена» (вызывается `onCancel`); логика POST и валидация (`name` required≤255, `urgency` select, `assignee`) без изменений; поля сбрасываются при перемонтировании (модал рендерит форму только при `open`) | Переиспользование существующей формы как содержимого модала; закрытие без сохранения (FR-02/AC-03), после 201 — `onCreated` (FR-04/AC-02) | T-03 |
| `process-ui/frontend/src/components/StateChangeControl.tsx` | **Рефакторинг** из постоянной формы в инлайн-редактор ячейки: режим «просмотр» (`currentState` + иконка-триггер ✎) и «редактирование» (input `maxLength=100` + «Сохранить»/Enter + «Отмена»); `PUT`/`changeState` и обработка ошибок `ApiError` сохранены; после 200 — `onChanged()` + возврат в «просмотр»; новый проп `currentState`; ошибки — `state-error` рядом с редактором | Смена состояния прямо в ячейке строки по иконке, без под-табличного блока (DEC-001/ADR-002/FR-05/06/AC-04/05/07) | T-04 |
| `process-ui/frontend/src/components/TaskListView.tsx` | Добавлен проп `onStateChanged`; в ячейке «Состояние» каждой строки рендерится `StateChangeControl` (`taskId`, `currentState.state`, `onChanged`); остальные колонки и пагинация без изменений | Иконка/инлайн-редактор в каждой строке списка (FR-05/AC-04), обновление текущей страницы (FR-06/AC-05), без регресса (FR-07) | T-05 |
| `process-ui/frontend/src/App.tsx` | Добавлены состояние `isCreateOpen`, кнопка «Новая задача» над таблицей (в `.section-head` рядом с `<h2>`), рендер `Modal`+`TaskCreateForm`; удалены старый `<TaskCreateForm>` вверху и блок `<div className="state-controls">` с `StateChangeControl`; `TaskListView` получает `onStateChanged={refreshCurrent}`; `onCreated` → `closeCreate` + `refreshFromCreate()` (`load(0)`); `onCancel`/`onClose` → `closeCreate` | Композиция согласно дизайну §3/§4.1/§4.2: создание в модале, смена состояния инлайн; убраны лишние блоки (FR-01..06/AC-01..05) | T-02 |
| `process-ui/frontend/src/styles.css` | Новые классы: `.section-head`/`.new-task-btn` (кнопка над таблицей), `.modal-overlay`/`.modal-panel`/`.modal-close`/`.form-actions` (модал), `.state-view`/`.state-text`/`.state-icon`/`.state-edit`/`.state-error` (инлайн-редактор); удалены неактуальные `.state-controls`/`.state-row`/`.state-task` | Стили модала, иконки, инлайн-редактора — нативно, без библиотек (NFR-02/T-06/AC-01/AC-04) | T-06 |

## Не изменялись (подтверждение)

- `api/tasksApi.ts`, `types/task.ts` — без диффа (ADR-003).
- `package.json`, `package-lock.json`, `vite.config.ts`, `process-ui/pom.xml` — без диффа (NFR-02, ADR-003).
- backend `src/main/**`, `src/test/**` — без диффа (NFR-05).
