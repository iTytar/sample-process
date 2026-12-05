# Дефекты: TASK-008 — 03-testing, round-04

Дефектов **не обнаружено**.

- Закрытый ранее `DEF-001` (round-02, blocker, DEC-009) — `verified`/`closed` (см. round-02/03),
  в этом раунде на регресс не вышел (`POST /api/v1/tasks` без `launchable` → 201).
- Плановый хэндофф `Q-DEV-01` (round-04): устаревший контракт ревизии 1 в
  `TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState` — **НЕ дефект**;
  подтверждён `ARCHITECTURE_REVIEW round-04 §4` (design §11 AC-09). Устранён тестировщиком
  обновлением контракта IT до «НЕ ОПРЕДЕЛЕНО» (зона `*IT.java`). Никакого подгона теста
  под баг — тест приведён к одобренной ревизии 2.
- Новых дефектов (`blocker`/`major`/`minor`) нет.
