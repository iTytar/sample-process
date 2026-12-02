# Отчёт о сдаче — TASK-003 — Движок процессов (module process-engine)

- Роль: manager
- Шаг: DELIVERY (round-01)
- Дата: 2026-12-03
- Статус: готово к передаче пользователю

## Что реализовано

Модуль `process-engine` превращён из jar-скелета в **самостоятельное Spring Boot-приложение**
(порт **8082**) со **встроенным standalone-движком Camunda 7** (7.24.0, `camunda-engine` +
`camunda-engine-spring-6`), которое публикует в Kafka **CloudEvents**-события при
прохождении task-узла процесса.

### Ключевые возможности
- **REST-запуск процесса:** `POST /api/v1/processes/{processKey}/start` →
  `202 Accepted` + `{ "processInstanceId": "..." }`; `400` (пустой ключ), `404`
  (процесс не найден), `500` (прочее). Единый формат ошибок `ApiError`.
- **События в Kafka топик `task-events`** (CloudEvents v1.0.1, JSON):
  | Уровень | eventType | type | taskId |
  |---|---|---|---|
  | node | STARTED | `net.tyt.process.task.started` | null |
  | node | COMPLETED | `net.tyt.process.task.completed` | null |
  | task | TASK_CREATED | `net.tyt.process.task.task-created` | не-null |
  | task | TASK_COMPLETED | `net.tyt.process.task.task-completed` | не-null |
- **Механизм:** гибрид — `ExecutionListener` (вход/выход узла, покрывает user и service
  задачи) + `TaskListener` (жизненный цикл ресурса Camunda Task, задача `taskId`).
  Для user-задачи: `STARTED → TASK_CREATED → TASK_COMPLETED → COMPLETED`.
- **Minimal BPMN:** `sampleProcess` с user-task `sampleTask` (`camunda:assignee=demo`),
  автодеплой при старте.
- **Наблюдаемость:** `/actuator/health`, `/actuator/info`; логи без PII.
- Модуль **независим** от `process-model` (без межмодульных зависимостей, ADR-004).

## Как запустить (локально, для проверки)

```bash
# сборка (из корня)
./mvnw -B verify

# запуск (из корня; для публикации событий нужен Kafka на localhost:9092,
# по умолчанию берётся KAFKA_BOOTSTRAP_SERVERS; движок стартует и без брокера —
# KafkaTemplate ленивый)
./mvnw -B -pl process-engine spring-boot:run
```

Затем (при поднятом Kafka):

```bash
curl -i -X POST http://localhost:8082/api/v1/processes/sampleProcess/start
# → 202 Accepted, {"processInstanceId":"<uuid>"}
```

События появятся в топике `task-events` при прохождении узла (пользовательская
задача завершается через Camunda TaskService / Tasklist).

## Подтверждение критериев приёмки (тесты, сборка, артефакты)

| AC | Критерий | Подтверждение |
|---|---|---|
| AC-01 | корневой `./mvnw -B verify` → BUILD SUCCESS | ✅ все 5 модулей SUCCESS |
| AC-02 | движок поднимается | ✅ `EngineApplicationTests.contextLoads` (`taskEngine`, standalone) |
| AC-03/04 | события при входе/выходе (STARTED/COMPLETED + TASK_CREATED/TASK_COMPLETED) | ✅ IT на embedded Kafka |
| AC-05 | формат CloudEvents v1.0.1, 4 типа, `taskId` node-null/task-not-null | ✅ IT + unit |
| AC-06 | REST 202/400/404 | ✅ `ProcessStartApiIT` + unit |

- **Unit (surefire):** 28/28 PASS. **Интеграционные (failsafe):** 4/4 PASS.
- **Сборка:** корневой `./mvnw -B verify` → BUILD SUCCESS.

## Известные ограничения / решения в процессе

- **Стек модуля:** `process-engine` собран на **Boot 4.0.x / Jackson 3.1.x / Spring 7.0.x**
  (standalone-ядро Camunda 7.24, DEC-010/015/017) — **осознанное отклонение от NFR-02**
  (общий Boot 4.2.0) только для этого модуля. Остальные модули — на 4.2.0. Разнобой
  версий не ломает реактор (модули независимы).
- **`data.taskId` на node-уровне (STARTED/COMPLETED) = `null`** — задача (ресурс Camunda
  Task) на «входе узла» ещё не создана; гарантия `taskId` перенесена на task-события
  (TASK_CREATED/TASK_COMPLETED) — **DEC-018**.
- **`taskId` только для user-задач** — service-задача даёт 2 node-события без TASK_*.
- **Потеря события при откате транзакции** — публикация «в потоке» движка; Transactional
  Outbox **вне scope** (принято в ADR-002, простой happy-path сценарий).
- **Camunda 7 CE EOL после 7.24** — замороженный C7; путь миграции — отдельное решение.
- **Реальный Kafka-брокер** — вне scope (тесты на embedded); для прода нужен внешний брокер.

## Артефакты

- `01-architecture/approval.md` — APPROVED_BY_USER (ревизия 6).
- `01-architecture/review.md` — APPROVED.
- `03-testing/round-02/test-report.md` — PASS (AC 6/6).
- Код: `process-engine/` (порт 8082), определения событий/слушателей/продюсера.

## Замечания пользователя

- Ответ пользователя на сдачу (2026-12-03): **Принять**.
- Замечаний не поступило.
- Вердикт: **ACCEPTED_BY_USER**. DEC-019. Переход к ACCEPTANCE.
