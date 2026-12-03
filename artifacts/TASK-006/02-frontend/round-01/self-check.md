# Self-check: TASK-006 — FRONTEND_DEVELOPMENT, round-01

## Выполненные команды

Все команды запущены из `process-ui/frontend`.

| Команда | Результат |
|---|---|
| `npm ci` | ✅ успешно — добавлено 250 пакетов (по существующему `package-lock.json`) |
| `npm run build` | ✅ успешно — `vite build`, 36 modules transformed, `dist/` собран (JS 148.96 kB, CSS 2.18 kB) |
| `npx tsc --noEmit` | ✅ успешно — exit 0, ошибок типов нет |

## Проверка ограничений (`git status` / звёзды)

- Изменены только `process-ui/frontend/src/**`: `App.tsx`,
  `components/StateChangeControl.tsx`, `components/TaskCreateForm.tsx`,
  `components/TaskListView.tsx`, `components/Modal.tsx` (новый), `src/styles.css`.
- `package.json`, `package-lock.json`, `vite.config.ts`, `process-ui/pom.xml` —
  **без изменений** (git diff пуст).
- `api/tasksApi.ts`, `types/task.ts` — **без изменений** (ADR-003).
- backend `src/main/**`, `src/test/**` — **без изменений** (NFR-05).
- Новых зависимостей нет — `package.json` не расширялся; модал и иконки — нативные
  (React/TS/CSS, inline: крестик ✕ и иконка ✎) (NFR-02, ADR-001/002).
- 100% строгий TS: без `any`; `noUnusedLocals`/`noUnusedParameters` соблюдены
  (tsc прошёл).

## Проверка соответствия дизайну

- **AC-01** — Кнопка «Новая задача» над таблицей (`section-head` рядом с `<h2>`),
  по клику `setIsCreateOpen(true)` → рендер `Modal` (overlay + форма). Реализовано.
- **AC-02** — Поля `name` required≤255, `urgency` select (LOW/MEDIUM/HIGH/CRITICAL),
  `assignee`; POST `createTask(...)`; после 201 → `onCreated` → `closeCreate` +
  `refreshFromCreate()` (`load(0)`). Реализовано.
- **AC-03** — Закрытие без сохранения по крестику (кнопка `modal-close`), Esc
  (`document.keydown`-слушатель), клику по фону (`event.target === currentTarget`,
  на панели клик не всплывает в overlay); при закрытии модал размонтируется,
  поля сбрасываются; POST не вызывается. Реализовано.
- **AC-04** — В каждой строке иконка ✎ (`state-icon`); клик → `editing=true` →
  инлайн-редактор в ячейке (input `maxLength=100` + «Сохранить»/Enter + «Отмена»).
  Реализовано.
- **AC-05** — Сохранение → `changeState(taskId, { state })` = `PUT .../state`;
  после 200 → `onChanged()` → `refreshCurrent()` = `load(currentPage)` (текущая
  страница); режим возвращается в «просмотр», новое состояние отображается.
  Реализовано.
- **AC-06** — `npm run build` — успешно; backend `*IT` не изменялись и контракт не
  менялся (подтверждение отсутствия регресса backend — за тестировщиком, `./mvnw -B verify`).
- **AC-07** — Ошибки API (`ApiError.message`) выводятся: в модале — в `.error`
  внутри `TaskCreateForm`; у инлайн-редактора — в `.state-error` рядом с редактором
  строки; режим остаётся «редактирование». Реализовано.

## Известные ограничения

- Frontend-юнит-тесты не выполнялись: тестового фреймворка в `process-ui/frontend`
  нет (`package.json` не имеет `test`-скрипта; TASK-006, requirements «Frontend-юнит-тесты
  — вне scope»). Проверка — сборка + контрактная/ручная (как TASK-004 AC-04).
- Интеграционный прогон backend (`./mvnw -B verify`, failsafe `*IT`) не выполнялся
  frontend-ролью (вне зоны; контракт не менялся) — зона тестировщика (AC-06 в части
  отсутствия регресса).
- Ручная проверка сценариев AC-01..AC-07 (DevTools/сеть) — за менеджером/тестировщиком
  перед DELIVERY; здесь подтверждена статически по разметке и по типам/сборке.

## Вердикт

`READY_FOR_REVIEW`. Весь UI-скоуп реализован, сборка зелёная, контракт API и
типы не изменены, новых зависимостей нет.
