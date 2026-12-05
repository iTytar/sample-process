# Plan: TASK-008, frontend round-04 (ревизия 2, DEC-010/ADR-007)

- Роль: frontend
- Раунд: 04
- Причина: `DELIVERY_REWORK` (замечание пользователя на сдаче round-03, DEC-010) — ревизия 2 дизайна
- Основание: `00-intake/requirements.md` (AC-08..AC-10), `00-intake/decisions.md` (DEC-010),
  `01-architecture/design.md` (ревизия 2 — §3.2/§3.3/§4.2/§4.3/§5.3), `01-architecture/approval.md`
  (APPROVED_BY_USER), `01-architecture/adr/ADR-007-...md`, `01-architecture/tasks.md` (T-19)

## Цель

UI-часть ревизии 2 (зона `process-ui/frontend/src/**`):

1. В DTO задачи (`types/task.ts`) добавить nullable-поля `processInstanceId: string | null`
   и `processKey: string | null` (AC-10).
2. В таблицу задач (`TaskListView`) добавить колонку «Процесс»: `processKey` + `processInstanceId`,
   при отсутствии процесса (`null`/`undefined`) — `-` (AC-10).
3. После успешного запуска процесса вызвать обратную связь
   `associateTaskProcess` (`POST /api/v1/tasks/{id}/process`, ADR-007 §4.3) и обновить список
   (`refreshCurrent`, FR-07) — чтобы колонка/`launchable` отразили запущенный процесс
   и исключить повторный запуск (AC-08).
4. `associateTaskProcess` добавить в `api/tasksApi.ts` (без изменения остального контракта,
   NFR-05). `LaunchProcessModal` — передать данные запущенного процесса наверх.
5. `launchable` в UI по-прежнему из контракта (`task.launchable`, AC-01/DEC-008): проверить,
   что в логике нет хардкода литерала `'СОЗДАНА'`.

## Закрываемые задачи

UI-часть **T-19** (плюс поддержка AC-08/AC-09/AC-10 через `associateTaskProcess`).
Backend-часть ревизии 2 (T-13..T-18, T-20 — process-model) реализует `developer`; здесь —
только фронтенд-контракт и UI.

## Порядок

1. `types/task.ts` — добавить `processInstanceId: string | null`, `processKey: string | null`
   в `Task`; добавить `TaskProcessLink` (тело `POST /api/v1/tasks/{id}/process`).
2. `api/tasksApi.ts` — добавить `associateTaskProcess(id, body)` → `POST .../{id}/process` → `Task`.
   Остальной контракт (`listTasks`/`createTask`/`changeState`) — без изменений.
3. `components/TaskListView.tsx` — новая колонка «Процесс» + `renderProcess()` (при null — `-`).
4. `components/LaunchProcessModal.tsx` — захватить `processInstanceId` из `startProcess` и
   передать его наверх через `onLaunched(taskId, processKey, processInstanceId)`.
5. `App.tsx` — `onLaunched` вызывает `associateTaskProcess` (обратная связь), затем
   `closeLaunch()` + `refreshCurrent()`; при ошибке привязки — проброс в модал (AC-07).
6. `styles.css` — класс `.process-cell` (моноширинный, перенос длинного UUID).
7. Проверить `npx tsc --noEmit` и `npm run build` (без ошибок, NFR-01/AC-10);
   grep-проверка отсутствия литерала `'СОЗДАНА'` в логике (AC-01/DEC-008).

## Затрагиваемые файлы

- `process-ui/frontend/src/types/task.ts` — + поля процесса, + `TaskProcessLink`
- `process-ui/frontend/src/api/tasksApi.ts` — + `associateTaskProcess`
- `process-ui/frontend/src/components/TaskListView.tsx` — + колонка «Процесс»
- `process-ui/frontend/src/components/LaunchProcessModal.tsx` — + передача `processInstanceId` наверх
- `process-ui/frontend/src/App.tsx` — + обратная связь после запуска
- `process-ui/frontend/src/styles.css` — + `.process-cell`
- `process-ui/frontend/src/components/LaunchControl.tsx`, `api/processesApi.ts` — **без изменений**

## Ограничения

- Без новых зависимостей (NFR-02); относительные пути (NFR-03); без изменений
  `process-*/src/**`, `01-architecture/**`, `03-testing/**`.
- Контракт остального `tasksApi` не менять (NFR-05); `tasksApi` расширяется только
  nullable-полями и новым методом обратной связи.
- Зоны записи: `process-ui/frontend/src/**` + артефакты `02-frontend/round-04/**`.
