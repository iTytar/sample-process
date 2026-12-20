# Defects: TASK-011, TESTING, rework round-02

## DEF-001

- **Severity:** major
- **Критерий:** AC-06 (`./mvnw -B verify` — BUILD SUCCESS; «существующие `*IT` не
  регрессируют»)
- **Компонент:** тестовая инфраструктура (IT TASK-010/TASK-008 в `process-engine` +
  механизм `@EmbeddedKafka` spring-kafka 4.0.4), **не продуктовый код**
- **Статус:** **CLOSED** (фикс в round-02, DEC-007)

### Описание (полное — `03-testing/round-01/defects.md`)

Латентное перекрёстное столкновение event-count-тестов TASK-010: один общий
embedded-топик `task-events` для **двух** Spring-контекстов failsafe-JVM (5
embedded-IT-классов делят один контекст/брокер/H2; 4 не-embedded IT-класса делят
второй контекст со своим H2) + JVM-глобальное `System.setProperty(
"spring.kafka.bootstrap-servers")` в `EmbeddedKafkaKraftBroker.start()` (не
очищается в `destroy()` — подтверждено декомпиляцией spring-kafka-test 4.0.4) →
producer второго контекста публикует в тот же embedded-брокер; независимые
H2-счётчики порождают равные `processInstanceId`; event-count-тесты фильтруют общий
топик только по pi → события чужого контекста попадают в выборку
(`GlobalNodeEventPublishingIT`: «Expected size: 3 but was: 6»; в 1 прогоне round-01
также `TaskNameInCloudEventIT.taskLevelEventsHaveNullTaskName`). С
`ProcessTaskAttributesIT` (TASK-011, сдвиг H2-ID-счётчиков) столкновение стало
детерминированным (3/3 прогона), без него — латентно.

### Фикс (round-02, только зона тестировщика `*IT.java`)

Изоляция топика по Spring-контексту — минимальный чистый фикс, без правок
`src/main/**`, `pom.xml`, `process-ui/**`:

1. **4 не-embedded IT-класса** (`ProcessTaskAttributesIT`, `ProcessBpmnAndDeleteApiIT`,
   `ProcessesApiIT`, `ProcessStartApiIT`): `@TestPropertySource(properties =
   "process-engine.kafka.topic=task-events-non-assert")` — их события уходят в
   отдельный топик, который не читает ни один тест. `@TestPropertySource` имеет
   наивысший приоритет (выше system-properties) → независимо от JVM-«наследия»
   `spring.kafka.bootstrap-servers` и порядка инициализации.
2. **5 embedded-IT-классов** (`GlobalNodeEventPublishingIT`, `TaskNameInCloudEventIT`,
   `ManualNodeListenerNoDuplicateIT`, `ProcessStartWithTaskIdIT`,
   `ProcessLifecycleEventsIT`): `@EmbeddedKafka(partitions = 1, topics =
   {"task-events", "task-events-non-assert"})` — второй топик предсоздаётся на
   embedded-брокере (аннотация идентична во всех 5 классах → они продолжают делить
   один контекст/брокер, без лишнего поднимания контекстов).
3. Внутри embedded-контекста — один H2 → `processInstanceId` уникальны →
   фильтрация по pi точна; «чужие» pi другого контекста физически не попадают в
   читаемый топик.

### Подтверждение закрытия

- До фикса (round-01): детерминированное падение `GlobalNodeEventPublishingIT`
  при наличии `ProcessTaskAttributesIT` (3/3 прогона).
- Первый прогон фикса (r1, до устранения DEF-002): `GlobalNodeEventPublishingIT`
  **зелёный** (столкновение pi устранено); упала только гонка чтения DEF-002.
- После полного фикса: `./mvnw -B verify` — **BUILD SUCCESS, 3/3 последовательных
  прогона** (все 5 модулей), в т.ч. `process-engine` 38 IT / 0 Failures.

---

## DEF-002

- **Severity:** minor
- **Критерий:** AC-06 (косвенно: стабильность `./mvnw -B verify`)
- **Компонент:** тестовая инфраструктура — цикл чтения Kafka в
  `TaskNameInCloudEventIT.readAllTaskEvents` (`process-engine`), **не продуктовый код**
- **Статус:** **CLOSED** (фикс в round-02)

### Описание

Гонка чтения (латентная, пре-екзистинг — один срыв в round-01 с тем же
assertion, атрибутировался DEF-001). Старое условие выхода цикла
(`while (matching.size() < 2)`) — «набрано 2 события данного pi» — могло
удовлетвориться **не-TASK** событиями того же инстанса: для userTask-процесса
при старте публикуются node-level `STARTED` и `TASK_CREATED` (глобальный
parse-listener TASK-010), и оба могли попасть в первый poll раньше, чем
асинхронная доставка `TASK_COMPLETED` (публикуется в `taskService.complete()`,
`kafkaTemplate.send` буферизует запись) доберётся до брокера. Цикл завершался
рано → «ожидается одно TASK_COMPLETED — Expected size: 1 but was: 0».

### Доказательство (прогон r1, фикс DEF-001, до фикса DEF-002)

В логе все 4 события инстанса `processInstanceId=28` опубликованы в
`task-events` (т.е. изоляция топиков работает) в интервале 11 мс:

```
07:40:15.583 DEBUG n.t.p.e.kafka.KafkaTaskEventPublisher : Отправка CloudEvent в Kafka: topic=task-events, type=net.tyt.process.task.started,  subject=28:userTask, key=28
07:40:15.584 DEBUG n.t.p.e.kafka.KafkaTaskEventPublisher : Отправка CloudEvent в Kafka: topic=task-events, type=net.tyt.process.task.task-created, subject=28:userTask, key=28
07:40:15.593 DEBUG n.t.p.e.kafka.KafkaTaskEventPublisher : Отправка CloudEvent в Kafka: topic=task-events, type=net.tyt.process.task.task-completed, subject=28:userTask, key=28
07:40:15.594 DEBUG n.t.p.e.kafka.KafkaTaskEventPublisher : Отправка CloudEvent в Kafka: topic=task-events, type=net.tyt.process.task.completed,  subject=28:userTask, key=28
```

при этом тест завершился за **0,076 с** (ни одного 15-с batch-таймаута) с
`[ожидается одно TASK_COMPLETED] Expected size: 1 but was: 0` — первый poll
собрал первые 2 записи pi=28, условие `size < 2` сняло цикл до доставки
остальных.

### Фикс

Условие выхода цикла — «увидены **и** `TASK_CREATED`, **и** `TASK_COMPLETED`
данного pi» (флаги по `data.eventType`), а не «набрано 2 события». Подтверждение:
прогоны r2/r3 полных `./mvnw -B verify` — `TaskNameInCloudEventIT` 2/2, BUILD SUCCESS.

---

Новых дефектов в round-02 не выявлено.
