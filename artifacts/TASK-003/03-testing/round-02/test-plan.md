# План тестирования — TASK-003, round-02 (TESTING)

- Роль: tester
- Раунд: 02
- Модуль: `process-engine`
- Дата: 2026-12-02
- Основание: `01-architecture/design.md` (**ревизия 6**, §5, §7, §9.1/§9.1.1, §9.2, §11.2, §12.2),
  `01-architecture/adr/ADR-002.md` (ГИБРИД, DEC-018), `00-intake/requirements.md` (AC-01..06),
  `00-intake/decisions.md` (DEC-011/012/013/014/017/018)

## Цель раунда

Актуализировать интеграционные тесты под **гибридный механизм** (4 события, ревизия 6,
DEC-018) и подтвердить **AC-01..AC-06**. Раунд-01 зафиксировал FAIL из-за двух блокеров
(DEF-001 — `kafka-clients` 4.4.0, DEF-002 — нерезолв `delegateExpression`); оба устранены
разработчиком в round-02/round-03. Актуальная задача — переписать устаревший
`ProcessLifecycleEventsIT` (ждал 2 события / `taskId` не-null в STARTED) под контракт
design §12.2 (4 события, двухуровневая семантика `taskId`) и подтвердить все AC.

## Матрица «Критерий приёмки → тест»

| AC | Тест (файл) | Тип | Что проверяем | Ожидание |
|---|---|---|---|---|
| AC-01 | корневой `./mvnw -B verify` | e2e (сборка) | Целостность реактора (5 модулей, разнобой Boot 4.0.x/4.2.0); все unit + IT зелёные | `BUILD SUCCESS` |
| AC-02 | `EngineApplicationTests.contextLoads` (unit, зона разработчика) | unit (smoke) | Spring-контекст стартует, движок Camunda `taskEngine` создан через `ProcessEngineConfig` (standalone, DEC-017), `sampleProcess` задеплоен | PASS |
| AC-03 | `ProcessLifecycleEventsIT` | integration | Событие «входа»: node-уровень **STARTED** + task-уровень **TASK_CREATED** публикуются в `task-events` (вход/создание задачи) | события 1 и 2 в порядке, контракт AC-05 |
| AC-04 | `ProcessLifecycleEventsIT` | integration | Событие «выхода»: task-уровень **TASK_COMPLETED** + node-уровень **COMPLETED** публикуются (завершение задачи / выход узла) | события 3 и 4 в порядке, контракт AC-05 |
| AC-05 | `ProcessLifecycleEventsIT` (+ `CloudEventTest`/`KafkaTaskEventPublisherTest` — unit, зона разработчика) | integration (+unit) | CloudEvents v1.0.1: `specversion=1.0`, `id` — UUID, `source=process-engine`, `datacontenttype=application/json`, `data` = {processInstanceId, taskId, taskDefinitionKey, eventType, timestamp}; `type` ∈ {`.started`, `.completed`, `.task-created`, `.task-completed`}; **`data.taskId`**: node — `null`, task — не-null (DEC-018); неизменный `processInstanceId` | все 4 события соответствуют контракту |
| AC-06 | `ProcessStartApiIT` | integration | `POST /api/v1/processes/{processKey}/start`: `sampleProcess` → **202** + `processInstanceId`; blank `processKey` → **400**; несуществующий → **404** | 3/3 PASS |

## Сценарии интеграционных тестов

### `ProcessLifecycleEventsIT` (AC-03/AC-04/AC-05 + часть AC-06)

Механизм: `@SpringBootTest(RANDOM_PORT)` + `@EmbeddedKafka(partitions=1, topics="task-events")`
+ `@ActiveProfiles("test")` (in-memory H2), `TaskService` для завершения user-task,
консумер `KafkaTestUtils`/`EmbeddedKafkaBroker`, REST-клиент — JDK `HttpClient`.

Сценарий `startAndCompletePublishesFourHybridEventsInOrder`:

1. `POST /api/v1/processes/sampleProcess/start` → **202** + `processInstanceId` (AC-06 часть).
2. Найти активную user-task (`taskService.createTaskQuery().processInstanceId(pi).singleResult()`),
   зафиксировать `taskId` (не-null), вызвать `taskService.complete(taskId)`.
3. Потребить из `task-events` **ровно 4** события для данного `processInstanceId` в порядке:
   1. `type=net.tyt.process.task.started`, `eventType=STARTED`, **`taskId=null`** (node);
   2. `type=net.tyt.process.task.task-created`, `eventType=TASK_CREATED`,
      **`taskId` не-null** (`== taskId` завершаемой задачи) (task);
   3. `type=net.tyt.process.task.task-completed`, `eventType=TASK_COMPLETED`,
      **`taskId` не-null** (`== taskId`) (task);
   4. `type=net.tyt.process.task.completed`, `eventType=COMPLETED`, **`taskId=null`** (node).
4. У каждого события проверить CloudEvents-контракт AC-05 и **неизменный `processInstanceId`**
   во всех четырёх; `data.taskId` — по двухуровневой семантике (node null / task не-null).

### `ProcessStartApiIT` (AC-06)

Механизм: `@SpringBootTest(RANDOM_PORT)` + `@ActiveProfiles("test")` (без `@EmbeddedKafka` —
контракт AC-06 не зависит от брокера), REST-клиент — JDK `HttpClient`.

3 сценария: `sampleProcess` → 202 + pi; blank `processKey` (`%20`) → 400;
`nonexistent` → 404. (Наследуется и перепроверяется в этом раунде без изменений.)

## Граница и вне scope

- Зона тестировщика: `*IT.java`, `src/test/resources/it/**`, `03-testing/round-02/**`.
- `src/main/**`, unit-тесты (`*Test.java`), `pom.xml` (корневой/модульный),
  `artifacts/00-intake/**`, `artifacts/01-architecture/**`, `02-development/**` — **не изменяются**.
- `ProcessStartApiIT` — оставлен как есть (AC-06 подтверждён наряду с частью AC-06 в `ProcessLifecycleEventsIT`).
