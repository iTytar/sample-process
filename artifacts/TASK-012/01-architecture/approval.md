# Architecture Approval: TASK-012

- Роль: manager (шаг ARCHITECTURE_APPROVAL)
- Итерация: 1/3 — запрошены изменения (DEC-008); 2/3 — ожидает повторного согласования

## Сводка (итерация 1)

- **Цель**: все шаги (serviceTask и userTask), задеплоенные через `POST /api/v1/processes`, получают единую стандартную реализацию на стороне движка; шаг «ждёт» внешнего «закончить шаг»; входной Kafka-топик `step-completions` + REST `POST /api/v1/processes/{pi}/steps/complete`; «шаг начат» = существующий `STARTED` в `task-events`.
- **Ключевые ADR**: ADR-001 (нормализация serviceTask→userTask + завершение `taskService.complete`), ADR-002 (нормализация в `deployProcess`, хранимое XML = нормализованное), ADR-003 (входной топик), ADR-004 (REST), ADR-005 (единая точка `StepCompletionService`).

## Ответ пользователя (итерация 1)

**Запрошены изменения** (DEC-008):
1. `sampleProcess` — **тоже нормализовать** (демо ждёт «закончить шаг» как любой процесс).
2. В качестве шага использовать **`id` шага** (activity id), а не имя.
3. **`name` шага тоже передаётся** — отдельный DTO **`ProcessStep` с параметрами `id` и `name`**.

## Итог повторного согласования (итерация 2/3)

**Согласовать** — пользователь утвердил дизайн рев. 2.

## Вердикт

**APPROVED_BY_USER** — итерация 2/3, основание `DEC-009`. Переход: DEVELOPMENT (backend T-01..T-05, затем frontend T-06, IT T-07..T-08).
