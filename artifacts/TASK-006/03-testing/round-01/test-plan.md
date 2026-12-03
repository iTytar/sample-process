# Test plan: TASK-006 — 03-testing, round-01

- Роль: tester
- Раунд: 01
- База: `00-intake/requirements.md` (AC-01..07, NFR-05), `01-architecture/design.md`
  (§11 таблица «AC → способ проверки»), `review.md` (APPROVED),
  `02-frontend/round-01/{changes.md, self-check.md}`, `01-architecture/adr/ADR-001..003`.
- Тип проверки для UI-сценариев: **контрактная/ручная** (frontend-юнит-тестов нет —
  в `process-ui/frontend/package.json` отсутствует `test`-скрипт; requirements
  «Frontend-юнит-тесты — вне scope»). Это UI-only задача: backend-код и контракт
  API не менялись (NFR-05, ADR-003), поэтому для подтверждения отсутствия регресса
  backend достаточно `./mvnw -B verify` (failsafe `*IT`).

## Матрица «AC → способ проверки»

| AC | Критерий | Способ проверки | Тип | Что проверяем |
|---|---|---|---|---|
| AC-01 | Кнопка «Новая задача» над таблицей открывает модальное окно (overlay + форма) | Контрактная (код `App.tsx:70-92`, `Modal.tsx:28-57`) + сборка | contract/manual | В `.section-head` рядом с `<h2>` есть кнопка `new-task-btn` `type="button"`; клик `setIsCreateOpen(true)` → рендер `Modal` (overlay `modal-overlay` + панель + форма) |
| AC-02 | Форма модала: `name` required ≤255, `urgency` select из 4, `assignee`; POST; после 201 — модал закрывается, список перезагружен с `page=0` | Контрактная (код `TaskCreateForm.tsx:41-83`, `App.tsx:60-68`) + сборка | contract/manual | Поля `name`(required, maxLength=255)/`urgency`(4 options)/`assignee`; `createTask` → `POST /api/v1/tasks`; при 201 `onCreated` → `closeCreate()` + `refreshFromCreate()` = `load(0)` |
| AC-03 | Модал закрывается по крестику, Esc, клику по фону (без сохранения) | Контрактная (код `Modal.tsx:15-26,38-57`) | contract/manual | Крестик `modal-close` → `onClose`; Esc через `document keydown`-слушатель (добавляется при open, снимается в cleanup); клик по фону при `event.target === currentTarget`; на панели клик не всплывает в overlay; POST не вызывается (нет `createTask` в ветке закрытия) |
| AC-04 | В каждой строке иконка смены состояния; по клику состояние редактируется инлайн в ячейке (input + Сохранить/Enter) | Контрактная (код `TaskListView.tsx:39-45`, `StateChangeControl.tsx:62-98`) + сборка | contract/manual | В ячейке «Состояние» каждой строки (`page.content.map`) рендерится `StateChangeControl`; режим «просмотр» — текст + иконка `state-icon` (✎); клик → `editing=true` → форма с input (maxLength=100, required, autoFocus) + Сохранить/Enter |
| AC-05 | Сохранение инлайн → PUT; после 200 список текущей страницы обновляется | Контрактная (код `StateChangeControl.tsx:43-60`, `App.tsx:42-44`) | contract/manual | `changeState(taskId,{state})` → `PUT /api/v1/tasks/{id}/state`; после 200 `onChanged()` → `refreshCurrent()` = `load(currentPage)`; режим → «просмотр», обновлённое `currentState` отображается |
| AC-06 | Сборка `npm run build` успешна; backend `*IT` не регрессируют; `./mvnw -B verify` — BUILD SUCCESS | **Выполняемое (tester)** — `./mvnw -B verify`; `self-check.md` (npm) | integration/build | Полный `./mvnw -B verify` из корня: все 4 модуля `SUCCESS`; failsafe `*IT` (gateway/model/engine) — 0 failures; frontend-сборка (frontend-maven-plugin) собирает `target/classes/static` |
| AC-07 | Ошибки API (400/404/500) отображаются в модале создания / у инлайн-редактора | Контрактная (код `TaskCreateForm.tsx:34-36,81`; `StateChangeControl.tsx:55-59,95`) | contract/manual | В модале — `ApiError.message` в `.error` внутри `TaskCreateForm` (catch, модал не закрывается); у инлайн-редактора — `ApiError.message` в `.state-error` рядом с редактором; обработка 400/404/500 через `checkResponse` (`tasksApi.ts:63-75`) |

## Что реально прогоняет тестировщик в этом раунде

- `./mvnw -B verify` (полная сборка из корня, включает `npm`-сборку фронтенда и
  failsafe `*IT` backend).
- Подтверждение отсутствия изменений backend/pom/api/types/package.json
  (NFR-05) через `git diff`.
- UI-сценарии AC-01..05, AC-07 — контрактная проверка по коду + подтверждение
  успешной сборки; полный ручной прогон (браузер, DevTools/сеть) — вне зоны
  суб-агента, выполняется менеджером перед DELIVERY (как в requirements и
  `self-check.md`).
