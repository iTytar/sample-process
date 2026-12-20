# Вопросы менеджеру: TASK-013

## ARCHITECTURE_REVIEW round-02 (рев. 4, DEC-009 + DEC-010)

**Новых вопросов нет.** Q-DEV-01 (developer) закрыт решением менеджера
**DEC-010** (вариант B) — реализован в round-02, демо —
`02-development/round-02/self-check.md` §4, сверка —
`round-02/review.md` §2.2. Вердикт — **APPROVED**, синхронизация
design/ADR (рев. 4 + ADR-007) выполнена в рамках шага.

Наблюдения (не вопросы, для сведения):

1. **`git show --stat 7722f2f`** — shell у architect запрещён
   permissions; зоны верифицированы по declared-списку путей
   разработчика + сверке working tree (review §5). Рекомендация:
   зафиксировать вывод `git show --stat 7722f2f` в `manifest.json`
   при переходе шага.
2. **TESTING round-02**: нерегрессия IT process-engine (TASK-012) —
   **ОБЯЗАТЕЛЬНА** (DEC-010, design §14 AC-06 рев. 4); новый IT-кейс
   no-op после `PROCESS_COMPLETED` (DEC-009); ручной сценарий — по
   **отредеплоенным** процессам (R15); Jib-образы process-model/
   process-engine уже в docker daemon (self-check round-02 §5).
3. **`manifest.json`/`history.md`** — за менеджером (зона менеджера).

---

## ARCHITECTURE_REVIEW round-01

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
