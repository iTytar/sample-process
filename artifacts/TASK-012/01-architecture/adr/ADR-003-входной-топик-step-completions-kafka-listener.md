# ADR-003 (TASK-012): Входной Kafka-топик `step-completions` — `@KafkaListener` в process-engine, manual ack, at-least-once + идемпотентный обработчик; контракт с `step:{id,name}`

- Статус: принято (**рев. 2** — 2026-12-20, основание DEC-008 п.2/3: корреляция по `id`, DTO `ProcessStep`)
- Ревизии: 1 — 2026-12-20 (контракт `{"processInstanceId","step":"<имя>"}`);
  **2 — 2026-12-20 (действующая)**: `step` — объект `ProcessStep{id,name}`,
  корреляция по `id`
- Связь: FR-03/FR-05, AC-03/AC-05, DEC-004, **DEC-008 п.2/3**, NFR-02, ADR-001/005

## Контекст

Внешняя система публикует сообщения «закончить шаг» во входной топик
(FR-03). Выходной топик — существующий `task-events` (DEC-003).
**DEC-008 п.2/3 (рев. 2)**: корреляция — по **`id` шага** (activity id /
`taskDefinitionKey`); имя шага передаётся тоже — DTO **`ProcessStep{id,name}`**;
контракт REST и Kafka — `{"processInstanceId","step":{"id","name"}}`
(+опц. `comment`). Симметрия с «шагом начат» зафиксирована в design §5.4:
`STARTED` несёт `taskDefinitionKey`/`taskName` → «закончить шаг» несёт
`step.id`/`step.name`.

Образец потребительской конфигурации — `process-model`
(`TaskEventConsumer`, `ack-mode: manual_immediate`).

## Варианты

- **A (выбран, как в рев. 1)** — Spring `@KafkaListener` с ручным ack
  (manual_immediate) в process-engine, зеркало конвенции process-model.
- **B — batch-обработка**. Отклонено (как в рев. 1): избыточно для
  одиночных команд; усложняет идемпотентность/ack.
- **C — поллинг / внешний сервис**. Отклонено (как в рев. 1): против
  контракта (DEC-004/DEC-005) и/или новая инфраструктура (NFR-02).

## Решение

**A** с контрактом рев. 2.

- Топик: `step-completions` (default), `process-engine.kafka.input-topic`
  (`EngineProperties.Kafka.inputTopic`).
- **Формат** (plain JSON — команда, не CloudEvent; DEC-008 п.3):
  ```json
  { "processInstanceId": "12345",
    "step": { "id": "sampleTask", "name": "Sample auto task (demo)" },
    "comment": "опционально" }
  ```
  `processInstanceId` и `step.id` — обязательны; `step.name` — опционален
  (информационный, мягкая сверка, design §5.3); `comment` — опционален,
  не персистится; неизвестные поля игнорируются.
- Конфигурация `application.yml` (зеркало process-model):
  `spring.kafka.consumer.group-id: ${PROCESS_ENGINE_KAFKA_GROUP_ID:process-engine}`,
  `auto-offset-reset: earliest`, String-десериалайзеры,
  `enable-auto-commit: false`, `spring.kafka.listener.ack-mode: manual_immediate`.
  Producer-блок и `pom.xml` — без изменений (NFR-02).
- Обработчик (тонкий адаптер → `StepCompletionService`, ADR-005 рев. 2):
  - успех (шаг завершён по `id`) → INFO + **ack**;
  - «инстанс/активный шаг с `id` не найден» (дубль/устаревшее) → WARN +
    **ack** (без бесконечных ределиверий, FR-05);
  - **невалидное сообщение**: parse-ошибка JSON, либо blank
    `processInstanceId`/`step`/`step.id` → WARN + **не ack** (fail-fast,
    конвенция `TaskEventConsumer`).
- Старт: фоновые retry-циклы контейнера, контекст не роняется;
  docker-compose — engine после health брокера.

## Последствия

- AC-03: сообщение по `id` завершает первый активный ожидающий шаг с этим
  `taskDefinitionKey`; процесс продолжается (до `PROCESS_COMPLETED`).
- AC-05: crash между `complete` и ack → редоставка → «не найдено» →
  WARN + ack (идемпотентно).
- R5: poison-сообщение (невалидный JSON/blank id) — единственный
  потребитель топика — engine; диагностика WARN; пересоздание offset —
  операционная процедура.
- process-model не потребляет `step-completions` (NFR-03).
