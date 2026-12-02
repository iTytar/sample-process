# Self-check — TASK-003, round-03 (ГИБРИД, ревизия 6, DEC-018)

- Роль: developer
- Шаг: 02-development, round 03
- Дата: 2026-12-02

## Команды и результаты

| Команда | Результат | Примечание |
|---|---|---|
| `./mvnw -B -pl process-engine test` | **BUILD SUCCESS** | surefire (unit) — **27/27 PASS** (см. разбивку ниже) |
| `./mvnw -B -pl process-engine verify` | **BUILD FAILURE** (1 IT-падение) | surefire 27/27 PASS; failsafe: 3/4 PASS, 1 FAIL — только устаревший `ProcessLifecycleEventsIT` (зона тестировщика) |
| `./mvnw -B verify` (корень) | **BUILD FAILURE** | реактор: `process-parent`/`process-ui`/`process-gateway`/`process-model` — SUCCESS; `process-engine` — FAILURE **только** по устаревшему IT (тестировщик) |

### Разбивка unit-тестов (surefire), 27 PASS

| Тест | Кол-во |
|---|---|
| `CloudEventTest` | 7 |
| `ProcessControllerTest` | 4 |
| `TaskEventPublishingListenerTest` | 3 |
| `TaskEventPublishingTaskListenerTest` (НОВЫЙ) | 3 |
| `EngineApplicationTests.contextLoads` (smoke, AC-02) | 1 |
| `KafkaTaskEventPublisherTest` | 5 |
| `ProcessServiceTest` | 4 |
| **Итого** | **27** |

### failsafe IT (зона тестировщика, НЕ правились мной)

| IT | Результат |
|---|---|
| `ProcessStartApiIT` | 3/3 PASS (400, 404, 202) |
| `ProcessLifecycleEventsIT` | **FAIL** (1) — **устарел под старую 2-событийную модель**: ожидает ровно 2 события (`started`+`completed`), фактически публикуются **4** (STARTED → TASK_CREATED → TASK_COMPLETED → COMPLETED). Это **новое заданное поведение** (design §12.2, DEC-018), а не дефект разработчика. IT правит **тестировщик** в TESTING. |

## Реализованный гибрид — подтверждение фактом (из вывода failsafe IT)

Фактически опубликованные события для user-task `sampleTask` (порядок по §9.1.1):

1. `type=net.tyt.process.task.started`, `eventType=STARTED`, `taskId=null` (node);
2. `type=net.tyt.process.task.task-created`, `eventType=TASK_CREATED`, `taskId="7"` (task, не-null);
3. `type=net.tyt.process.task.task-completed`, `eventType=TASK_COMPLETED`, `taskId="7"` (task, не-null);
4. `type=net.tyt.process.task.completed`, `eventType=COMPLETED`, `taskId=null` (node).

Проверено: `specversion=1.0`, `source=process-engine`, `subject=pi:sampleTask`,
`datacontenttype=application/json`, `data.{processInstanceId,taskId,taskDefinitionKey,
eventType,timestamp}` — контракт AC-05 соблюдён во всех 4; `processInstanceId`
неизменен. Это подтверждает корректность гибридной модели и порядка событий.

## Покрытие критериев приёмки (unit-уровень)

- **AC-03** (вход): `TaskEventPublishingListenerTest` (STARTED) +
  `TaskEventPublishingTaskListenerTest` (TASK_CREATED) — green.
- **AC-04** (выход): `TaskEventPublishingListenerTest` (COMPLETED) +
  `TaskEventPublishingTaskListenerTest` (TASK_COMPLETED) — green.
- **AC-05** (контракт CloudEvents 4 типа + taskId-семантика): `CloudEventTest`
  (4 типа), `KafkaTaskEventPublisherTest` (4 типа), `TaskEventPublishing*Test`
  (node → null, task → не-null) — green.
- **AC-02** (движок стартует, standalone): `EngineApplicationTests.contextLoads` —
  green (движок `taskEngine` создаётся через `ProcessEngineConfig`).
- Полный AC-01/AC-03/AC-04/AC-05/AC-06 (Kafka/happy-path) — подтверждается
  тестировщиком в TESTING (IT-контракт design §12.2 — 4 события).

## Известные ограничения / расхождения

1. **Устаревший IT тестировщика** `ProcessLifecycleEventsIT` (ожидает 2 события) —
   НЕ мой дефект; переписывается тестировщиком в TESTING под 4-событийный контракт
   (design §12.2). Я его не правил (зона `*IT.java`).
2. **Q-ARCH-08** (имя-суффикс task-событий) — остаётся открытым вопросом согласования
   у менеджера/пользователя; я реализовал принятый в design §9.2 дефолт
   `.task-created`/`.task-completed` (eventType TASK_CREATED/TASK_COMPLETED).
   Если пользователь выберет иное имя-суффикс — правка тривиальная (суффикс enum),
   к механизму не относится.
3. `Node`-событие STARTED/COMPLETED несёт `taskId=null`; ожидаемо и задокументировано
   (DEC-018, пересмотр DEC-012). Это не ослабление контракта — гарантия не-null
   перенесена на task-события.
4. Для service-task (не в текущем BPMN) публикуются только 2 node-события (ожидаемо).

## Правила процесса

- `*IT.java` и `src/test/resources/it/**` — НЕ изменялись.
- `pom.xml` / корневой `pom.xml` / `artifacts/00-intake` / `artifacts/01-architecture` —
  НЕ изменялись.
- `data/**`, `target/**` — не коммитились.
- Ослабленных/удалённых проверок нет; существующие unit-тесты осмысленно переписаны
  под новую семантику (node `taskId=null`), а не удалены для «зелёной» сборки.
- DI — только через конструктор; `@Value` не используется.
