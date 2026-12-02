# Отчёт о тестировании — TASK-003, round-02 (TESTING)

- Роль: tester
- Раунд: 02
- Модуль: `process-engine`
- Дата: 2026-12-02
- Вердикт: **PASS**

## Окружение

| Параметр | Значение |
|---|---|
| ОС / JVM | Linux; `java -version` = OpenJDK **25.0.3** (проект собирается с `release 21`, `java.version=21`; JDK 25 валиден для компиляции в release 21) |
| Сборщик | Maven Wrapper `./mvnw` (из корня) |
| Родитель | `process-parent` (Boot 4.2.0); модуль `process-engine` — **Boot 4.0.4 / Spring 7.0.6 / Jackson 3.1.0 / micrometer 1.16.4** (понижение DEC-010/015) |
| Camunda | standalone-ядро `camunda-engine` + `camunda-engine-spring-6` 7.24.0 (DEC-017); `SpringProcessEngineConfiguration`, `processEngineName=taskEngine`, `HISTORY_AUDIT` |
| Kafka | `spring-kafka`/`spring-kafka-test` 4.0.4; `kafka-clients`/`kafka-server` **4.1.2** (зафиксированы в pom, `<kafka.version>`, DEC-001 closed) |
| Камunda-листенеры | `@EmbeddedKafka(partitions=1, topics="task-events")` — встроенный брокер, без внешнего кластера (NFR-03) |

Замечание по окружению: DEF-001 (round-01, `NoClassDefFoundError: Exit$Procedure` из-за
`kafka-clients` 4.4.0) и DEF-002 (round-01, ENGINE-16004 `delegateExpression` не резолвится)
**устранены** в round-02/round-03: в `pom.xml` зафиксирован `<kafka.version>4.1.2</kafka.version>`,
а standalone-конфигурация движка резолвит Spring-бины слушателей через `delegateExpression`.
Встроенный брокер теперь стартует, процессы достигают узла и публикуют 4 события.

## Файлы интеграционных тестов (зона тестировщика, round-02)

| Файл | Изменение | Проверяет |
|---|---|---|
| `ProcessLifecycleEventsIT.java` | **переписан** под гибрид (4 события, DEC-018) | AC-03/04/05 + часть AC-06: start → 202 → complete → **4** события в порядке STARTED → TASK_CREATED → TASK_COMPLETED → COMPLETED, CloudEvents-контракт, неизменный `processInstanceId`, двухуровневый `data.taskId` |
| `ProcessStartApiIT.java` | **без изменений** (наследуется) | AC-06: 202 + pi; blank `processKey` → 400; несуществующий → 404 |

> `ProcessStartApiIT` не использует `@EmbeddedKafka` (контракт AC-06 не зависит от брокера);
> оставлен как есть по заданию. Связанные комментарии в файле (про DEF-001, «брокер не
> стартует») — исторические от round-01; брокер сейчас работает, на результат не влияют.

## Команды и результаты

### 1. Модульная сборка с IT
`./mvnw -B -pl process-engine verify`
- surefire (unit): **28 / 28 PASS** — `CloudEventTest`(7), `ProcessControllerTest`(4),
  `TaskEventPublishingListenerTest`(3), `TaskEventPublishingTaskListenerTest`(3),
  `EngineApplicationTests.contextLoads`(1, AC-02), `KafkaTaskEventPublisherTest`(5),
  `ProcessServiceTest`(4), `ModuleInfoTest`(1).
- failsafe (IT): **4 / 4 PASS**:
  - `ProcessLifecycleEventsIT.startAndCompletePublishesFourHybridEventsInOrder` → **PASS** (AC-03/04/05);
  - `ProcessStartApiIT.startSampleProcessReturns202WithProcessInstanceId` → **PASS** (202, AC-06);
  - `ProcessStartApiIT.blankProcessKeyReturns400` → **PASS** (400);
  - `ProcessStartApiIT.nonexistentProcessReturns404` → **PASS** (404).
- Итог: **BUILD SUCCESS**.

### 2. Корневая сборка (AC-01)
`./mvnw -B verify`
- Reactor summary: `process-parent` SUCCESS, `process-ui` SUCCESS, `process-gateway` SUCCESS,
  `process-model` SUCCESS, `process-engine` SUCCESS.
- Итог: **BUILD SUCCESS** (все 5 модулей, разнобой Boot 4.0.x/4.2.0 не ломает целостность реактора).

### Доказательство из failsafe-отчёта (модуль)

```
process-engine/target/failsafe-reports/...ProcessLifecycleEventsIT.txt
Tests run: 1, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 5.874 s
process-engine/target/failsafe-reports/...ProcessStartApiIT.txt
Tests run: 3, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.865 s
```

## Подтверждённое фактическое поведение (гибрид, 4 события)

Для user-task `sampleTask` процесса `sampleProcess` (порядок по design §9.1.1/§12.2,
AD-018) публикуются **ровно 4** события `task-events` с неизменным `processInstanceId`:

| # | `type` | `data.eventType` | `data.taskId` | Уровень |
|---|---|---|---|---|
| 1 | `net.tyt.process.task.started` | `STARTED` | `null` (NullNode) | node (ExecutionListener start) |
| 2 | `net.tyt.process.task.task-created` | `TASK_CREATED` | **не-null** (== id user-task) | task (TaskListener create) |
| 3 | `net.tyt.process.task.task-completed` | `TASK_COMPLETED` | **не-null** (== id user-task) | task (TaskListener complete) |
| 4 | `net.tyt.process.task.completed` | `COMPLETED` | `null` (NullNode) | node (ExecutionListener end) |

У каждого события: `specversion=1.0`, `id` — UUID, `source=process-engine`,
`subject=processInstanceId:sampleTask`, `datacontenttype=application/json`,
`data.{processInstanceId, taskDefinitionKey=sampleTask, eventType, timestamp(ISO-8601 Z)}`;
`time` — ISO-8601 UTC (Z). Семантика `data.taskId` полностью соответствует DEC-018
(пересмотр DEC-012): node — `null`, task — не-null.

> События 2 и 3 проверены на равенство `taskId` id завершаемой user-task, что подтверждает
> корректность resource-уровневого `taskId` (закрывает исходное требование Q-DEV-02).

## Матрица покрытия AC

| AC | Ожидание | Факт | Итог |
|---|---|---|---|
| AC-01 | корневой `./mvnw -B verify` → BUILD SUCCESS | BUILD SUCCESS (5 модулей) | ✅ |
| AC-02 | движок Camunda поднимается | `EngineApplicationTests.contextLoads` PASS (`taskEngine` через `ProcessEngineConfig`, standalone; `sampleProcess` задеплоен) | ✅ |
| AC-03 | событие на «входе» | `ProcessLifecycleEventsIT`: STARTED (node) + TASK_CREATED (task) опубликованы в `task-events` в порядке 1→2 | ✅ |
| AC-04 | событие на «выходе» | `ProcessLifecycleEventsIT`: TASK_COMPLETED (task) + COMPLETED (node) опубликованы в порядке 3→4 | ✅ |
| AC-05 | CloudEvents v1.0.1 + `taskId`-семантика | `ProcessLifecycleEventsIT`: 4 события, полный контракт; `type` ∈ {.started, .completed, .task-created, .task-completed}; node `taskId=null`, task `taskId` не-null | ✅ |
| AC-06 | 202 + pi; 400; 404 | `ProcessStartApiIT` 3/3 PASS (202+pi, 400, 404) | ✅ |

**Покрытие AC: 6/6.**

## Вердикт

**PASS.** Все критерии приёмки AC-01..AC-06 подтверждены:

- AC-01 — корневой `./mvnw -B verify` `BUILD SUCCESS` (5 модулей);
- AC-02 — движок поднимается (smoke, standalone-ядро);
- AC-03/AC-04 — события входа/выхода подтверждены на e2e-уровне в `task-events`
  (node STARTED/COMPLETED + task TASK_CREATED/TASK_COMPLETED);
- AC-05 — CloudEvents-контракт и двухуровневая семантика `taskId` подтверждены в Kafka;
- AC-06 — REST-контракт `202`/`400`/`404` подтверждён.

Открытых `blocker`/`major`-дефектов нет. По правилам Testing gate
(`references/gate-criteria.md`) отсутствие открытых `blocker`/`major` и подтверждение
всех AC ⇒ вердикт **PASS** → переход к DELIVERY.

## Риски / ограничения

- `ModuleInfoTest` (скелет TASK-001) всё ещё присутствует и проходит как unit-тест,
  хотя design §3.2/задачи предусматривали его удаление (T-08). К AC не относится, на
  вердикт не влияет; вне зоны тестировщика (unit, `*Test.java`) — вынесено в Q-TEST-01.
- `ProcessStartApiIT` сохраняет исторический комментарий про DEF-001/«брокер не стартует» —
  устаревший, но на результат не влияет; в этом раунде не правился (вне scope по заданию).
- Потеря/идемпотентность события при откате транзакции (публикация «в потоке» движка) —
  задокументирована в ADR-002 как принятое ограничение (Transactional Outbox — вне scope);
  в IT только happy-path, как и задано дизайном.
- `data.taskId` на node-уровне — `null` (не ослабление, а перенос гарантии на task-уровень —
  DEC-018); это заданное поведение, подтверждено.
