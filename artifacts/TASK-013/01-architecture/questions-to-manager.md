# Вопросы менеджеру: TASK-013

## DESIGN_REVISION round-03 (рев. 5, DEC-011)

**Новых вопросов нет.** Точный перечень нормализуемых task-типов и
граничные случаи — решение архитектора по прямому поручению
DEC-011, зафиксированы в **ADR-008** и design рев. 5: конвертируются
`Task` (plain), `ServiceTask`, `ScriptTask`, `BusinessRuleTask`,
`SendTask`, `ManualTask`, `ReceiveTask` (решение — конвертируется:
без message-инфраструктуры и tasklist-задачи клик по такому шагу
невозможен, процесс зависнет); **не трогать**: `UserTask` (нативный
wait-state), `CallActivity`, `SubProcess`/`AdHocSubProcess`/
`ImplicitSubProcess`/`Transaction` (не task-узлы).

Наблюдения (не вопросы, для сведения):

1. **R18 — повторный редеплой**: ВСЕМ определениям с non-userTask
   task-узлами (включая отредеплоенные в round-02: `Process_1` с
   plain-шагами, `sampleProcess` v10 с extra-plain-узлом `test_id`)
   нужно **ещё раз** перезагрузить через UI после round-03 —
   отразить в delivery-report round-03 (ручной чек-лист).
2. **R17 — `receiveTask`**: для пользователя это изменение
   семантики («ждёт сообщение» → «ждёт клик»); в движке механизма
   сообщений никогда не было — сообщить в delivery-report round-03
   одним пунктом «известные ограничения/изменения».
3. **Zones round-03**: process-engine (main+unit) + артефакты;
   process-model/process-ui/process-gateway/pom — 0 изменений
   (T-09/T-10/T-11 — tasks.md).
4. **`manifest.json`/`history.md`** — за менеджером (зона менеджера).

---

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
