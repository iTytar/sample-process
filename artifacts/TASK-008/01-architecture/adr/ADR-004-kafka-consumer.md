# ADR-004: Kafka-потребитель в `process-model` — подписка на `task-events`, корреляция по businessKey, идемпотентность по event id

- Статус: **Proposed** (на подтверждение пользователем на шаге ARCHITECTURE_APPROVAL)
- Дата: 2026-12-05
- Основание: DEC-001/DEC-003, FR-04, NFR-02, AC-04
- Автор: architect (TASK-008)

## Контекст

`process-model` (8081) — сервис задач; **Kafka-потребителя нет**, события движка
(топик `task-events`) не обрабатываются. По DEC-001/DEC-003 статус задачи должен
обновляться **из события движка**: потребитель в `process-model` подписывается на
`task-events`, коррелирует по `businessKey` (= id задачи, ADR-002), вызывает обновление
состояния задачи.

## Варианты

- **A) `spring-boot-starter-kafka` + `@KafkaListener`/`@EnableKafka`, StringDeserializer +
  ручной парсинг CloudEvents (ObjectMapper), ручной ack (`Acknowledgment`), дедупликация
  по `CloudEvent.id`.** **Выбран.**
- B) JsonDeserializer в конверт `CloudEvent` — привязывает контракт процесса-model к типу;
  требуется гарантия корректного маппинга Jackson 3; отклонён в пользу явного ASCII-парсинга
  (String), симметрично продюсеру движка (StringSerializer).

## Решение

### Зависимости

- `process-model/pom.xml` — добавить `org.springframework.boot:spring-boot-starter-kafka`
  (compile). `process-model` собирается на **Boot 4.2.0** (наследует `process-parent`),
  spring-kafka 4.2.x доступен из BOM; доп. версий не указываем. (Примечание:
  `spring-boot-kafka`-автоконфигурация в Boot 4.x поставляется через starter — как в
  TASK-003 §3.3 для движка.)

### Контракт события (зеркало в `process-model`)

Независимый модуль (ADR-004 TASK-003/002: межмодульных `net.tyt.process` зависимостей
нет). В `process-model` вводится зеркальный контракт в `event/`:
- `event/CloudEvent` (record): `specversion, id, source, type, subject, time,
  datacontenttype, data` — десериализация structured-CloudEvents (как публикует движок).
- `event/TaskEventPayload` (record): `processInstanceId, taskId, taskDefinitionKey,
  eventType, timestamp, businessKey` — с новым полем бизнес-ключа (ADR-002).
- `event/TaskEvent` — строка/значение `data.eventType`. Для потребителя достаточно
  строкового `eventType`/`type`; enum не обязателен, но читается по `data.eventType`.

### Конфигурация (`spring.kafka.*` в `process-model/application.yml`)

```yaml
spring:
  kafka:
    bootstrap-servers: ${KAFKA_BOOTSTRAP_SERVERS:localhost:9092}
    consumer:
      group-id: ${PROCESS_MODEL_KAFKA_GROUP_ID:process-model}
      auto-offset-reset: earliest
      key-deserializer: org.apache.kafka.common.serialization.StringDeserializer
      value-deserializer: org.apache.kafka.common.serialization.StringDeserializer
      enable-auto-commit: false       # ручной ack — идемпотентность (см. ниже)
```

### Потребитель

- `@Service` `kafka/TaskEventConsumer` (или `consumer/`) с `@KafkaListener(
  topics = "${process-model.kafka.topic}", groupId = "${spring.kafka.consumer.group-id}")`,
  сигнатура `(String payload, Acknowledgment ack)`.
- Внутри: парсим `CloudEvent` из JSON (Jackson 3, `tools.jackson`), берём `data.businessKey`.
  Если `businessKey` пуст → **пропустить** (лог WARN, процесс не связан с задачей, AC-04
  сценария этого не требует). Если `businessKey` не пуст, но задачи с таким id нет →
  **пропустить** (лог WARN; событие для несуществующей/удалённой задачи).
- Есть задача → `taskService.applyProcessEvent(taskId, stateText, eventId)` (см. ADR-005).
- После успешной обработки — `ack.acknowledge()`. При ошибке обработки — **не**
  acknowledge (событие будет передоставлено, at-least-once), обёрнуть в исключение.

### Идемпотентность / повторная обработка

- Kafka: at-least-once + ручной ack: повторная доставка возможна (рестарт/ребаланс).
- Идемпотентность на уровне БД: дедупликация по **`CloudEvent.id`** (`sourceEventId`).
  В `domain.TaskState` добавляется поле `sourceEventId` (nullable, хранит id события).
  В `applyProcessEvent` в **одной транзакции**: если запись с таким
  `(task_id, sourceEventId)` уже есть → **idempotent skip** (вернуть существующую);
  иначе — append `seq = max(seq)+1` с `sourceEventId = eventId`.
- Существующее ограничение `UNIQUE (task_id, seq)` (ADR-006 TASK-002) сохраняется и
  защищает от конкурентной вставки одинакового `seq`; `seq = max+1` даёт корректный
  порядок истории (AC-04).
- Замечание (ADR-006 TASK-002/§17): у `ddl-auto=update` ограничение "только добавление",
  поэтому `sourceEventId` — **nullable** (существующие строки/новые таблицы не ломаются).
  Жёсткий DB-уникальный индекс `(task_id, sourceEventId)` на существующую таблицу через
  `ddl-auto=update` **не гарантируется** (риск); достаточность обеспечивается
  приложением (проверка перед вставкой в транзакции) + последовательной обработкой
  на одном потребителе партиции (ключ — `processInstanceId`). **Риск и ограничение
  зафиксированы в §риски design.md.**

### Сериализация/парсинг

Симметрично продюсеру: String в/из Kafka; `CloudEvent` сериализуется движком в JSON
строку. Потребитель десериализует строку в `CloudEvent` через `ObjectMapper` (Jackson 3).
При ошибке парсинга — исключение → не ack → передоставка (fail-fast), либо
`ErrorHandler` с логом (выбор — см. Q-ARCH-xx, минимально fail-fast). Значение по
умолчанию: **не ack при нераспарсиваемом сообщении** (ошибка контракта, хочет явного
внимания), т.к. контракт детерминирован.

## Последствия

- `process-model` становится зависимым от Kafka (NFR-02: допускается, Kafka уже
  используется движком).
- Появляется новый контракт событий (зеркало движка) — независимая реализация.
- События с `businessKey = null` игнорируются — «ручной»/автономный запуск процесса
  не влияет на задачи.
- Идемпотентность гарантирует корректное поведение при повторной доставке (AC-04,
  сценарий с embedded Kafka end-to-end).
