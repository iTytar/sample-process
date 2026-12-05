# Changes: TASK-008, frontend round-02 (DELIVERY_REWORK, DEC-008)

Зона: `process-ui/frontend/src/**`. Backend (`process-*`/src/main), `01-architecture/**`,
`03-testing/**`, `process-gateway` — без изменений. Контракт остального `tasksApi`
(пути, `changeState`, `ApiError`) — без изменений (NFR-05).

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `src/types/task.ts` | В `interface Task` добавлено поле `launchable: boolean` с doc-комментарием | Признак «задача может быть запущена в процесс» из контракта process-model (DEC-008). UI решает о показе иконки по этому признаку, а не по литералу состояния | DEC-008 |
| `src/components/LaunchControl.tsx` | Удалена константа `TASK_STATE_CREATED = 'СОЗДАНА'` и сравнение `currentState === TASK_STATE_CREATED`. Добавлен проп `launchable: boolean`; иконка «Запуск» (▶) рендерится при `launchable === true`. `aria-label` теперь по `taskId`, а не по состоянию | Убирает хардкод `'СОЗДАНА'` из UI (DEC-008). Условие запуска исходит из модели, а не из литерала; `StateChangeControl` остаётся удалённым | DEC-008 / AC-01 |
| `src/components/TaskListView.tsx` | `LaunchControl` получает `launchable={entry.task.launchable}`; обновлён doc-комментарий ячейки «Состояние» | Передаёт признак запускаемости задачи в `LaunchControl` (DEC-008) | DEC-008 |

## Что не изменялось (намеренно)

- `src/api/tasksApi.ts`, `src/components/LaunchProcessModal.tsx`, `src/App.tsx`,
  `src/api/processesApi.ts`, `src/styles.css` — контракт/поведение запуска уже
  реализованы в round-01; DEC-008 не требует их правок.
- `src/components/StateChangeControl.tsx` (удалён в round-01, вне DEC-008) — без изменений.
- Список процессов/пагинация/разделы меню — без изменений (AC-05).

## Замечания

- В `LaunchControl.tsx` остаётся параметр `currentState` — он нужен для отображения
  текста состояния в ячейке; решение о показе иконки теперь полностью по `launchable`,
  литерал `'СОЗДАНА'` из кода UI удалён.
- Поле `launchable` в DTO `Task` заполняется из backend (developer, process-model);
  фронтенд лишь объявляет его в типе. Расхождение между типом и фактическим JSON
  (если backend ещё не отдаёт поле) — контрактная зависимость, отмечена в self-check.
