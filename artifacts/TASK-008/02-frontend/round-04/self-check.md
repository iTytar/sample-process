# Self-check: TASK-008, frontend round-04 (ревизия 2, DEC-010/ADR-007)

## Команды

Выполнялись из `process-ui/frontend` (lock-файл и `node_modules` присутствуют — установка —
`npm ci` согласно стеку перед сборкой).

| Команда | Результат |
|---|---|
| `npm ci` | **OK** — чистая установка по lock-файлу (added 250 packages), exit 0 |
| `npx tsc --noEmit` | **0 errors** (strict; `noUnusedLocals`/`noUnusedParameters` — без замечаний) |
| `npm run build` (`vite build`, после `npm ci`) | **BUILD SUCCESS** — `dist/` собран: 41 module, 154.64 kB JS / 3.27 kB CSS |

`npm ci` выполнен после проверки сборки (для подтверждения чистого пути); `package.json`
не изменён (NFR-02 — новых зависимостей нет), lock-файл стабилен.

## Покрытие требований (UI-скоуп)

| AC/требование | Как покрыто | Статус (UI) |
|---|---|---|
| AC-01 (иконка только для запускаемых) | `LaunchControl` рендерит иконку по `task.launchable` из контракта; литерала `'СОЗДАНА'` в логике нет (grep — только JSDoc-комментарий) | OK |
| AC-02/AC-03/AC-07 (модал, запуск, ошибки) | Не менялось в этом раунде; запуск → `startProcess`, ошибки в модале; при ошибке привязки модал остаётся открытым (AC-07) | OK |
| AC-05 (нет ручной смены) | `StateChangeControl` не используется; `changeState` в `tasksApi` остаётся как неиспользуемый экспорт (обратная совместимость), но из UI не вызывается | OK |
| AC-08 (защита от повторного запуска) | После `202` вызывается `associateTaskProcess` → backend пишет `processInstanceId` → `launchable` станет `false`; повторный `POST /{id}/process` → 409 (обрабатывается как ошибка в модале) | OK (UI-часть; backend гарантирует 409) |
| AC-09 (переходное «НЕ ОПРЕДЕЛЕНО») | Обратная связь `associateTaskProcess` вызывает запись «НЕ ОПРЕДЕЛЕНО» в process-model; UI показывает обновлённый `currentState.state` после `refreshCurrent` | OK (UI-часть) |
| AC-10 (колонка «процесс») | `Task` получил `processKey`/`processInstanceId` (nullable); `TaskListView` — колонка «Процесс» с `renderProcess` (при `null`/`undefined` — `-`) | OK |
| FR-07 (обновление списка после запуска) | `App.onLaunched` после успешной привязки вызывает `refreshCurrent()` | OK |
| NFR-02 (без новых зависимостей) | `package.json` не изменён | OK |
| NFR-03 (относительные пути) | `tasksApi`/`processesApi` используют относительные `/api/v1/...` | OK |
| NFR-05 (без регресса контракта `tasksApi`) | Добавлен только `associateTaskProcess` + nullable-поля; `listTasks`/`createTask`/`changeState` не изменены | OK |

## Проверка отсутствия хардкода `'СОЗДАНА'`

`grep -rn "СОЗДАНА" process-ui/frontend/src` → единственное совпадение — JSDoc-комментарий
в `LaunchControl.tsx` (поясняет, что иконка управляется `launchable`, а не литералом).
Хардкода в исполняемом коде нет (AC-01/DEC-008). Повторного появления литерала не допущено.

## Известные ограничения

- UI не подтверждает фактическую привязку к процессу end-to-end (требует live backend +
  Kafka): полный сценарий AC-03/AC-04/AC-08/AC-09 закрывается IT тестировщика
  (`03-testing/*IT.java`), здесь проверен только типаж/сборка и соответствие контракту.
- Наличие `processKey`/`processInstanceId` в ответе process-model зависит от backend
  (developer, T-13..T-18). При отсутствии полей в ответе старых версий backend значения
  будут `undefined` — `renderProcess` их безопасно трактует как «нет процесса» (`-`).
- Дизайн-специфическое решение про размещение `associateTaskProcess` (App vs модал)
  рассмотрено в `changes.md` (Примечания к решению) — согласуется с AC-07 и design.md §3.3.
