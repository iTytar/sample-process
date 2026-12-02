# Вопросы менеджеру — TASK-003, round-01

> Все вопросы прежнего раунда (Q-DEV-01/02/03) **закрыты решениями** (DEC-015/016/017).
> Новый вопрос — **Q-DEV-04** (не блокирует). Открытых блокеров **нет**.

### Q-DEV-01 (ЗАКРЫТ → DEC-015)
- **Контекст:** design.md §0/§3.3/§13 и ADR-001 требовали понижение module `process-engine`
  до Boot **4.0.x / Jackson 3.1.x** через `import` BOM. В тексте указан
  `spring-boot-dependencies:4.0.0`, который тянет jackson-bom **3.0.2** (Jackson **3.0.x**),
  что противоречит цели «Jackson 3.1.x».
- **Решение (DEC-015):** выбран `spring-boot-dependencies:4.0.4` (даёт jackson-bom 3.1.0 = Jackson 3.1.x, spring-kafka 4.0.4) — минимальный патч линии 4.0.x, дающий нужную линию Jackson.
- **Почему закрыт:** принят менеджером как документальная правка к §0/§3.3/ADR-001; реализовано.
- **Влияние:** одна цифра версии BOM в `process-engine/pom.xml`.

### Q-DEV-02 (ЗАКРЫТ → DEC-016)
- **Контекст:** design.md §8 указывал «`JsonProcessingException` → `IllegalStateException`»,
  но в Jackson **3** (`tools.jackson`) этот класс **удалён**; метод
  `ObjectMapper.writeValueAsString(...)` объявляет `throws tools.jackson.core.JacksonException`.
- **Решение (DEC-016):** ловим `tools.jackson.core.JacksonException` → `IllegalStateException`; замысел сохранён.
- **Почему закрыт:** принято менеджером как уточнение имени типа под Jackson 3; реализовано.
- **Влияние:** только имя типа исключения в `KafkaTaskEventPublisher`.

### Q-DEV-03 (ЗАКРЫТ → DEC-017, БЛОКЕР)
- **Контекст:** smoke-тест `EngineApplicationTests.contextLoads` падал:
  `Failed to generate bean name for imported class 'org.camunda.bpm.spring.boot.starter.CamundaBpmAutoConfiguration'`
  → `ClassNotFoundException: org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration`.
  `camunda-bpm-spring-boot-starter:7.24.0` содержит `CamundaBpmAutoConfiguration` с
  `@AutoConfigureAfter(HibernateJpaAutoConfiguration.class)` — класс **Boot 3.x**, удалённый в
  **Boot 4.0.x** (JPA-автоконфигурация перенесена в `spring-boot-data-jpa`).
  Итог: автоконфигурация Camunda не загружается → контекст Boot не стартует → AC-02 и
  весь нижележащий контур (AC-03/04/05/06) недоступны.
- **Решение (DEC-017, ответ пользователя — вариант A):** переход на **standalone-ядро** —
  `camunda-engine` + `camunda-engine-spring-6` (7.24.0), ручная конфигурация через
  `SpringProcessEngineConfiguration` в `config/ProcessEngineConfig`; Boot-стартер
  `camunda-bpm-spring-boot-starter` **отменён**; модуль остаётся на **Boot 4.0.x / Jackson 3.1.x**.
  Пересмотр DEC-010/ADR-001 (вариант B → A).
- **Почему закрыт:** реализовано (config/ProcessEngineConfig + config/EngineDeployer), сборка зелёная.
- **Влияние:** pom (standalone-ядро вместо стартера), новый `config/`, конфигурация движка
  в Java вместо `camunda.bpm.*`.

### Q-DEV-04 (не блокирует) — импорт BOM 4.0.4 НЕ переопределяет версии spring-boot-*/spring-kafka
- **Контекст:** реализовал standalone-перевод по DEC-017. Проверка `./mvnw -pl process-engine dependency:tree`
  выявила: **`import` BOM `spring-boot-dependencies:4.0.4` в `process-engine/pom.xml`
  (собственный `dependencyManagement`) НЕ переопределяет** версии `spring-boot-*` и
  `spring-kafka`. Они разрешаются из унаследованного **`spring-boot-starter-parent:4.2.0`**
  (родитель `process-parent`), т.е. свойства `<spring-boot.version>`/`<spring-kafka.version>`
  этого родителя перекрывают импортированную BOM. Итог — **смешанный classpath**:
  `spring-boot`/`spring-kafka`/`spring-boot-autoconfigure` = **4.2.0**, а `spring-framework` =
  **7.0.6**, `jackson-databind` = **3.1.0**, `micrometer` = **1.16.4**. Из-за этого контекст
  падал: `NoSuchMethodError: DefaultMeterObservationHandler.builder(MeterRegistry)`
  (`spring-boot-micrometer-metrics:4.2.0` ждёт micrometer 1.18.0, а даунгрейд дал 1.16.4).
  Ровно тот риск из design §16 («неполнота import-BOM → может оставить spring-boot/spring-kafka
  на 4.2.0 → смешанный класс-путь»).
- **Что сделал:** зафиксировал **явно** версии **всех** `spring-boot-*` и `spring-kafka` на
  **4.0.4** в `dependencyManagement` `process-engine/pom.xml` (прямые `<version>`), сохранив
  `import` BOM. Теперь цельный стек Boot **4.0.4 / Jackson 3.1.0 / spring-framework 7.0.6 /
  micrometer 1.16.4 / spring-kafka 4.0.4** — сборка зелёная, smoke проходит.
- **Почему блокирует:** нет — сборка и контекст работают; но отклонение от механизма,
  описанного в design §0/§3.3/§16 (модуль ждал, что сработает один `import` BOM), и §16 прямо
  предписывает «при расхождении — явные версии в модульном pom (требует ADR-вопроса, не «чинить молча»)».
- **Варианты:**
  - A) Явная фиксация версий `spring-boot-*`/`spring-kafka` = 4.0.4 в `dependencyManagement`
    (смех через явные `<version>`) — **реализовано мной** (цельный стек, сборка зелёная).
  - B) Оставить буквальную схему (один `import` BOM) — получается смешанный classpath (4.2.0 + 3.1.0),
    контекст падает (NoSuchMethodError micrometer) → AC-02 не выполняется.
  - C) Полностью отказаться от понижения (модуль на Boot 4.2.0) — standalone-ядро работает на
    Spring 7, но противоречит букве DEC-010/015/017 (модуль на Boot 4.0.x / Jackson 3.1.x).
- **Рекомендация:** A — явная фиксация версий. Это единственный вариант, дающий **цельный**
  стек Boot 4.0.x / Jackson 3.1.x (как требует DEC-010/015/017) при сохранении родителя
  `process-parent` (иначе модуль выпадает из реактора).
- **Запрос к менеджеру/архитектору:** отразить в **design.md §3.3 и §16** (и, при желании,
  ADR-001), что `import` BOM 4.0.4 недостаточен и требуется явная фиксация версий
  `spring-boot-*`/`spring-kafka` в модульном pom. Зона `01-architecture/**` — не моя, изменений
  не вносил; подтверждение достаточности — за review (архитектор).

> **Доп. (non-blocking, для сведения):** Q-DEV-05 — в `sample-process.bpmn` добавлен
> `camunda:historyTimeToLive="30"` (Camunda 7.24 + `history=HISTORY_AUDIT` требует не-null
> historyTimeToLive, иначе `ENGINE-12018` при деплое; в design §5 атрибута нет).
> Q-DEV-06 — добавлен `spring-boot-starter-kafka` (в Boot 4.x Kafka-автоконфигурация вынесена
> из `spring-boot-autoconfigure` в модуль `spring-boot-kafka`; без starter-а нет бина
> `KafkaTemplate`, см. design §8/ADR-003). Q-ARCH-06 (совместимость standalone-ядра ↔
> Spring-линия Boot 4.0.x) — **закрыта**: фактический резолв `spring-framework` = **7.0.6**,
> движок стартует (smoke зелёный).
