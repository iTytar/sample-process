# Вопросы менеджеру: TASK-013 — ARCHITECTURE_REVIEW, round-01

**Блокирующих вопросов нет.** Вердикт — **APPROVED**, REWORK не
требуется.

Наблюдения (не вопросы, для сведения; подробности —
`review.md` §7):

1. **Зависимость коммита TASK-013 от незакоммиченного TASK-010
   (runtime-семантика Kafka-пути в коммит-снапшоте).** Committed
   `TaskEventService` (6-арг.: `…, pi, taskDefinitionKey, taskName`)
   и committed `TaskEventConsumer` (869dbaa: `…, pi, taskStatus,
   taskDefinitionKey`) — коммит компилируется и unit-зелёный, но
   в изоляции runtime-семантика неверна (taskStatus →
   `taskDefinitionKey`-параметр). Working tree — полностью
   консистентен. Рекомендация: при докоммите TASK-010
   `TaskEventConsumer`/`TaskEventPayload` (model + engine) — одним
   коммитом; не деплоить из чистого коммита `eb02dbc` до этого
   момента.
2. **IT не прогонялись** (T-07/T-08 — тестировщик) — ожидаемо;
   коммит-снапшот несёт устаревшие `*IT.java` (приведение — T-07,
   R13).
3. **Ручной UI-сценарий на стенде не выполнялся** (T-06 — разрешено
   вызовом) — тестировщику/T-08.
4. **Окружение** — роли отчитались: ничего не оставлялось;
   подтверждение очистки — менеджер в delivery-report.
5. **`manifest.json`/`history.md`** — за менеджером (зона менеджера).
