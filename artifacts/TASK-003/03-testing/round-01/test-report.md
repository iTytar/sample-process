# Отчёт о тестировании — TASK-003, round-01 (TESTING)

- Роль: tester
- Раунд: 01
- Модуль: `process-engine`
- Дата: 2026-12-02
- Вердикт: **FAIL**

## Окружение

| Параметр | Значение |
|---|---|
| ОС / JVM | Linux; `java -version` = OpenJDK **25.0.3** (проект собирается с `release 21`, `java.version=21`; JDK 25 валиден для компиляции в release 21) |
| Сборщик | Maven Wrapper `./mvnw` (из корня) |
| Родитель | `process-parent` (Boot 4.2.0); модуль `process-engine` — Boot 4.0.4 / Spring 7.0.6 / Jackson 3.1.0 / mic 1.16.4 (понижение DEC-010/015) |
| Камunda | standalone-ядро `camunda-engine` + `camunda-engine-spring-6` 7.24.0 (DEC-017) |
| Kafka | `spring-kafka`/`spring-kafka-test` 4.0.4; `kafka-clients` резолвится 4.4.0 (дефект DEF-001) |

## Файлы интеграционных тестов (зона тестировщика)

| Файл | Проверяет |
|---|---|
| `process-engine/src/test/java/net/tyt/process/engine/it/ProcessLifecycleEventsIT.java` | AC-03/04/05: start → 202 → complete → два события STARTED/COMPLETED в `task-events` + CloudEvents-контракт + неизменный `processInstanceId` |
| `process-engine/src/test/java/net/tyt/process/engine/it/ProcessStartApiIT.java` | AC-06: 202 + pi; blank `processKey` → 400; несуществующий → 404 |

> REST-клиент — JDK `java.net.http.HttpClient` + `@LocalServerPort`. Причина: в
> `spring-boot-test:4.0.4` (Boot 4.x) `TestRestTemplate` удалён — проверено по артефакту
> (`TestRestTemplate` отсутствует в jar), а `@SpringBootTest(webEnvironment=RANDOM_PORT)`
> бин `TestRestTemplate` не предоставляет.

## Команды и результаты

### 1. Модульная сборка с IT
`./mvnw -B -pl process-engine verify`
- surefire (unit): **20 / 20 из 20 PASS** — `CloudEventTest`(4), `ProcessControllerTest`(4),
  `TaskEventPublishingListenerTest`(4), `EngineApplicationTests.contextLoads`(1, AC-02),
  `KafkaTaskEventPublisherTest`(3), `ProcessServiceTest`(4).
- failsafe (IT): **1 ERROR + 1 FAIL + 2 PASS**:
  - `ProcessLifecycleEventsIT.startAndComplete...` → **ERROR** «Failed to load ApplicationContext»
    — `NoClassDefFoundError: org/apache/kafka/common/utils/Exit$Procedure` (**DEF-001**).
  - `ProcessStartApiIT.blankProcessKeyReturns400` → **PASS** (400).
  - `ProcessStartApiIT.nonexistentProcessReturns404` → **PASS** (404).
  - `ProcessStartApiIT.startSampleProcessReturns202WithProcessInstanceId` → **FAIL**
    (ожидалось 202, фактически 404) — **DEF-002**.
- Итог: **BUILD FAILURE**.

### 2. Проверка AC-06 в изоляции (без `@EmbeddedKafka`)
`./mvnw -B -pl process-engine verify -Dit.test=ProcessStartApiIT -DfailIfNoTests=false`
- 3 IT: 2 PASS (400, 404), 1 FAIL (202 → 404). Unit 20/20 PASS.
- Подтверждает: контекст поднимается, 400/404 корректны, а **202 не воспроизводится** из-за DEF-002.

### 3. Корневая сборка
`./mvnw -B verify`
- `process-parent`, `process-ui`, `process-gateway`, `process-model` — **SUCCESS**
  (их IT — `GatewayWebIT`, `PersistenceIT`, `TaskApiIT` — зелёные; failsafe работает корректно).
- `process-engine` — **FAILURE** (те же дефекты DEF-001/002).
- Итог: **BUILD FAILURE** → **AC-01 не выполнен**.

## Матрица покрытия AC

| AC | Ожидание | Факт | Итог |
|---|---|---|---|
| AC-01 | корневой `verify` → BUILD SUCCESS | BUILD FAILURE (process-engine FAILURE) | ❌ |
| AC-02 | движок поднимается | `EngineApplicationTests.contextLoads` PASS (taskEngine создан, scheme ACT_*, деплой) | ✅ |
| AC-03 | событие STARTED на входе | процесс не достигает узла (DEF-002); брокер не стартует (DEF-001) | ❌ |
| AC-04 | событие COMPLETED на выходе | как AC-03 | ❌ |
| AC-05 | CloudEvents-контракт | unit-контракт `CloudEventTest`/`KafkaTaskEventPublisherTest` зелёный; e2e-событие в Kafka не проверить (DEF-001/002) | ❌ (частично: только unit-контракт) |
| AC-06 | 202 + pi; 400; 404 | 400 ✅, 404 ✅, **202 ❌** (→ 404 из-за DEF-002) | ❌ |

**Покрытие AC: 1/6 (AC-02).** Остальные не подтверждены из-за двух блокеров.

## Вердикт

**FAIL.** Есть 2 открытых `blocker`-дефекта (DEF-001, DEF-002):
- DEF-001 — `kafka-clients` 4.4.0 (не зафиксирован в pom) ломает встроенный брокер
  `spring-kafka-test:4.0.4` → IT AC-03/04/05 не запускаются.
- DEF-002 — standalone `SpringProcessEngineConfiguration` не резолвит
  `delegateExpression="${taskEventPublishingListener}"` в Spring-бин → запуск процесса
  падает (ENGINE-16004), события не публикуются, REST вместо 202 отдаёт 404 (с маскировкой).

По правилам Testing gate (`references/gate-criteria.md`): наличие открытых
`blocker`-дефектов ⇒ вердикт **FAIL** → возврат в DEVELOPMENT (новый round-02).
`minor`-наблюдений, требующих согласования менеджера, нет — все открытые дефекты `blocker`.

## Риски / ограничения

- AC-03/04/05 не могут быть даже частично подтверждены, пока не устранён в первую очередь
  DEF-002 (иначе процесс не доходит до узла) и DEF-001 (иначе нечем читать события).
- Аналогичный разнобой `kafka-clients` (4.4.0 вместо 4.1.1) на основном класс-пути —
  потенциальный рантайм-риск для продюсера (связан с DEF-001).
- Маскировка `ProcessEngineException` → 404 в `ProcessService` скрывает реальную причину
  сбоя и затрудняет диагностику.
