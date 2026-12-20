# Plan: TASK-013, FRONTEND_DEVELOPMENT, round-01 (frontend)

- Роль: frontend
- Дата: 2026-12-20
- Основа: `01-architecture/design.md` **рев. 3** (§5 API-контракт, §10 UI-состояния),
  `01-architecture/tasks.md` (**T-06**), `adr/ADR-006` (рев. 2: UI-контракт п.7,
  кликабельность п.5, `acknoledged` §4), `00-intake/decisions.md` (DEC-001..003,
  DEC-005, DEC-006).

## Закрывающиеся задачи

| Задача | Смысл |
|---|---|
| **T-06** | Кликабельная ячейка «Состояние» + обработчик клика (FR-01/04/05, DEC-001..003, DEC-005 п.2/п.3, DEC-006) |

T-06 независима от backend (контракт зафиксирован в design §5/§10); backend
(T-01..T-04) разрабатывается параллельно — ручной сценарий на стенде НЕ
выполняется (разрешено вызовом), проверка — `tsc` + `build`.

## Порядок работ

1. **`src/types/task.ts`** — контракт: `interface ProcessStep { id: string | null;
   name: string }`; `TaskState.state: ProcessStep` (было `string`);
   `StateChangeRequest.state: ProcessStep`; `const SYSTEM_STATE_IDS:
   readonly string[] = ['initial', 'undefined', 'completed', 'unknown']`
   (ADR-006 §5, design §5.2/§5.3); чистое переименование
   `Task.launchable` → `Task.acknoledged` (DEC-006).
2. **`src/api/tasksApi.ts`** — `+ completeStep(id): Promise<Task>`
   (`POST /api/v1/tasks/{id}/complete-step`, **без тела**, `parseResponse<Task>`);
   `changeState` — только тип тела `StateChangeRequest` (функция в UI не
   вызывается — проверено grep'ом).
3. **`src/components/LaunchControl.tsx`** — проп `currentState: ProcessStep`
   (рендер `currentState.name`), `+ processInstanceId`, `completing`,
   `onCompleteStep`; проп `launchable` → `acknoledged` (чистое
   переименование, поведение «Запуска» без изменений). Условия — ровно по
   tasks.md T-06/ADR-006 §5:
   - кликабельно: `processInstanceId !== null && currentState.id !== null &&
     !SYSTEM_STATE_IDS.includes(currentState.id)` и не в полёте →
     `<button type="button" class="state-action"
     title="Закончить текущий шаг процесса" aria-label="…">`;
   - `completing` → та же кнопка `disabled`;
   - иначе → `<span class="state-text">`.
4. **`src/components/TaskListView.tsx`** — новые пропсы `completingTaskId`,
   `onCompleteStep`; передача в `LaunchControl`
   (`currentState={entry.currentState.state}`,
   `processInstanceId={entry.task.processInstanceId}`,
   `acknoledged={entry.task.acknoledged}`,
   `completing={completingTaskId === entry.task.id}`, `onCompleteStep`).
5. **`src/App.tsx`** — состояние `completingTaskId: string | null`;
   обработчик `onCompleteStep(taskId)`: запомнить `state.id`/`state.name`
   кликнутой строки → `setError(null)` → busy → `completeStep(taskId)` →
   при успехе опрос текущей страницы (`listTasks`) ≤ 10 × 1 s, пока
   `state.id` **и** `state.name` совпадают с записанными →
   `setPage(result)` (+ `setCurrentPage(result.page)` — серверный эхо
   того же индекса, в типовом случае no-op); при ошибке →
   `setError(err.message)`, `setPage` **не** сбрасывается; `finally` →
   сброс busy. Интервал 1 s — `setTimeout` (без новых зависимостей, NFR-02).
6. **`src/styles.css`** — `+ .state-action` (курсор pointer, hover — паттерн
   `.launch-icon`) + `:disabled` (приглушение — глобальное
   `button:disabled { opacity: 0.6 }`).

## Затрагиваемые файлы (зона `process-ui/frontend/**`)

- `src/types/task.ts`
- `src/api/tasksApi.ts`
- `src/components/LaunchControl.tsx`
- `src/components/TaskListView.tsx`
- `src/App.tsx`
- `src/styles.css`

## Выверка границ (что НЕ трогаю)

- `process-engine/**`, `process-gateway/**`, `process-model/**` (в т.ч.
  `pom.xml`, `*IT.java`) — 0 изменений (AC-06, NFR-04/05).
- `package.json`/`package-lock.json` — 0 новых зависимостей (NFR-02;
  git diff пустой — проверено).
- Раздел «Процессы» (ProcessListView/моделлер/запуск) — без изменений.
- Кнопка «Запуск» (▶) — поведение без изменений (DEC-006).
- `./mvnw` не запускается (Maven-сборку делает developer параллельно).

## Проверка

- `npx tsc --noEmit` → 0 ошибок;
- `npm run build` → SUCCESS;
- `node tests/bpmnDiagram.unit.mjs` (существующая ручная unit-проверка,
  TASK-011) → 8/8 (нерегрессия каркаса);
- ручной сценарий на стенде — НЕ выполняется (backend параллельно;
  разрешено вызовом).
