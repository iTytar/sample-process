# Согласование архитектуры: TASK-013

## Сводка (итерация 1/3)

Дизайн рев. 1 (design.md + ADR-001..005 + tasks.md T-01..T-08):
- Клик по «Состоянию» (только у задач в процессе с активным шагом) → `POST /api/v1/tasks/{id}/complete-step` → process-model завершает у движка именно текущий шаг (существующий REST TASK-012).
- Трекер активного шага — JPA-сущность `ActiveProcessStep` в process-model.
- Сигнал кликабельности — `Task.hasActiveStep`; процесс-engine и gateway — 0 изменений.

## Ответ пользователя (итерация 1/3)

**Запрошены изменения:**

1. `ActiveProcessStep` → назвать **`ProcessStep`**.
2. **У задачи есть состояние — вместо `String` state оно должно быть `ProcessStep`** (id + имя текущего шага): состояние задачи — это сам шаг, а не произвольная строка.

## Вердикт итерации 1

**CHANGES_REQUESTED** (основание DEC-005) → ревизия дизайна (итерация 2/3).

---

## Сводка (итерация 2/3)

Дизайн рев. 2 (DEC-005): сущность `ProcessStep` (таблица `process_step`); **состояние задачи — единый тип `ProcessStep{id, name}`** (in-process — реальный шаг; системные id initial/undefined/completed/unknown); `task_state.state_id`; launchable = state.id=="initial" && pi==null; UI рендерит state.name, кликабельность — из state.id; API `POST /tasks/{id}/complete-step`; ADR-006 (новый), ADR-004 superseded; 5 IT process-model обновляются как следствие.

## Ответ пользователя (итерация 2/3)

**Запрошены изменения:**

1. **`launchable` → `acknoledged`** — чистое переименование флага (уточнено пользователем: логика без изменений — начальное состояние + процесс не запущен; UI-кнопка «Запуск» остаётся).

## Вердикт итерации 2

**CHANGES_REQUESTED** (основание DEC-006) → ревизия дизайна (итерация 3/3 — последняя).
