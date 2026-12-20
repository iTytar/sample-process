# History: TASK-011

| Дата | Событие |
|---|---|
| 2026-12-20 | INTAKE: созданы requirements/questions/decisions; ответы пользователя на Q-MGR-01..04 → DEC-001..DEC-004. Переход в ARCHITECTURE. |
| 2026-12-20 | ARCHITECTURE: design.md (рев. 1) + ADR-001..004 + tasks.md (T-01..T-07); вердикт READY_FOR_DEVELOPMENT; Q-ARCH-01 закрыт менеджером → DEC-005 (замена `camunda-bpmn-js-properties-panel` → `bpmn-js-properties-panel@5.0.0` + behaviors, намерение DEC-001 сохранено). Переход в ARCHITECTURE_APPROVAL. |
| 2026-12-20 | ARCHITECTURE_APPROVAL: пользователь согласовал (итерация 1/3) → `approval.md` = APPROVED_BY_USER, DEC-006. Переход к разработке (frontend, задача UI-скоуп, T-01..T-07). |
| 2026-12-20 | FRONTEND_DEVELOPMENT round-01: T-01..T-07 закрыты (гейт T-01 PASS — Camunda-7 provider в `bpmn-js-properties-panel@5.0.0`, фолбэк не потребовался; фактический API отличается от псевдокода design §9.2 — зафиксировано в plan.md); unit 12/12, tsc/npm build/`./mvnw -B verify` — зелёные (коммит `9cddfed`); вердикт READY_FOR_REVIEW. Известно: коммит шага включает всю зону `process-ui/frontend/**` (в т.ч. незакоммиченные изменения TASK-009 — аналог DEC-008 TASK-009); незакоммиченные backend-изменения других задач в дереве сохранены. Переход к ARCHITECTURE_REVIEW. |
| 2026-12-20 | ARCHITECTURE_REVIEW round-01: вердикт **APPROVED** (review.md): ADR-001..004 соблюдены, отклонение фактического API 5.0.0 — легитимное (псевдокод design §9.2, уточнение T-01), ревизия design не требуется. Наблюдения: D-1 (коммит TASK-011 включает чужую работу зоны frontend — учесть при приёмке), D-2 (dist +0,97 MB), D-3 (браузерный ручной сценарий — в TESTING/DELIVERY), D-4 (старые бандлы в target, вне scope). Переход к TESTING. |
