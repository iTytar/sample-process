# Задачи разработки — TASK-003, round-01

Основа: `design.md` (разделы §3–§14, **ревизия 3**), ADR-001/002/003,
`00-intake/decisions.md` (DEC-001..013). Все команды — **из корня проекта**
(NFR-01), через `./mvnw`.

> **Ревизия 2 (DEC-010/011/012):** Camunda подключается **Boot-стартером**
> (`camunda-bpm-spring-boot-starter` 7.24.0); `process-engine` понижен до
> **Boot 4.0.x / Jackson 3.1.x** (module-level downgrade BOM, §0/§3.3/§13);
> REST `start` — **202** (DEC-011); `data.taskId` — null в COMPLETED (DEC-012).
> Конфигурация движка — через `camunda.bpm.*` (§4.2), отдельный `ProcessEngineConfig`
> и `EngineDeployer` **не создаются** (§4.3).
>
> **Ревизия 3 (DEC-013):** события переименованы — **ENTERED → STARTED**,
> **EXITED → COMPLETED**. Коснулось enum `TaskEvent`, `event/CloudEvent.typeSuffix()`
> (`...started`/`...completed`), `data.eventType` (STARTED|COMPLETED) и всех
> упоминаний в задачах/IT-контракте. Остальная семантика — без изменений.

## Зона записи разработчика (строго)

- `process-engine/src/main/**`
- `process-engine/src/test/**` — **кроме `*IT.java`** (IT — зона тестировщика)
- `process-engine/pom.xml`
- `artifacts/TASK-003/02-development/**`

Запрещено: `*IT.java`, `src/test/resources/it/**` (зона тестировщика),
корневой `pom.xml` и другие модули, `artifacts/00-intake/**`,
`artifacts/01-architecture/**`. Изменения **не** коммитить (`data/**`, `target/**`).
Отклонения от дизайна — только через `questions-to-manager.md` (не «чинить молча»,
паттерн TASK-002 round-01). При любом несоответствии дизайну — вопрос менеджеру.

Порядок: T-01 → T-02 → T-03 → T-04 → T-05 → T-06 → T-07 → T-08 (последовательный;
T-05/T-06 могут идти после T-04).

## T-01: process-engine → Spring Boot-приложение (pom + BOM-понижение, main class, конфигурация)

- Зависимости: —
- Действия (design.md §3.1, §3.3, §11.1):
  - `process-engine/pom.xml`: compile-зависимости по §3.3
    (`spring-boot-starter-webmvc`, `spring-boot-starter-jdbc`,
    `spring-boot-starter-validation`, `spring-boot-starter-actuator`,
    **`org.camunda.bpm.springboot:camunda-bpm-spring-boot-starter:7.24.0`**
    (явный `<version>` из `camunda.version`), `org.springframework.kafka:spring-kafka`),
    runtime `com.h2database:h2`, test `spring-kafka-test`, `spring-boot-starter-test`.
    **Добавить BOM-понижение (DEC-010, §0/§3.3):** `camunda.version=7.24.0` в
    `<properties>` и `dependencyManagement` с `import`
    `org.springframework.boot:spring-boot-dependencies:4.0.0`
    (переопределяет унаследованные от `process-parent` версии 4.2.0 → 4.0.0).
    `spring-boot-maven-plugin` — без явного execution (`repackage` из
    starter-parent; при несовместимости репака Boot 4.0.x — явно
    `<version>4.0.0</version>`, см. §16). Обновить `<description>` модуля
    (скелет → сервис).
  - `EngineApplication.java` (`@SpringBootApplication`,
    `@EnableConfigurationProperties(EngineProperties.class)`).
  - `EngineProperties.java` (`@ConfigurationProperties("process-engine")`,
    **вложенный `Kafka`** — `topic`, `source`, `type-prefix`; параметры движка
    **в `camunda.bpm.*`**, см. §4.2; дефолты в коде).
  - `src/main/resources/application.yml` — **строго** по design.md §11.1
    (порт 8082, файловый H2 `jdbc:h2:file:./data/h2/engine;DB_CLOSE_DELAY=-1`,
    `spring.kafka.*`), **`camunda.bpm.*`** (`process-engine-name`,
    `database-schema-update`, `history=audit`, `jdbc-max-active-connections`),
    `process-engine.kafka.*`, actuator health/info.
- Критерии готовности:
  - `./mvnw -B -pl process-engine verify` → BUILD SUCCESS;
  - `./mvnw -pl process-engine dependency:tree` — Boot-версии приводятся к 4.0.x
    (Jackson 3.1.x), нет конфликтующих транзитивов стартера (§16);
  - в `process-engine/target/` исполняемый boot-jar
    (`process-engine-0.0.1-SNAPSHOT.jar`, main class — Boot-лаунчер);
  - в `application.yml` нет `@Value`-альтернатив, секретов и in-memory H2;
  - `camunda.bpm.*` — в `application.yml`, а не в `application.properties` (§11.1).
- Ожидаемые тесты: `EngineApplicationTests.contextLoads` (smoke, §12.1) —
  пишется в T-02/T-08; здесь зелёная сборка.
- AC: FR-01, FR-05, NFR-02 (отклонение для process-engine — DEC-010), NFR-02a, NFR-04.

## T-02: Встроенный движок Camunda через Boot-стартер (ADR-001 Accepted) + автодеплой BPMN

- Зависимости: T-01
- Действия (design.md §4, §4.2, §4.3):
  - **`config/ProcessEngineConfig.java` НЕ создаётся** — движок конфигурируется
    автоконфигурацией `camunda-bpm-spring-boot-starter` по свойствам
    `camunda.bpm.*` (§4.2): `process-engine-name=taskEngine`,
    `database-schema-update=true`, `history=audit`. Доступ к `ProcessEngine`,
    `RepositoryService`, `RuntimeService`, `TaskService` — через DI (стандартные
    бины автоконфигурации).
  - **`config/EngineDeployer.java` НЕ создаётся** — автодеплой `*.bpmn`
    выполняет встроенный деплой стартера (§4.3): убедиться, что
    `bpmn/sample-process.bpmn` попадает под дефолтный паттерн
    (`classpath*:**/*.bpmn` либо задать `camunda.bpm.deployment-resource-pattern`).
- Критерии готовности:
  - `./mvnw -B -pl process-engine verify` → BUILD SUCCESS;
  - `./mvnw -B -pl process-engine test` → контекст стартует (smoke, §12.1):
    движок инициализируется (AC-02), `camunda.bpm.*` применены;
  - в конфигурации нет ручного `SpringProcessEngineConfiguration`,
    `@Value`; DI только через конструктор.
- Ожидаемые тесты: `EngineApplicationTests.contextLoads` (AC-02) + `@TestConfiguration`
  для in-memory H2, если требуется; движок — в memory БД.
- AC: FR-01, AC-02, NFR-05 (совместимость Camunda 7.24 ↔ Boot 4.0.x — ADR-001),
  NFR-06.

## T-03: Модель событий (TaskEvent, TaskEventPayload, CloudEvent)

- Зависимости: T-02
- Действия (design.md §9.2, §10):
  - `event/TaskEvent.java` — enum `{STARTED, COMPLETED}` с `typeSuffix()`
    (`started` / `completed`, DEC-013).
  - `event/TaskEventPayload.java` — record: `processInstanceId`, `taskId`,
    `taskDefinitionKey`, `eventType`, `timestamp` (`Instant`, данные §9.2).
  - `event/CloudEvent.java` — record CloudEvents-обёртки (`specversion`, `id`,
    `source`, `type`, `subject`, `time`, `datacontenttype`, `data`) + статический
    `of(TaskEvent, TaskEventPayload, EngineProperties)` (design.md §9.2:
    `specversion="1.0"`, `id=UUID`, `source`, `type=typePrefix+"."+typeSuffix()`,
    `subject=processInstanceId:taskDefinitionKey`, `time`, `datacontenttype`).
  - Примечание про Jackson 3 (`tools.jackson`) сериализацию `Instant` в ISO-8601
    UTC с `Z` — §16; настройка `spring.jackson`/`@JsonFormat`.
- Критерии готовности:
  - `./mvnw -B -pl process-engine verify` → BUILD SUCCESS;
  - record-структура CloudEvent совпадает с §9.2 (поля, медиа-тип — детали§9.2).
- Ожидаемые тесты: покрываются в T-05 (`CloudEventTest`).
- AC: FR-02, FR-03, AC-05 (структура).

## T-04: Слушатель ExecutionListener + BPMN

- Зависимости: T-03
- Действия (design.md §5, §9.1, §10):
  - `listener/TaskEventPublishingListener.java` — `@Component("taskEventPublishingListener")`
    `implements ExecutionListener`: `notify(DelegateExecution)`, определение
    `TaskEvent` по `execution.getEventName()` (`EVENTNAME_START`→`STARTED`,
    `EVENTNAME_END`→`COMPLETED`; прочее — без публикации); сбор `TaskEventPayload`
    (`processInstanceId`, `currentActivityId` → `taskDefinitionKey`, `taskId` —
    §9.2/ADR-002, `event`, `Instant.now()`); передача в `TaskEventPublisher.publish`.
  - `service/TaskEventPublisher.java` — интерфейс `void publish(TaskEvent,
    TaskEventPayload)` (контракт §10).
  - `src/main/resources/bpmn/sample-process.bpmn` — **строго** по §5 (key
    `sampleProcess`, userTask `sampleTask`, `camunda:assignee="demo"`, два
    `camunda:executionListener` `start`/`end` с `delegateExpression`).
  - автодеплой — через встроенный деплой Boot-стартера (T-02, §4.3).
- Критерии готовности:
  - `./mvnw -B -pl process-engine verify` → BUILD SUCCESS;
  - `delegateExpression` ссылается на Spring-бин `taskEventPublishingListener`;
  - нет `new`-создания слушателя, DI через конструктор.
- Ожидаемые тесты: `TaskEventPublishingListenerTest` (mock `DelegateExecution`).
- AC: FR-02, FR-04, AC-03 (триггер), AC-04 (триггер), NFR-06.

## T-05: Kafka-продюсер (KafkaTaskEventPublisher) + unit-тесты публикации

- Зависимости: T-04
- Действия (design.md §8, §10, §12.1):
  - `kafka/KafkaTaskEventPublisher.java` — `@Service implements TaskEventPublisher`:
    `KafkaTemplate<String,String>`, `ObjectMapper` (Jackson 3), `EngineProperties`;
    `publish(event, payload)` → `CloudEvent.of(...)` → `objectMapper.writeValueAsString`
    → `kafkaTemplate.send(props.getKafka().getTopic(), processInstanceId, json)`;
    `JsonProcessingException` → `IllegalStateException`.
  - `dto/StartProcessResponse.java` — record `{processInstanceId}` (§7).
- Критерии готовности:
  - `./mvnw -B -pl process-engine verify` → BUILD SUCCESS;
  - построение JSON CloudEvents проходит без ошибок (результат — в T-05 тестах);
  - нет `System.out.println`, нет секретов.
- Ожидаемые тесты: `KafkaTaskEventPublisherTest` (mock `KafkaTemplate`: `send(topic,
  processInstanceId, json)`; разбор json обратно в CloudEvents; `JsonProcessingException`
  → `IllegalStateException`).
- AC: FR-03, AC-05 (частично — генерация формата).

## T-06: Unit-тесты модели событий и слушателя (без Spring-контекста)

- Зависимости: T-03, T-04, T-05
- Действия (design.md §12.1):
  - `event/CloudEventTest` — `CloudEvent.of(...)`: `specversion="1.0"`,
    `type=...started/...completed`, `source="process-engine"`, `subject=pi:task`,
    `datacontenttype=application/json`, `id` — UUID, `data` зеркально
    (FR-03, AC-05).
  - `TaskEventPublishingListenerTest` — mock `DelegateExecution` (`getEventName`):
    `start`→publish(STARTED), `end`→publish(COMPLETED), иные события → без публикации;
    `payload` содержит `processInstanceId`/`taskDefinitionKey` (AC-03/04, часть).
  - `KafkaTaskEventPublisherTest` (см. T-05).
- Критерии готовности:
  - `./mvnw -B -pl process-engine test` → BUILD SUCCESS, все unit-тесты зелёные;
  - unit-тесты без Spring-контекста, без сети/брокера, без `./data/h2`
    (для `CloudEventTest`/`PublisherTest`/`ListenerTest`), не зависят от порядка.
- Ожидаемые тесты: `CloudEventTest`, `TaskEventPublishingListenerTest`,
  `KafkaTaskEventPublisherTest`.
- AC: FR-02, FR-03, AC-03, AC-04, AC-05 (unit-уровень, генерация/разбор).

## T-07: REST API запуска процесса + обработка ошибок

- Зависимости: T-06
- Действия (design.md §7, §10):
  - `controller/ProcessController.java` — `POST /api/v1/processes/{processKey}/start`
    (путь из DEC-007/AC-06), `@Valid`/проверка `processKey` (пустой/null →
    `IllegalArgumentException` → 400), ответ **202** + `StartProcessResponse`.
  - `service/ProcessService.java` — `startProcess(String processKey)`:
    `RuntimeService.startProcessInstanceByKey`; пустой/blank `processKey` →
    `IllegalArgumentException` (400); нет определения → `ProcessNotFoundException`
    (404); возврат `processInstanceId`.
  - `exception/ProcessNotFoundException.java` — `extends RuntimeException` (404).
  - `dto/ApiError.java` (`{timestamp, status, error, message, fields?}`) +
    `exception/GlobalExceptionHandler.java` (`@RestControllerAdvice`) — **полностью
    по образцу TASK-002 §7.3** (400/404/500, без стектрейсов, сообщения на русском).
- Критерии готовности:
  - `./mvnw -B -pl process-engine verify` → BUILD SUCCESS;
  - DI через конструктор; контроллер без бизнес-логики; ошибки по контракту §7.
- Ожидаемые тесты: `ProcessServiceTest` (mock `RuntimeService`), `ProcessControllerTest`
  (MockMvc + mock `ProcessService`: 202 + `processInstanceId`; пустой `processKey`
  → 400; отсутствие процесса → 404).
- AC: FR-06, AC-06 (контракт 202/400/404), NFR-06 (валидация, `@RestControllerAdvice`).

## T-08: Удаление скелета, финальная проверка сборки, smoke-контекст

- Зависимости: T-07
- Действия (design.md §3.2 примечание, §12.1, §13, §14):
  - удалить `service/ModuleInfo.java` и `ModuleInfoTest.java` (скелет TASK-001;
    идентификатор модуля в логике движка не используется); `service/package-info.java`
    (плейсхолдер) удалить/заменить реальным `service/`.
  - `test/resources/application-test.yml` (design.md §11.2): in-memory H2
    `jdbc:h2:mem:engine-test-${random.uuid};DB_CLOSE_DELAY=-1`, `kafka.bootstrap-servers=localhost:9092`
    (ленивый `KafkaTemplate` — без брокера), `camunda.bpm.database-schema-update=true`,
    `camunda.bpm.history=audit`, `process-engine.kafka` дефолты.
  - `EngineApplication` smoke `EngineApplicationTests.contextLoads`
    (`@SpringBootTest` + `@ActiveProfiles("test")`): контекст стартует, движок
    инициализируется (AC-02), `KafkaTemplate` создаётся без брокера (NFR-03).
  - `./mvnw -B verify` из корня → BUILD SUCCESS.
  - заполнить `02-development/round-01/changes.md` (файл → изменение → причина →
    задача T-NN) и `self-check.md` (команды + результаты, версии/расхождения).
- Критерии готовности:
  - корневой `./mvnw -B verify` → BUILD SUCCESS (4 модуля; surefire unit, failsafe
    без `*IT` — «No tests to run» допустимо);
  - `changes.md`/`self-check.md` заполнены по шаблонам;
  - в git не попали `data/**` и `target/**`.
- Ожидаемые тесты: `EngineApplicationTests.contextLoads` (smoke).
- AC: AC-01 (частично — сборка зелёная; финальное подтверждение — тестировщик в
  TESTING), AC-02 (smoke), NFR-01, NFR-03 (smoke без брокера).

## Соответствие задач критериям приёмки (IT — зона тестировщика)

| AC | Дизайн | Unit (T-05/T-06) | IT (тестировщик) |
|---|---|---|---|
| AC-01 | §13 (T-08) | `./mvnw verify` → BUILD SUCCESS | `./mvnw -B verify` → BUILD SUCCESS (финал) |
| AC-02 | §4.2, §12.1 | `EngineApplicationTests.contextLoads` | @SpringBootTest — движок поднимается |
| AC-03 | §9, §12.2 | `TaskEventPublishingListenerTest` (trigger) | старт процесса → `started` в `task-events` |
| AC-04 | §9, §12.2 | `TaskEventPublishingListenerTest` (trigger) | complete task → `completed` в `task-events` |
| AC-05 | §9.2, §12.1–12.2 | `CloudEventTest`, `KafkaTaskEventPublisherTest` | контракт CloudEvents в обоих сообщениях (§12.2) |
| AC-06 | §7, §12.2 | `ProcessControllerTest` | 202 + processInstanceId; 400; 404 (§12.2) |

IT-контракт (зона тестировщика, design.md §12.2): `@SpringBootTest(RANDOM_PORT)` +
`@EmbeddedKafka(partitions=1, topics="task-events")`, `@ActiveProfiles("test")`,
in-memory H2; консумер — `KafkaTestUtils`/`@EmbeddedKafkaBroker`; два сообщения
(STARTED затем COMPLETED), неизменный `processInstanceId`, проверка дефолтов
CloudEvents (§12.2). Реальные devops-зависимости (внешний Kafka) — вне scope.

## Запреты на раунд

- Не создавать `*IT.java` и `src/test/resources/it/**` (зона тестировщика).
- Не вводить межмодульные зависимости `net.tyt.process` (DEC-006/ADR-004).
- Не править корневой `pom.xml` (только `process-engine/pom.xml`), другие модули,
  `artifacts/00-intake/**`, `artifacts/01-architecture/**`.
- Не коммитить `data/**`, `target/**`.
- Не использовать `@Value`; DI — только через конструктор.
- Не «чинить молча» несоответствие дизайна — вопрос менеджеру (паттерн TASK-002).
