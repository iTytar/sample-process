# TASK-014 — История

| Время (UTC) | Событие |
|---|---|
| 2026-12-22 10:00 | Intake: `requirements.md` (FR-01..07, NFR-01..05, AC-01..05), ответы пользователя Q-USER-01..03 → DEC-001..003. Статус: ARCHITECTURE. |
| 2026-12-22 11:35 | Architecture (architect, round 1): `design.md` (рев. 1), ADR-001..004, `tasks.md` (T-01..T-06), вердикт READY_FOR_DEVELOPMENT. Открыт вопрос Q-ARCH-01 (3 model-IT импортируют удаляемый `model.event.*`; рекомендация — механическое обновление импортов разработчиком по прямому указанию пользователя). Статус: ARCHITECTURE_APPROVAL. |
| 2026-12-22 12:00 | Architecture approval: дизайн согласован пользователем (итерация 1/3) → DEC-004, `approval.md` (APPROVED_BY_USER); Q-ARCH-01 решён вариантом A → DEC-005 (разработчику разрешено механическое обновление только импортов в 3 model-IT в T-05). Статус: DEVELOPMENT. |
| 2026-12-22 13:30 | Development (developer, round 1): T-01..T-06 выполнены; `./mvnw -B verify` — BUILD SUCCESS (308 unit + 159 IT, 0 failures); DEC-005 соблюдён (в 3 model-IT — только импорты); артефакты `02-development/round-01/` (plan, changes, self-check, step.json), вердикт READY_FOR_REVIEW. В коммит не включено внешнее изменение TODO.md. Статус: ARCHITECTURE_REVIEW. |
| 2026-12-22 14:30 | Architecture review (architect, round 1): `round-01/review.md` — вердикт **APPROVED**, 1 расхождение minor (D-01: формулировка design §7). Q-ARCH-02 закрыт → **DEC-006** (интерпретация `TaskEntity.fromDomain`: 5 пользовательских полей; process-поля не переносятся, как в fromDto; код не менять). Design — рев. 2 (текстовая правка §7, основание DEC-006). Статус: TESTING. |
| 2026-12-22 15:00 | Testing (tester, round 1): вердикт **PASS**, покрытие AC 5/5, `./mvnw -B verify` — BUILD SUCCESS (306 unit + 159 IT, 0 failures); новые IT не потребовались; дефектов нет (наблюдение OBS-01: расхождение цифр unit в self-check — 146 vs 144, на AC не влияет). Артефакты `03-testing/round-01/`. Статус: DELIVERY. |
