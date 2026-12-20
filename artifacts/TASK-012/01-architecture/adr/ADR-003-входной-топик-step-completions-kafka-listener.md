# ADR-003 (TASK-012): Входной Kafka-топик `step-completions` — `@KafkaListener` в process-engine, manual ack, at-least-once + идемпотентный обработчик

- Статус: принято
- Дата: 2026-12-20
- Связь: FR-03/FR-05, AC-03/AC-05, DEC-004, NFR-02, ADR-001/005

## Контекст

Внешняя система публикует сообщения «закончить шаг»
`{"processInstanceId","step"}` (+опц. комментарий) во входной топик
(FR-03, DEC-004). Выходной топик — существующий `task-events` (DEC-003),
новый топик только **входной**. `process-engine` сейчас — только
продюсер (`KafkaTaskEventPublisher`, `spring-boot-starter-kafka` в pom).
Образец потребительской конфигурации в проекте — `process-model`
(`TaskEventConsumer` + `spring.kafka.consumer.*`, `ack-mode: manual_immediate`,
group `process-model`).

## Варианты

- **A — Spring `@KafkaListener`** с ручным ack (manual_immediate) в
  process-engine, зеркалирующий конвенцию process-model (выбран).
- **B — `spring-kafka`'s `KafkaConsumer` вручную / `@KafkaListener` с
  batch-обработкой**. Отклонено: избыточно для одиночных команд; batch
  усложняет идемпотентность/ack на сообщение.
- **C — поллинг брокера / REST-пубка во внешний сервис**. Отклонено:
  против контракта DEC-004 (топик) и/или новая инфраструктура (NFR-02).

## Решение

**A.**

- Топик: `step-completions` (default), `process-engine.kafka.input-topic`
  (`EngineProperties.Kafka.inputTopic` — `@ConfigurationProperties`, без
  `@Value`).
- Формат — plain JSON (команда, не CloudEvent):
  `{"processInstanceId":"...","step":"...","comment":"..."}`; неизвестные
  поля игнорируются; `comment` опционален, не персистится (логи, DEBUG).
- Конфигурация `application.yml` (зеркало process-model):
  `spring.kafka.consumer.group-id: ${PROCESS_ENGINE_KAFKA_GROUP_ID:process-engine}`,
  `auto-offset-reset: earliest`, String-десериалайзеры,
  `enable-auto-commit: false`, `spring.kafka.listener.ack-mode: manual_immediate`.
  Producer-блок без изменений. `pom.xml` без изменений (starter уже даёт
  consumer-автоконфигурацию) — NFR-02.
- Обработчик — тонкий адаптер (T-05): парсинг →
  `StepCompletionService.completeStep(pi, step, comment)` (ADR-005).
  Семантика ack:
  - успех (шаг завершён) → INFO-лог + **ack**;
  - «инстанс/активный шаг не найден» (дубль после обработки, устаревшее
    сообщение, инстанс уже завершён) → WARN-лог + **ack** (без бесконечных
    ределиверий — идемпотентность дублей, FR-05);
  - ошибка парсинга JSON → **не ack** (fail-fast, передоставка — конвенция
    `TaskEventConsumer` process-model).
- Старт: контейнер listener'а при недоступном брокере делает фоновые
  retry-циклы, контекст не роняет (паттерн process-model подтверждён
  его IT); docker-compose уже держит engine после health-готовности
  брокера.

## Последствия

- AC-03: сообщение топика завершает первый активный ожидающий шаг с
  именем; процесс продолжается (до `PROCESS_COMPLETED` при последнем шаге).
- AC-05 (в связке с ADR-001/005): crash между `complete` и ack →
  редоставка → «не найдено» → WARN + ack (идемпотентно); рестарт движка →
  ожидающие задачи в H2, сообщение дойдёт/будет повторено.
- Риск R5 (poison-сообщение): единственный потребитель топика — engine;
  диагностика — WARN-логи; пересоздание offset — операционная процедура.
- process-model не потребляет `step-completions` (другой топик/группа) —
  нерегрессия (NFR-03).
