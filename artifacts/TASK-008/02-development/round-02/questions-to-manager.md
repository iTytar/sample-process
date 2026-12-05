# Questions to manager — TASK-008, 02-development, round-02 (developer)

Блокирующих вопросов **нет**. Ниже — один пункт на информирование (решение не
требуется, только передача в REVIEW/frontend).

## Q-DEV-02 (зафиксировано, решения не требуется)
- **Контекст:** DEC-008 требует, чтобы UI отрисовывал иконку «Запуск» по
  `task.launchable`. Backend-часть (поле `launchable` в DTO задачи, вычисление
  из `process-model.task.initial-state`) выполнена и покрыта unit-тестами.
  Frontend-часть (тип `Task` уже содержит `launchable` в `types/task.ts`, но в
  `TaskListView.tsx` в `LaunchControl` поле `launchable` **не передаётся** —
  компонент получает только `taskId/currentState/onLaunch`) — зона `frontend`.
- **Почему не блокирует разработчика:** это разделение зон (AGENTS.md):
  `process-ui/**` — зона frontend, а не developer.
- **Варианты:** A) frontend в шаге FRONTEND_DEVELOPMENT передаёт
  `launchable={entry.task.launchable}` в `LaunchControl` и убирает сравнение с
  литералом `'СОЗДАНА'` — **рекомендация**; B) трактовать как дефект
  разработчика (отклонено — контракт с бэкенда уже готов, дело в рендере UI).
- **Рекомендация:** вариант A; вердикт разработчика `READY_FOR_REVIEW`.
