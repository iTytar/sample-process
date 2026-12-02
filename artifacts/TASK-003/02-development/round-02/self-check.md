# Само-проверка — TASK-003, round-02 (02-development)

- Роль: developer
- Шаг: 02-development, round 02
- Дата: 2026-12-02
- Окружение: Linux; `./mvnw` (Maven Wrapper, корень проекта); JDK 21 (release 21)

## Команды и результаты

### 1. `./mvnw -B -pl process-engine dependency:tree -Dincludes=org.apache.kafka:kafka-clients,org.apache.kafka:kafka-server`
- Результат: **BUILD SUCCESS**. Ключевые строки:
  ```
  spring-kafka-test:4.0.4:test
     +- org.apache.kafka:kafka-clients:4.1.2:test
     \- org.apache.kafka:kafka-server:4.1.2:test
        \- org.apache.kafka:kafka-clients:4.1.2:compile
  ```
- **DEF-001 устранён**: `kafka-clients`/`kafka-server` приведены к `4.1.2`
  (ранее — `4.4.0`, из-за наследуемого `<kafka.version>` родителя 4.2.0).

### 2. `./mvnw -B -pl process-engine verify` (после правок round-02)
- surefire (unit): **20 / 20 PASS** (CloudEventTest 4, ProcessControllerTest 4,
  TaskEventPublishingListenerTest 4, EngineApplicationTests.contextLoads 1,
  KafkaTaskEventPublisherTest 3, ProcessServiceTest 4).
- failsafe (IT): **Progress относительно round-01 — оба блокера устранены**:
  - `ProcessLifecycleEventsIT.startAndComplete...` (AC-03/04/05) — embedded-брокер
    **стартует** (нет `NoClassDefFoundError: Exit$Procedure`), процесс доходит до
    task-узла, события публикуются. Но **FAIL** на:
    `assertStartedEvent:148 — data.taskId = ""` (ожидалось не-null) — **НЕ DEF-001/002**,
    это отдельный конфликт ADR-002 ↔ DEC-012 (см. Q-DEV-02, blocking).
  - `ProcessStartApiIT.blankProcessKeyReturns400` — **PASS** (400).
  - `ProcessStartApiIT.nonexistentProcessReturns404` — **PASS** (404).
  - `ProcessStartApiIT.startSampleProcessReturns202WithProcessInstanceId` — **PASS** (202) —
    **DEF-002 устранён**: ранее давало 404 (маскировка + не-резолв listener'а),
    теперь 202 + корректный processInstanceId.
- Итог: **BUILD FAILURE** — 1 IT-падение (только `data.taskId` в STARTED, Q-DEV-02).

### 3. `./mvnw -B -pl process-engine test-compile`
- **BUILD SUCCESS** — код (включая правки ProcessEngineConfig/ProcessService/слушатель)
  компилируется без предупреждений-ошибок; слушатель возвращён к чистому виду
  (диагностический лог убран).

### 4. Диагностическая трасса (временный WARN-лог в `resolveTaskId`, затем убран)
Подтвердила фактический порядок событий Camunda 7.24 для user-task:
```
eventName=start currentActivityId=sampleTask pi=4 size=0 firstId=none   (задача ещё НЕ создана)
eventName=end   currentActivityId=sampleTask pi=4 size=1 firstId=7
```
→ причина пустого `taskId` в STARTED: `ExecutionListener start` срабатывает до создания
Camunda-задачи.

### 5. Корневой `./mvnw -B verify` — НЕ выполнялся (осознанно)
Право do run: модуль `process-engine` не зелёный (единственное IT-падение — `data.taskId`
в STARTED). Запускать корневую сборку с заведомым падением `process-engine` бессмысленно;
результат по остальным 4 модулям (process-parent, process-ui, process-gateway, process-model)
уже подтверждён в round-01/03-testing. См. Q-DEV-02.

## Покрытие

- Unit-тесты на изменённую логику: `ProcessServiceTest` — 4 теста, в т.ч. новый
  `startProcessDoesNotMaskEngineExceptionAsNotFound` (проверяет отсутствие маскировки
  `ProcessEngineException` → 404). Остальные unit-тесты без изменений, зелёные.
- Интеграционные тесты `*IT.java` — НЕ изменялись (зона тестировщика).

## Известные ограничения / открытое

- Один открытый blocker (Q-DEV-02): `data.taskId` в STARTED для user-task недоступен через
  `ExecutionListener start` → IT `ProcessLifecycleEventsIT` красный по AC-05.
- `kafka-clients` выбран `4.1.2` (согласовано с BOM 4.0.4); альтернатива `4.1.1` — Q-DEV-01
  (не блокирует, прошу подтверждения).

## Вывод

- **DEF-001 — устранён** (dependency:tree: kafka-clients/kafka-server = 4.1.2;
  embedded-брокер стартует в IT).
- **DEF-002 — устранён** в обеих частях: (1) `delegateExpression` резолвится в Spring-бин
  (`SpringExpressionManager`), процесс доходит до task-узла и публикует STARTED/COMPLETED;
  (2) маскировка `ProcessEngineException` → 404 убрана — 202/400/404/500 по контракту
  design §7/ADR-005 (IT 202/400/404 зелёные).
- **Раунд НЕ закрыт** из-за нового blocker (Q-DEV-02): `data.taskId` в STARTED. Требует
  решения менеджера/архитектора (ADR-002/DEC-012).
