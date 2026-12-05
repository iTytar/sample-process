# Plan: TASK-008, frontend round-02 (DELIVERY_REWORK, DEC-008)

- Роль: frontend
- Раунд: 02
- Причина: `DELIVERY_REWORK` (замечание пользователя на сдаче, DEC-008)
- Основание: `00-intake/decisions.md` (DEC-008), `01-architecture/design.md`,
  `01-architecture/adr/ADR-006-ui-launch-icon.md`, `02-frontend/round-01/changes.md`

## Цель

Убрать хардкод литерала `'СОЗДАНА'` (`TASK_STATE_CREATED`) из UI и перенести
запускаемость задачи в модель. По DEC-008 контракт process-model добавляет в DTO
задачи признак `launchable: boolean`, вычисляемый из `process-model.task.initial-state`
(конфигурируемо, DEC-005). UI показывает иконку «Запуск» по `task.launchable`,
а не по сравнению с литералом.

## Закрываемые задачи

UI-часть DEC-008 (пользовательское замечание). Backend (`process-model` DTO
`launchable`) реализует developer; здесь — только фронтенд-контракт и UI.

## Порядок

1. `types/task.ts` — добавить поле `launchable: boolean` в DTO `Task`.
2. `components/LaunchControl.tsx` — удалить константу `TASK_STATE_CREATED` и сравнение
   с литералом; добавлять проп `launchable: boolean` и показывать иконку по нему.
   `StateChangeControl.tsx` остаётся удалённым (без изменений).
3. `components/TaskListView.tsx` — передавать `entry.task.launchable` в `LaunchControl`.
4. Проверить `npx tsc --noEmit` и `npm run build` (без ошибок).

## Затрагиваемые файлы

- `process-ui/frontend/src/types/task.ts`
- `process-ui/frontend/src/components/LaunchControl.tsx`
- `process-ui/frontend/src/components/TaskListView.tsx`
- `process-ui/frontend/src/api/tasksApi.ts` — **без изменений** (контракт, NFR-05)
- `process-ui/frontend/src/components/LaunchProcessModal.tsx`, `App.tsx`, `processesApi.ts`,
  `styles.css` — **без изменений**

## Ограничения

- Без новых зависимостей (NFR-02), относительные пути (NFR-03).
- Контракт остального `tasksApi` не менять (NFR-05).
- Зоны записи: `process-ui/frontend/src/**` + артефакты `02-frontend/round-02/**`.
