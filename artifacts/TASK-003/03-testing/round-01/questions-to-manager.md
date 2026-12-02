# Вопросы менеджеру — TASK-003, round-01 (TESTING)

### Q-TEST-01
- Контекст: интеграционные тесты `ProcessLifecycleEventsIT` (AC-03/04/05) не
  запускаются: `@EmbeddedKafka` падает с `NoClassDefFoundError:
  org/apache/kafka/common/utils/Exit$Procedure`. В `process-engine/pom.xml`
  (зона разработчика) версии `spring-boot-*`/`spring-kafka` зафиксированы на 4.0.4
  (Q-DEV-04), но **`kafka-clients` не зафиксирован** — резолвится 4.4.0 (из
  родителя `spring-boot-starter-parent:4.2.0`, который перекрывает импортированный
  BOM 4.0.4). `spring-kafka-test:4.0.4` требует `kafka-clients:4.1.1`
  (в `4.4.0` класс `org.apache.kafka.common.utils.Exit` перенесён в `.internals`).
- Почему блокирует: без корректной версии `kafka-clients` встроенный брокер не
  стартует → AC-03/04/05 (публикация STARTED/COMPLETED в Kafka и контракт CloudEvents
  в реальном топике) не могут быть проверены; также `kafka-clients:4.4.0` попадает и
  на основной класс-путь (риск для продюсера).
- Варианты: A) зафиксировать `org.apache.kafka:kafka-clients` на 4.1.1 (или на
  свойство `kafka.version` линии 4.1.x) в `process-engine/pom.xml` (зона разработчика);
  B) задать `<kafka.version>4.1.1</kafka.version>` в модуле; C) поднять линию
  `spring-kafka`/`spring-kafka-test` до версии, совместимой с `kafka-clients:4.4.0`.
- Рекомендация: вариант A/B — зафиксировать `kafka-clients` на 4.1.1 (минимальное
  изменение, совместимо с `spring-kafka`/`spring-kafka-test` 4.0.4); это отражено в
  design §3.3/§16 (неполнота import-BOM — «при расхождении — явные версии в модульном pom»).
- Влияние: `pom.xml` process-engine, AC-03/04/05, рантайм-продюсер. Зона — разработчик,
  требует ADR-примечания (не «чинить молча»).

### Q-TEST-02
- Контекст: запуск процесса падает — `delegateExpression="${taskEventPublishingListener}"`
  не резолвится в Spring-бин (ENGINE-16004). Standalone-интеграция Camunda
  (`config/ProcessEngineConfig`, `SpringProcessEngineConfiguration`, DEC-017) не подключает
  выраженческий резолвер имён бинов Spring-контекста; бин `taskEventPublishingListener`
  существует, но движок его по имени не находит. `ProcessService` дополнительно
  маскирует `ProcessEngineException` в `ProcessNotFoundException` → вместо 202 клиент
  получает 404.
- Почему блокирует: AC-03/04/05 (события не публикуются — процесс не доходит до узла) и
  AC-06 (202 не воспроизводится). Это дефект main-кода (зона разработчика).
- Варианты: A) в `SpringProcessEngineConfiguration` подключить `ExpressionManager`/
  `DelegateExpressionResolver` для Spring-контекста (например, задать
  `setExpressionManager(new SpringExpressionManager(applicationContext, null))` или
  передать `applicationContext`/bean-резолвер; `SpringProcessEngineConfiguration`
  реализует `ApplicationContextAware` → убедиться, что контекст инжектируется);
  B) заменить `delegateExpression` на `class`-ссылку на бин (потребует пересмотра DI);
  C) явный `setDelegateExpressionResolver`/`SpringBeansResolver`.
- Рекомендация: вариант A — обеспечить резолв именованных Spring-бинов в
  `SpringProcessEngineConfiguration` (это штатная семантика `delegateExpression` по
  ADR-002/§9.1), и дополнительно убрать маскировку `ProcessEngineException` → 404 в
  `ProcessService` (или хотя бы логировать первопричину), чтобы диагностика не
  затруднялась.
- Влияние: `config/ProcessEngineConfig`, `service/ProcessService`, корректность кодов
  ответов; AC-03/04/05/06. Зона — разработчик.

### Q-TEST-03
- Контекст: `TestRestTemplate` отсутствует в `spring-boot-test:4.0.4` (Boot 4.x), поэтому
  интеграционные тесты используют JDK `HttpClient` + `@LocalServerPort` (вместо
  `TestRestTemplate` из design §12.2 «механизмы»). Поведение/покрытие не меняется.
- Почему блокирует: НЕ блокирует — уточняющий вопрос о допустимости отклонения в
  инструменте REST-клиента (дизайн §12.2 указывал `TestRestTemplate`/`MockMvc`/`WebTestClient`).
- Варианты: A) оставить JDK `HttpClient` + `@LocalServerPort` (минимальная зависимость);
  B) подключить `WebTestClient` (WebFlux — добавляет зависимость, не в стеке модуля);
  C) перейти на `@AutoConfigureMockMvc` + `webEnvironment=MOCK`.
- Рекомендация: A — оставить JDK `HttpClient` (не требует новых зависимостей, сохраняет
  `RANDOM_PORT` как в дизайне).
- Влияние: только инструмент теста, покрытие и контракт не затрагиваются. **Не блокирует.**
