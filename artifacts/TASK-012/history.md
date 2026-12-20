# History: TASK-012

| Дата | Событие |
|---|---|
| 2026-12-20 | INTAKE: requirements/questions созданы; ответы пользователя на Q-MGR-01..05 → DEC-001..DEC-005 (стандартная реализация всегда, на бэке, для всех задач; выходной топик task-events; контракт {processInstanceId, step}; REST-эндпоинт — да). Переход в ARCHITECTURE. |
| 2026-12-20 | ARCHITECTURE: design.md (рев. 1) + ADR-001..005 + tasks.md (T-01..T-08); вердикт READY_FOR_DEVELOPMENT. Механизм ожидания — нормализация serviceTask→userTask при REST-деплое + единое завершение taskService.complete (ADR-001); входной топик step-completions (ADR-003); REST POST /api/v1/processes/{pi}/steps/complete (ADR-004); единая точка StepCompletionService (ADR-005). Q-ARCH-01 → DEC-006 (демо не нормализуется), Q-ARCH-02 → DEC-007 (2 IT-теста TASK-011 обновляются как следствие DEC-001). Переход в ARCHITECTURE_APPROVAL. |
| 2026-12-20 | ARCHITECTURE_APPROVAL итерация 1/3: **запрошены изменения** (DEC-008): (1) sampleProcess тоже нормализовать (DEC-006 пересмотрен); (2) «закончить шаг» — корреляция по **id шага** (activity id), не по имени; (3) имя шага тоже передаётся — отдельный DTO `ProcessStep{id, name}`; контракт `{"processInstanceId","step":{"id","name"}}`. Ревизия design.md (→ рев. 2) + затронутых ADR. Переход к DESIGN_REVISION. |
