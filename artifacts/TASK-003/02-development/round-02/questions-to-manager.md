# Вопросы менеджеру — TASK-003, round-02 (02-development)

- Роль: developer
- Шаг: 02-development, round 02
- Дата: 2026-12-02

## Q-DEV-01 (non-blocking / подтверждение): версия `kafka-clients` — 4.1.2

- Контекст: для устранения DEF-001 зафиксировано свойство `<kafka.version>4.1.2</kafka.version>`
  в `process-engine/pom.xml`. Причина: импортированный BOM `spring-boot-dependencies:4.0.4`
  управляет kafka-стеком на **4.1.2** (`<kafka.version>4.1.2</kafka.version>`), и это —
  внутренне согласованная с `spring-kafka/spring-kafka-test:4.0.4` линия (обе версии
  разрешают `NoClassDefFoundError: Exit$Procedure` — класс `Exit` в 4.1.x лежит в
  `org.apache.kafka.common.utils`, а не в `.internals`). Родитель `spring-boot-starter-parent:4.2.0`
  тянул 4.4.0.
- Почему вопрос: в задании допускались и `4.1.1` (как объявляет `spring-kafka:4.0.4`),
  и `4.1.2` (как управляет Boot BOM 4.0.4) — разница между выбором «версия, объявленная
  spring-kafka» и «версия, согласованная с импортированным BOM». Ниже — рекомендация.
- Варианты: A) **4.1.2** (согласовано с импортированным BOM 4.0.4; `kafka-server` тоже
  4.1.2 — целостный kafka-стек). B) **4.1.1** (как объявляет `spring-kafka:4.0.4`).
- Рекомендация: **A (4.1.2)** — сохраняет согласованность с уже импортированным BOM
  4.0.4 и `kafka-server`; проверено на `dependency:tree` (kafka-clients/kafka-server = 4.1.2)
  и зелёным стартом embedded-брокера в `ProcessLifecycleEventsIT`.
- Статус: **не блокирует**; прошу подтвердить/отразить выбор (при ответе B — меняется
  одна строка свойства).

## Q-DEV-02 (BLOCKER): `data.taskId` в событии **STARTED** невозможно получить
через `ExecutionListener start` для user-task — конфликт ADR-002 ↔ DEC-012

- Контекст: после устранения DEF-002 процесс корректно доходит до task-узла `sampleTask`,
  события публикуются, но IT `ProcessLifecycleEventsIT` падает на AC-05:
  `assertStartedEvent:148 — data.taskId = "" (пустой)` вместо не-null.
  Диагностика (`resolveTaskId` в `TaskEventPublishingListener`, лог WARN) показала фактический
  порядок событий для user-task в Camunda 7.24:
  ```
  eventName=start currentActivityId=sampleTask  pi=4  size=0 firstId=none   <-- задача ЕЩЁ НЕ создана
  eventName=end   currentActivityId=sampleTask  pi=4  size=1 firstId=7
  ```
  То есть **`ExecutionListener` с `event="start"` срабатывает ДО создания Camunda-задачи**,
  поэтому `taskService.createTaskQuery()...list()` возвращает `0` записей и `taskId` не
  резолвится → `data.taskId = null/пустой` в STARTED.
- Почему блокирует: design.md §9.2/§10 и ADR-002 (механизм — `ExecutionListener start/end`)
  предполагают, что `taskId` в STARTED можно получить через `TaskService` в слушателе
  `start`, а DEC-012/AC-05 требуют **не-null** `taskId` в STARTED. Фактически для user-task
  это невозможно в `ExecutionListener start` (задача создаётся ПОСЛЕ старта узла; для
  service-task задачи нет вовсе). Дизайн внутренне противоречив; менять механизм публикации —
  архитектурное решение (ADR-002/DEC-012 — зона архитектора/менеджера), не «чинка на месте».
  Без решения IT не зелёный ⇒ Testing gate (AC-03/04/05, AC-01) не закрыт.
- Варианты:
  - A) **Публиковать STARTED/COMPLETED через `TaskListener` (create/complete) на user-узле**
    (бина получает `Task` с готовым `getId()`): `create` → STARTED (`taskId` не-null),
    `complete` → COMPLETED. Минимальное изменение для единственного задеплоенного user-task;
    выполняется в зоне разработчика (src/main bpmn + слушатель). **Минус:** `TaskListener`
    не покрывает service-task (FR-04), поэтому для service-узлов потребуется дополнительное
    решение (либо оставить `ExecutionListener` на сервисных узлах, либо признать, что в
    минимальном процессе их нет).
  - B) **Сохранить `ExecutionListener`, но в STARTED допустить `null`/пустой `taskId`**
    (расширить DEC-012). **Минус:** противоречит уже согласованному AC-05/DEC-012
    (пользователь подтвердил не-null в STARTED) и снимает требование AC-05 к проверке IT.
  - C) **Гибрид:** `ExecutionListener` для COMPLETED (работает, `taskId` резолвится),
    `TaskListener(create)` для STARTED на user-узле. Чуть сложнее, но сохраняет
    ExecutionListener-обвязку.
- Рекомендация: **A (или C)** — `TaskListener(create)/(complete)` на user-узле даёт
  достоверный не-null `taskId` в STARTED и удовлетворяет AC-05/DEC-012. Прошу утвердить
  механизм (это меняет ADR-002/design §9.1 — зона архитектора) либо, если предпочтителен
  вариант B, зафиксировать ослабление DEC-012/AC-05 решением `DEC-...`.
- Статус: **блокирует** (`BUILD FAILURE` из-за единственного оставшегося падения IT
  на `data.taskId`).
