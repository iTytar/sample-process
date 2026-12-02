# Review реализации — TASK-003, round-01

- TASK: TASK-003
- Раунд: 01 (ARCHITECTURE_REVIEW)
- Роль: architect
- Проверено: `design.md` (ревизия 5 — эталон), `adr/ADR-001..005`, `tasks.md` (ревизия 5),
  `00-intake/requirements.md` (FR/NFR/AC-01..06), `00-intake/decisions.md` (DEC-001..017),
  `01-architecture/approval.md` (ревизия 5, APPROVED_BY_USER),
  `02-development/round-01/{changes,self-check,questions-to-manager,step}.md`,
  исходники `process-engine/src/main/**`, `process-engine/pom.xml`,
  `src/main/resources/application.yml`, `src/main/resources/bpmn/sample-process.bpmn`,
  `src/test/**`.
- Вердикт: **APPROVED**

> Подтверждение сборки: `./mvnw -B verify` (корень) — BUILD SUCCESS, 5 модулей;
> `./mvnw -B -pl process-engine test` — 20 тестов, 0 ошибок; smoke
> `EngineApplicationTests.contextLoads` зелёный (движок `taskEngine` поднимается,
> `KafkaTemplate` без брокера). Подтверждено менеджером.

## Соответствие дизайну (ревизия 5)

| Пункт дизайна | Проверка | Результат |
|---|---|---|
| §3.2 Структура пакетов | `config/{ProcessEngineConfig,EngineDeployer}`, `event/{TaskEvent,TaskEventPayload,CloudEvent}`, `service/{ProcessService,TaskEventPublisher}`, `listener/TaskEventPublishingListener`, `kernel/kafka/KafkaTaskEventPublisher`, `controller/ProcessController`, `dto/{StartProcessResponse,ApiError}`, `exception/{ProcessNotFoundException,GlobalExceptionHandler}`, `EngineApplication`, `EngineProperties` — все на месте; скелет `ModuleInfo*`/`package-info` удалены | ✅ |
| §3.3 Зависимости (standalone-ядро) | `camunda-engine:7.24.0` + `camunda-engine-spring-6:7.24.0` (явно из `camunda.version`), БЕЗ Boot-стартера `camunda-bpm-spring-boot-starter`; `spring-boot-starter-webmvc/jdbc/validation/actuator`, `h2`(runtime), `spring-kafka-test`(test), `spring-boot-starter-test`(test); явные версии `spring-boot-*`=4.0.4 (Q-DEV-04); BOM-импорт `spring-boot-dependencies:4.0.4` | ✅ (с отражением Q-DEV-04/06) |
| §4.1/§4.2 Standalone-конфигурация | `SpringProcessEngineConfiguration`: `processEngineName=taskEngine`, `databaseSchemaUpdate=DB_SCHEMA_UPDATE_TRUE`, `history=HISTORY_AUDIT`, `jdbcMaxActiveConnections=10`, DataSource/`PlatformTransactionManager` из starter-jdbc; бины `ProcessEngine`(`buildProcessEngine`), `RepositoryService`, `RuntimeService`, `TaskService`, `HistoryService` | ✅ |
| §4.3 Автодеплой BPMN | `config/EngineDeployer` (`ApplicationRunner`): `createDeployment().name(...).addClasspathResource("bpmn/sample-process.bpmn").enableDuplicateFiltering().deploy()` | ✅ |
| §5 BPMN | `sampleProcess`/`sampleTask`, `camunda:assignee="demo"`, executionListener `start`/`end` с `delegateExpression="${taskEventPublishingListener}"`; `camunda:historyTimeToLive="30"` (Q-DEV-05); код в `process-engine/src/main/resources/bpmn/sample-process.bpmn` | ✅ (с отражением Q-DEV-05) |
| §9.2 CloudEvents-контракт | `specversion="1.0"`, `id` UUID, `source="process-engine"`, `type=net.tyt.process.task.started|completed` (DEC-014), `subject=pi:task`, `datacontenttype=application/json`, `data.eventType=STARTED|COMPLETED` (DEC-013); `taskId` null в COMPLETED (DEC-012) | ✅ |
| §7 REST-контракт | `POST /api/v1/processes/{processKey}/start` → 202 + `StartProcessResponse`; 400 (blank `processKey`), 404 (`ProcessNotFoundException`), 500; единый `ApiError`/`@RestControllerAdvice` без стектрейсов | ✅ |
| §8 Kafka | `KafkaTemplate<String,String>`, ключ = `processInstanceId`, `StringSerializer`, топик `task-events`; `spring-boot-starter-kafka` (Q-DEV-06) | ✅ (с отражением Q-DEV-06) |
| §11 Конфигурация/наблюдаемость | `application.yml` без `camunda.bpm.*`; порт 8082; файловый H2; `process-engine.kafka.*`; actuator `health,info`; тестовый профиль in-memory H2 | ✅ |
| §10 Публичный интерфейс | `TaskEventPublisher.publish(TaskEvent, TaskEventPayload)`; `ProcessService.startProcess(String)`; `TaskEventPublishingListener` через `@Component("taskEventPublishingListener")` | ✅ |
| AC-01 | Корневой `./mvnw -B verify` → BUILD SUCCESS | ✅ (участие: unit; финал — TESTING) |
| AC-02 | smoke `contextLoads`: движок `taskEngine` создан, standalone-конфиг `ProcessEngineConfig` | ✅ |
| AC-03 | Триггер `start`→STARTED (unit-тест) зелёный; полный Kafka-контур — тестировщик (IT) | ✅ (триггер) |
| AC-04 | Триггер `end`→COMPLETED (unit-тест) зелёный; полный Kafka-контур — тестировщик (IT) | ✅ (триггер) |
| AC-05 | `CloudEventTest`, `KafkaTaskEventPublisherTest` — контракт CloudEvents зелёный; полная проверка в Kafka — тестировщик | ✅ (unit-контракт) |
| AC-06 | `ProcessControllerTest` (202/400/404), `ProcessServiceTest` — зелёные; IT-подтверждение — тестировщик | ✅ (unit-контракт) |

## Соответствие AC-01..06

- AC-01 — ✅ (корневой `verify` BUILD SUCCESS; финальное подтверждение в TESTING).
- AC-02 — ✅ (smoke `EngineApplicationTests.contextLoads`).
- AC-03 — ✅ (unit-триггер `start`→STARTED; полный Kafka-контур за тестировщиком в `*IT`).
- AC-04 — ✅ (unit-триггер `end`→COMPLETED; полный Kafka-контур за тестировщиком).
- AC-05 — ✅ (unit-контракт CloudEvents зелёный; полная проверка в Kafka за тестировщиком).
- AC-06 — ✅ (unit-контракт 202/400/404 зелёный; IT-подтверждение за тестировщиком).

Итог: на уровне round-01 (разработчик) все AC покрыты unit/smoke; интеграционное
подтверждение AC-03/04/05/06 и финальный AC-01 — зона тестировщика (TESTING), что
соответствует декомпозиции (tasks.md, §12.2). Открытых blocker/major нет.

## Соответствие декомпозиции (tasks.md)

- T-01..T-08 — все закрыты (см. `02-development/round-01/step.json`): pom+standalone-ядро,
  `ProcessEngineConfig`+`EngineDeployer`, модель событий, ExecutionListener+BPMN,
  Kafka-продюсер, unit-тесты, REST+ошибки, удаление скелета+smoke+корневой verify.
- Никаких `*IT.java`/`src/test/resources/it/**` не создавалось (зона тестировщика).
- `process-engine/pom.xml` — единственный изменённый модульный pom; корневой `pom.xml`
  и другие модули не тронуты (ADR-004).

## Рассмотренные отклонения (Q-DEV-04/05/06, FQCN) — оценка

| Отклонение | Оценка | Решение |
|---|---|---|
| **Q-DEV-04**: `import` BOM 4.0.4 не переопределяет `spring-boot-*`/`spring-kafka` → смешанный класс-путь, падение контекста; исправлено явной фиксацией версий `spring-boot-*`/`spring-kafka` = 4.0.4 в `dependencyManagement` | **Согласуется с замыслом** — прямое применение варианта, который design §16 предписывал как «при расхождении — явные версии в модульном pom»; цель DEC-010/015/017 (цельный стек Boot 4.0.x / Jackson 3.1.x) достигнута (stack: Boot 4.0.4 / Spring 7.0.6 / Jackson 3.1.0 / micrometer 1.16.4). Проверено `dependency:tree` + `verify`. | **Одобрено.** Отражено в design §0/§3.3/§16 и ADR-001. |
| **Q-DEV-05**: `camunda:historyTimeToLive="30"` на `<process>` (Camunda 7.24 + `HISTORY_AUDIT` требует не-null TTL, иначе `ENGINE-12018`) | **Согласуется с замыслом** — необходимая часть «полностью корректного BPMN» (design §5), без которой деплой падает и AC-02/AC-06 не достигаются. | **Одобрено.** Отражено в design §5. |
| **Q-DEV-06**: подключен `spring-boot-starter-kafka` вместо «только `spring-kafka`» (в Boot 4.x Kafka-автоконфигурация вынесена в `spring-boot-kafka`; без starter-а нет бина `KafkaTemplate`) | **Согласуется с замыслом** — утверждение design §8/ADR-003 о Boot 4.x было фактически неверным; без starter-а продюсер не создавался бы (FR-03, AC-03/04/05 недоступны). Замысел (авто-продюсер `KafkaTemplate` по `spring.kafka.*`) сохранён. | **Одобрено.** Отражено в design §3.3/§8 и ADR-003. |
| **FQCN** `SpringProcessEngineConfiguration` = `org.camunda.bpm.engine.spring.*` | **Согласуется** — корректный пакет реального артефакта `camunda-engine-spring-6`; в design он упоминался простым именем. | **Одобрено.** Добавлена уточняющая заметка в design §4.1. |

Все четыре отклонения **согласуются с замыслом** решения и направлены на его
корректное достижение (не подмена замысла, не обход контракта). Отражены в
design.md/ADR минимальными правками (без переделки замысла).

## Нарушения

Отсутствуют. Необоснованных отклонений от контракта API (202/400/404), модели
данных и CloudEvents-контракта, а также скрытых обходов безопасности и
транзакционности **не выявлено**.

## Замечания без блокировки (minor)

1. **Kafka-запись `content-type`=application/cloudevents+json (design §9.2 / ADR-003).**
   В `kafka/KafkaTaskEventPublisher.publish` используется `kafkaTemplate.send(topic, key, json)`
   без явного `ProducerRecord` с заголовком `content-type`. В дизайне это помечено
   «деталь реализации», а проверка AC-05 — **по JSON** (structured-представление
   удовлетворяет FR-03/AC-05). **Не блокирует**; при желании можно добавить заголовок
   записи, но на AC/FR это не влияет. Зафиксировано как наблюдаемое.
2. **`ProcessService.startProcess`** (file `service/ProcessService.java:39-44`) добавляет
   явную проверку через `RepositoryService.createProcessDefinitionQuery()...count()>0`
   перед `startProcessInstanceByKey`, а также оборачивает `ProcessEngineException` →
   `ProcessNotFoundException`. В design §10 показана сигнатура только с `RuntimeService`;
   фактический реализованный вариант — более детерминированный 404 (согласуется с
   ADR-005, AC-06) и не нарушает контракт. **Не блокирует.**
3. **`GlobalExceptionHandler`** не обрабатывает `MethodArgumentNotValidException`
   (только `IllegalArgumentException`/`MethodArgumentTypeMismatchException`/`Exception`).
   Дизайн §7/ADR-005 допускал `IllegalArgumentException`→400 (processKey — путь,
   валидируется в сервисе, а не `@Valid`-полями). Контракт 400/404/500 выполнен.
   **Не блокирует.**
4. **Javadoc `EngineProperties`** (строки 10-12) упоминает «свойства Boot-стартера
   `camunda.bpm.*`» и «вынесены в `camunda.bpm.*`» — устаревшая формулировка от
   ревизий 2–4 (standalone-ядро не использует `camunda.bpm.*`; параметры — в
   `ProcessEngineConfig`). Функционально не влияет, но противоречит ACTUAL-конфигурации
   (design §4.2/§11.1: блок `camunda.bpm.*` удалён). **Косметика** — рекомендуется
   поправить в следующем доработке (не блокер).

## Заключение

Реализация round-01 **полностью соответствует** проектному решению ревизии 5
(standalone-ядро Camunda 7, CloudEvents-контракт, REST 202/400/404, Kafka-продюсер,
наблюдаемость) и ADR-001..005. Все рассмотренные отклонения (Q-DEV-04/05/06, FQCN)
**согласуются с замыслом** и одобрены; они **минимально отражены** в design.md
(§3.3, §4.1, §5, §8, §16) и ADR-001/003. Открытых вопросов менеджеру **нет**
(Q-ARCH-06 закрыта: `spring-framework` = 7.0.6, движок стартует).

Вердикт: **APPROVED** — переход к TESTING.
