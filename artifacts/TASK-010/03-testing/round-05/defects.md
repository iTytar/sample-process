# Defects: TASK-010 — TESTING, round-05

Открытых дефектов (`blocker`/`major`/`minor`) в раунде round-05 **не обнаружено**.

## Кратко (по фактическому прогону)

- Новый интеграционный тест `ManualNodeListenerNoDuplicateIT#manualAndGlobalNodesPublishExactlyOnce`
  (**PASS**) подтвердил сквозное «ровно один»: узел **с ручным**
  `camunda:executionListener delegateExpression="${taskEventPublishingListener}"`
  (`manualStepA`) и узел **без ручного** node-listener'а (`globalStepB`) публикуют
  node-level `STARTED`/`COMPLETED` **ровно один раз** (счётчик одинаковых событий на
  узел == 1; полный набор из 5 событий). Фикс round-05 (риск №6 ADR-013) корректен.
- Полная сборка `./mvnw -B verify` — **BUILD SUCCESS** (Reactor: parent, ui, gateway,
  model, engine — все SUCCESS), Fail 0 / Error 0 / Skip 0; регресса нет.
- Зоны NFR-05 соблюдены: round-05 изменил только `process-engine`
  (main parse-listener + config unit-тест — зона developer, `*IT.java` + тест-BPMN —
  зона tester) и `artifacts/TASK-010/**`; `process-model`, `process-gateway`,
  `process-ui`, `pom.xml` — не затронуты данным раундом.

## Побочная запись (инфраструктура, не дефект продукта)

При завершении одного из `@EmbeddedKafka`-тестов в консоли появился benign
Kafka-лог при корректном shutdown встроенного брокера
(`NoSuchFileException ... __cluster_metadata-0/....snapshot` при переименовании
временного каталога `/tmp/kafka-*/`). Все тесты при этом прошли
(Tests run X, Failures 0, Errors 0); это известная особенность остановки
`EmbeddedKafka`-брокера в тестовой среде, на результат сборки и корректность
продукта не влияет. В дефекты (blocker/major/minor) не заношу — подтверждено, что
все тесты выполнения зелёные и `BUILD SUCCESS`. Отмечаю как риск/ограничение
для менеджера (см. `test-report.md`, §Риски).

## Запись дефектов

| DEF | Severity | Статус | Описание |
|---|---|---|---|
| — | — | — | Открытых дефектов нет |
