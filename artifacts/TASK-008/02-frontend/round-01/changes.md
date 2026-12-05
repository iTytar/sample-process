# Changes: TASK-008, frontend round-01 (UI, T-11)

Зона: `process-ui/frontend/src/**`. Backend, `01-architecture/**`, `03-testing/**`,
`process-gateway` — без изменений. Контракт задач (`tasksApi`, `types/task.ts`) — без изменений (NFR-05).

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `src/api/processesApi.ts` | Добавлены `interface StartProcessResponse { processInstanceId }` и функция `startProcess(processKey, taskId)` — `POST /api/v1/processes/{key}/start`, тело `{ taskId }`, `Content-Type: application/json` | Запуск процесса с передачей id задачи (ADR-001/DEC-002, FR-03). Путь относительный (NFR-03) | T-11 |
| `src/components/LaunchControl.tsx` | **Новый.** Экспорт `TASK_STATE_CREATED = 'СОЗДАНА'` (DEC-007) и компонент: иконка ▶ отображается только при `currentState === TASK_STATE_CREATED`, иначе только текст состояния; клик → `onLaunch(taskId)` | Иконка «Запуск» только для «СОЗДАНА» (FR-01/FR-02/AC-01). Нативная иконка (NFR-02) | T-11 |
| `src/components/LaunchProcessModal.tsx` | **Новый.** При открытии — `listProcesses()`; `<select>` выбора `processKey`; кнопка «Запустить» → `startProcess(processKey, taskId)`; после 202 — `onLaunched()`; ошибки (нет процессов / пустой выбор / `ApiError.message`) в error-блоке внутри модала, модал не закрывается | Модал выбора и запуска процесса (FR-03/FR-06/FR-07, AC-02/AC-03/AC-07) | T-11 |
| `src/components/TaskListView.tsx` | `<StateChangeControl>` заменён на `<LaunchControl>`; проп `onStateChanged: () => void` → `onLaunch: (taskId) => void`; обновлён комментарий | Удаление ручной смены статуса из строки, иконка запуска (FR-05/DEC-004); список/пагинация без изменений (AC-05) | T-11 |
| `src/components/StateChangeControl.tsx` | **Удалён** (больше нигде не используется в `process-ui/frontend/src`) | Инлайн-редактор ручной смены статуса удалён из UI (FR-05/DEC-004) | T-11 |
| `src/App.tsx` | Добавлено состояние `launchTaskId`; рендер `Modal` + `LaunchProcessModal`; после успеха — `refreshCurrent()` (перезапрос текущей страницы); `TaskListView` получает `onLaunch={openLaunch}`; обновлён doc-комментарий | Состояние запуска; FR-07 (обновление списка), рендер модала (AC-02) | T-11 |
| `src/styles.css` | Добавлены `.launch-icon`, `.launch-icon:hover` (паттерн `.state-icon`) и `.launch-task` | Стили иконки запуска и подписи задачи в модале (NFR-02, нативно) | T-11 |

## Замечания

- `changeState` в `src/api/tasksApi.ts` остаётся в контракте (не вызывается из UI).
  Это осознанно: `PUT /api/v1/tasks/{id}/state` сохраняется в backend для обратной
  совместимости (ограничение requirements.md, NFR-05). Строки/контракт `tasksApi`,
  `types/task.ts` не менялись.
- Мёртвые CSS-правила `.state-edit`, `.state-error` остаются в `styles.css`
  (безвредны, удаление не влияет на сборку). Оставлены для минимизации диффа.
