# Дефекты — TASK-003, round-01 (TESTING)

Обнаружены в ходе интеграционного тестирования. Код и `pom.xml` не изменялись
(зона тестировщика); приведено фактическое поведение и ожидание.

### DEF-001
- Severity: **blocker**
- Критерий: AC-03, AC-04, AC-05 (а также Kafka-контур AC-06)
- Ожидаемо: `@EmbeddedKafka` стартует встроенный брокер `kafka-server`/`kafka-clients`
  (4.1.x, как заявлено в `spring-kafka-test:4.0.4`), тест-контекст поднимается, события
  публикуются в топик `task-events` и читаются консумером.
- Фактически: контекст IT не стартует — `java.lang.NoClassDefFoundError:
  org/apache/kafka/common/utils/Exit$Procedure` при инициализации
  `EmbeddedKafkaKraftBroker.overrideExitMethods` (`EmbeddedKafkaContextCustomizer`).
  Причина — **версионный разнобой `kafka-clients`**: в модуле резолвится
  `org.apache.kafka:kafka-clients:4.4.0`, тогда как `spring-kafka-test:4.0.4` (и
  `spring-kafka:4.0.4`) объявляют `kafka-clients:4.1.1`. В `kafka-clients:4.1.1`
  класс `org.apache.kafka.common.utils.Exit` существует по старому пути, а в
  `4.4.0` он перенесён в `org.apache.kafka.common.utils.internals.Exit` → ссылка
  `Exit$Procedure` не находится.
  Корневая причина (диагноз, зона `pom.xml`): в `process-engine/pom.xml` явно
  зафиксированы версии `spring-boot-*`/`spring-kafka` = 4.0.4, но **не** зафиксирован
  `kafka-clients`. Импортированный BOM `spring-boot-dependencies:4.0.4` задаёт
  `kafka-clients=4.1.2`, однако родитель `process-parent`→`spring-boot-starter-parent:4.2.0`
  перекрывает его свойством `<kafka.version>4.4.0` (dependencyManagement родителя выше
  импортированного BOM), поэтому на тест-класс-путь попадает `4.4.0`. Аналогичный
  разнобой — и на основном class-path (`spring-kafka:4.0.4` получит `kafka-clients:4.4.0`
  вместо 4.1.1) — риск для продюсера в рантайме.
- Шаги воспроизведения: `./mvnw -B -pl process-engine verify` → failsafe
  `ProcessLifecycleEventsIT` → ERROR «Failed to load ApplicationContext».
- Доказательство:
  ```
  Caused by: java.lang.ClassNotFoundException: org.apache.kafka.common.utils.Exit$Procedure
      at org.springframework.kafka.test.EmbeddedKafkaKraftBroker.overrideExitMethods(...)
  ```
  `mvn dependency:tree`:
  ```
  org.springframework.kafka:spring-kafka-test:4.0.4:test
     +- org.apache.kafka:kafka-clients:4.4.0:test     <-- ожидалось 4.1.1
     +- org.apache.kafka:kafka-server:4.4.0:test
  ```
- Статус: open
- Раунд обнаружения: round-01

### DEF-002
- Severity: **blocker**
- Критерий: AC-03, AC-04, AC-05, AC-06 (запуск процесса и публикация событий)
- Ожидаемо: `POST /api/v1/processes/sampleProcess/start` → **202** + `processInstanceId`;
  процесс доходит до user-task `sampleTask`, срабатывают `executionListener start/end`,
  публикуются события STARTED/COMPLETED. `delegateExpression="${taskEventPublishingListener}"`
  разрешается в Spring-бин (standalone-интеграция Camunda, ADR-001/002).
- Фактически: запуск процесса падает с ошибкой движка
  **`ENGINE-16004: Unknown property used in expression: ${taskEventPublishingListener}.
  Cause: Cannot resolve identifier 'taskEventPublishingListener'`**.
  Бин `taskEventPublishingListener` (`@Component("taskEventPublishingListener")`)
  в контексте есть (создаётся и `ProcessEngine`/`RepositoryService` доступны), но
  **standalone `SpringProcessEngineConfiguration` не разрешает `delegateExpression` в
  Spring-бин** — к движку не подключён выраженческий менеджер/резолвер имён бинов
  Spring-контекста. В результате процесс не доходит до task-узла → события не
  публикуются (AC-03/04/05 нарушены), а `ProcessService` ошибочно маскирует
  `ProcessEngineException` в `ProcessNotFoundException`, поэтому вместо кода 202
  клиент получает **404**.
  Также отмечено: неинформативная маскировка — конфигурационная/DI-ошибка движка
  отдаётся как «404 Процесс не найден», что вводит в заблуждение.
- Шаги воспроизведения: `POST /api/v1/processes/sampleProcess/start` (при поднятом
  контексте; например, в `ProcessStartApiIT.startSampleProcessReturns202...`).
- Доказательство:
  ```
  2026-12-02T20:10:45.817+07:00 ERROR ... ENGINE-16004 Exception while closing command context:
  Unknown property used in expression: ${taskEventPublishingListener}.
  Cause: Cannot resolve identifier 'taskEventPublishingListener'
  org.camunda.bpm.engine.ProcessEngineException: Unknown property used in expression:
  ${taskEventPublishingListener}
      at org.camunda.bpm.engine.impl.ProcessInstantiationBuilderImpl.execute(...)
  Tests run: 3, Failures: 1 ... ProcessStartApiIT.startSampleProcessReturns202... : 58
      expected: 202 but was: 404
  ```
  Доп. проверка (диагностика): `repositoryService.createProcessDefinitionQuery()`
  возвращает 1 определение `sampleProcess/1` (деплой выполнен, определение активно) —
  т.е. 404 вызван не отсутствием деплоя, а ошибкой резолва `delegateExpression`.
- Статус: open
- Раунд обнаружения: round-01

## Замечания без блокировки (наблюдения, не дефекты)

- `spring-kafka` (основной, compile) также резолвит `kafka-clients:4.4.0` вместо
  заявленного `4.1.1` — потенциальный риск для продюсера в рантайме; связано с DEF-001
  (одна первопричина — незафиксированный `kafka-clients` в pom).
- Событие `STARTED` в IT должно было публиковаться синхронно при «входе» в task-узел
  (как `populate` processed) — фактический контур не проверяем из-за DEF-001/002.
- REST-эндпоинт для несуществующего процесса (404) и для blank `processKey` (400)
  подтверждены корректно даже при текущих дефектах (эти ветки не требуют запуска
  процесса с listener-ем).
