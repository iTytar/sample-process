# Changes: TASK-008, frontend round-04 (ревизия 2, DEC-010/ADR-007)

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `src/types/task.ts` | В интерфейс `Task` добавлены поля `processKey: string \| null` и `processInstanceId: string \| null`; добавлен интерфейс `TaskProcessLink { processKey; processInstanceId }` | Контракт process-model ревизии 2 (design.md §4.2/§4.3, AC-10): отображение колонки «Процесс» и тело эндпоинта обратной связи | T-19 |
| `src/api/tasksApi.ts` | Добавлен метод `associateTaskProcess(id, body)` → `POST /api/v1/tasks/{id}/process`, тело `TaskProcessLink`, `200` → `Task`; остальной контракт (`listTasks`/`createTask`/`changeState`) не менялся | Обратная связь после `202` от `start` (ADR-007 §4.3): мгновенная запись `processInstanceId`/`processKey` и переходное «НЕ ОПРЕДЕЛЕНО»; блокировка повторного запуска (AC-08). `tasksApi` расширен только добавочным методом/полями (NFR-05) | T-19 |
| `src/components/TaskListView.tsx` | Добавлена колонка «Процесс» (`<th>`) + ячейка с `renderProcess(entry.task)`; добавлен хелпер `renderProcess` (склейка `processKey` + `processInstanceId`, `-` при отсутствии процесса); добавлен импорт `Task` | AC-10: показывать `processInstanceId` + `processKey` у задачи, при `null`/`undefined` — `-` | T-19 |
| `src/components/LaunchProcessModal.tsx` | `onLaunched` стала асинхронной `(taskId, processKey, processInstanceId) => Promise<void>`; `handleSubmit` захватывает `result.processInstanceId` из `startProcess` (202) и передаёт его вместе с `selectedKey` наверх; при ошибке привязки — промис отбрасывается, модал остаётся открытым с ошибкой | Передать данные запущенного процесса для обратной связи (design.md §3.3, Т-19); сохранить AC-07 (ошибка → модал не закрывается, список не обновляется) | T-19 |
| `src/App.tsx` | `onLaunched` асинхронная: вызывает `associateTaskProcess(taskId, { processKey, processInstanceId })` (обратная связь), при успехе — `closeLaunch()` + `refreshCurrent()` (FR-07); при ошибке — пробрасывает ошибку в модал (AC-07), не закрывая/не обновляя. Добавлен импорт `associateTaskProcess` | После запуска привязать задачу к процессу и обновить список, чтобы колонка «Процесс» и `launchable` отразили запущенный процесс (FR-07, AC-08/AC-10) | T-19 |
| `src/styles.css` | Добавлен класс `.process-cell` (моноширинный шрифт, `word-break: break-all`) | Аккуратный вывод длинного `userInstanceId` в новой колонке без переполнения таблицы | T-19 |
| `src/components/LaunchControl.tsx` | **Без изменений** | Иконка «Запуск» по-прежнему по `task.launchable` из контракта (AC-01/DEC-008) — хардкода литерала `'СОЗДАНА'` в логике нет | T-19 |
| `src/api/processesApi.ts` | **Без изменений** | `startProcess` уже возвращает `StartProcessResponse{ processInstanceId }` (ADR-001); отдельного метода не требуется | T-19 |

## Примечания к решению

- **Обратная связь в `App.onLaunched` (по design.md §3.3), а не в `LaunchProcessModal`:**
  design.md §3.3/§3.3 явно размещает вызов `associateTaskProcess` в `App.tsx` после успешного
  запуска, затем `refreshCurrent()`. Чтобы при этом сохранить AC-07 (ошибка привязки
  отображается в модале, список не обновляется, модал не закрывается — T-19 «При ошибке
  привязки — показать в модале, не закрывать без успешного refresh»), `onLaunched` объявлена
  асинхронной и при ошибке привязки отбрасывает промис; `LaunchProcessModal` её `await`-ит и
  показывает ошибку в собственном `error`-состоянии. При успехе App закрывает модал и
  перезагружает список (FR-07).
- **`renderProcess` учитывает кейс `processKey == null` при записанном `processInstanceId`**
  (ADR-007 §5.5 — резервная запись идентификатора потребителем без `processKey`): тогда
  показывается только `processInstanceId`, а не `-`. Требование AC-10 «при отсутствии
  процесса — `-`» интерпретировано как «когда процесса нет вообще» (оба поля пусты).
- **`launchable`** остаётся `boolean` из контракта. Backend (developer) в ревизии 2 вычисляет
  `launchable = state==initial && processInstanceId==null`; UI не менял логику иконки
  (AC-01/DEC-008). Не хардкодим литерал `'СОЗДАНА'`.
