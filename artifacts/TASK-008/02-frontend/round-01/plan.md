# План: TASK-008, шаг FRONTEND_DEVELOPMENT, round-01

- Роль: frontend
- Задача: T-11 (UI по design.md §3.3 и ADR-006)
- Ревизия: design.md (ревизия 1), ADR-006; решения DEC-004, DEC-007

## Что делаю

Реализую UI-часть TASK-008 — замена ручной смены статуса на иконку «Запуск» +
модал выбора процесса и запуск процесса с передачей id задачи. Контракт задач
(`tasksApi`, `types/task.ts`) не меняю (NFR-05). Backend не трогаю.

## Задачи (T-11 → разбивка)

1. `api/processesApi.ts` — добавить `startProcess(processKey, taskId)`
   (`POST /api/v1/processes/{key}/start`, тело `{ taskId }`, JSON). Тип ответа
   `StartProcessResponse { processInstanceId }`.
2. `components/LaunchControl.tsx` (**новый**) — нативная иконка «Запуск» (▶),
   отображается только при `currentState === INITIAL_STATE_CONST` (`'СОЗДАНА'`,
   DEC-007); клик → `onLaunch(taskId)`.
3. `components/LaunchProcessModal.tsx` (**новый**) — при открытии список процессов
   (`listProcesses`), `<select>` выбора `processKey`, кнопка «Запустить»;
   запуск через `startProcess`; ошибки (`ApiError.message`, пустой выбор, нет
   процессов) — внутри модала (FR-06/AC-07); после успеха — `onLaunched()`.
4. `components/TaskListView.tsx` — заменить `<StateChangeControl>` на
   `<LaunchControl>`; проп `<onStateChanged>` → `<onLaunch>`.
5. `App.tsx` — состояние `launchTaskId`; рендер `Modal` + `LaunchProcessModal`;
   после запуска — `refreshCurrent()` (FR-07).
6. `components/StateChangeControl.tsx` — **удалить** (больше нигде не используется;
   FR-05, DEC-004).
7. `src/styles.css` — стили для иконки запуска (переиспользую `.state-icon`-паттерн).

## Порядок

1. `processesApi.startProcess` → 2. `LaunchControl` → 3. `LaunchProcessModal` →
4. `TaskListView` → 5. `App.tsx` → 6. удаление `StateChangeControl` → 7. стили.

## Затрагиваемые файлы

- `process-ui/frontend/src/api/processesApi.ts`
- `process-ui/frontend/src/components/LaunchControl.tsx` (новый)
- `process-ui/frontend/src/components/LaunchProcessModal.tsx` (новый)
- `process-ui/frontend/src/components/TaskListView.tsx`
- `process-ui/frontend/src/components/StateChangeControl.tsx` (удаляется)
- `process-ui/frontend/src/App.tsx`
- `process-ui/frontend/src/styles.css`

## Проверка

`npm install` (lock-файл есть, node_modules есть — достаточно `npm ci` при
необходимости), `npx tsc --noEmit`, `npm run build`.

## Вне scope

Backend (`src/main/**`, `pom.xml`, `*IT.java`), `01-architecture/**`, `03-testing/**`,
контракт задач. Не ввожу новые UI-библиотеки и иконочные наборы (NFR-02);
пути — относительные (NFR-03).
