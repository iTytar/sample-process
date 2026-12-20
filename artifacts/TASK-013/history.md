# История: TASK-013 — кликабельное состояние задачи (завершение текущего шага процесса)

| Дата | Событие |
|---|---|
| 2026-12-20 | INTAKE: цель, контекст (TASK-012 wait-state, task-events с taskDefinitionKey/taskName, gateway-маршруты). Вопросы Q-01..Q-03 задаются одним пакетом. |
| 2026-12-20 | INTAKE завершён: ответы пользователя → DEC-001 (кликабельно только у задач в процессе с активным шагом), DEC-002 (модель знает текущий шаг и завершает именно его), DEC-003 (после успешного клика состояние не кликабельно). Требования FR-01..05, AC-01..06, NFR-01..06. Переход к ARCHITECTURE. |
| 2026-12-20 | ARCHITECTURE: design.md (рев. 1) + ADR-001..005 + tasks.md (T-01..T-08); вердикт READY_FOR_APPROVAL. Ключевые решения: канал модель→движок — **REST** (существующий steps/complete TASK-012, process-engine 0 изменений, ADR-001); трекер активного шага — JPA-сущность `ActiveProcessStep` (ADR-002); API UI→model — `POST /api/v1/tasks/{id}/complete-step` (ADR-003); сигнал кликабельности — `Task.hasActiveStep` (ADR-004); несколько активных шагов — первый по startedAt ASC (ADR-005). Затронуты: process-model + process-ui; process-engine/process-gateway — 0. Q-ARCH-01 (строка env в compose) → DEC-004 (devops, T-05). step.json записан менеджером. Переход к ARCHITECTURE_APPROVAL. |
