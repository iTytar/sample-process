# Defects: TASK-010, TESTING, раунд-06

### DEF-001
- Severity: major (межролевой блокер сборки — снят в текущем раунде)
- Критерий: AC-04 / NFR-01 (`./mvnw -B verify` → BUILD SUCCESS), T-26
- Ожидаемо: `testCompile`/`verify` по `process-model` проходит после удаления
  `taskStatus` (ADR-014); `*IT.java` используют актуальный контракт `TaskEventPayload`
  (7 полей или 6-арг без `taskName`).
- Фактически (до раунда-06): `TaskEventConsumerIT.java:509` вызывал удалённый
  (T-22) 8-аргументный конструктор `TaskEventPayload(..., businessKey, taskStatus,
  taskName)` → `no suitable constructor found` → `testCompile` по `process-model`
  падал, блокируя весь Maven-цикл модуля (и unit, и IT). Дополнительно `*IT.java`
  движка (`ProcessLifecycleEventsIT`, `ProcessStartWithTaskIdIT`, `TaskNameInCloudEventIT`,
  `GlobalNodeEventPublishingIT`) ожидали `data.taskStatus`, узел `setTaskStatus` и
  демо-цепочку из **5** событий.
- Шаги воспроизведения: `./mvnw -B -pl process-engine,process-model -am verify` до
  доработки тестировщика → BUILD FAILURE (testCompile).
- Доказательство (до раунда-06, из `self-check.md`/`step.json` разработчика):
  `process-model/src/test/java/net/tyt/process/model/TaskEventConsumerIT.java:509
  no suitable constructor found for TaskEventPayload(... businessKey, taskStatus, taskName)`.
- Статус: **fixed** — тесты приведены к новому контракту (см. `test-report.md`;
  `./mvnw -B verify` → BUILD SUCCESS, `process-model` IT 60/60, `testCompile` зелёный).

### DEF-002
- Severity: minor
- Критерий: инфраструктурный шум (не влияет на результат)
- Ожидаемо: чистое завершение тестов без исключений в логе.
- Фактически: при завершении `@EmbeddedKafka`-брокера в логе печатается
  `KafkaStorageException`/`NoSuchFileException` при закрытии
  `__cluster_metadata-0 ... .snapshot` (шум остановки встроенного брокера). Тесты
  при этом зелёные (FAIL/ERR = 0), `BUILD SUCCESS`. Это известное недостаточно
  чистое завершение embedded-Kafka в тестовом каркасе, не дефект продукта.
- Доказательство: `./mvnw -B verify` → BUILD SUCCESS; WARN/исключение только в фазе
  остановки брокера (после последнего теста).
- Статус: open (minor, инфраструктурный шум; не блокирует, согласовать с менеджером
  при желании устранить — вне scope TASK-010).

> Итог: открытых `blocker`/`major` нет. Единственный `minor` (DEF-002, шум embedded-Kafka)
> — инфраструктурный, на вердикт не влияет.
