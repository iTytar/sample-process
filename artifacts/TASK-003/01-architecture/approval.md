# Согласование архитектуры — TASK-003

- Роль: manager
- Шаг: ARCHITECTURE_APPROVAL
- Раунд: 01
- Ревизия: **5** (утверждена; основание DEC-010..017; ревизия 4 пересмотрена по блокеру Q-DEV-03)
- Дата: 2026-12-02
- Вердикт: **APPROVED_BY_USER**

## Краткая сводка дизайна (ревизия 4)

**Цель.** Модуль `process-engine` становится самостоятельным Spring Boot-приложением
(порт 8082) со встроенным движком Camunda 7, который публикует в Kafka (топик
`task-events`) CloudEvents-событие при входе/выходе из task-узла процесса.

**Ключевые решения (ADR):**
- **ADR-001 (Accepted)** — Camunda 7 подключена через `camunda-bpm-spring-boot-starter`
  7.24.0; модуль `process-engine` **понижен до Boot 4.0.x / Jackson 3.1.x**
  (module-level downgrade через import BOM `spring-boot-dependencies:4.0.0`);
  сознательное отклонение от NFR-02 только для этого модуля (DEC-010).
- **ADR-002** — публикация STARTED/COMPLETED через **ExecutionListener** (`start`/`end`)
  на task-узле (покрывает и user, и service tasks); `data.taskId` в COMPLETED
  допускает `null` (DEC-012).
- **ADR-003** — Kafka-продюсер `KafkaTemplate<String,String>`, ключ = `processInstanceId`;
  тесты на embedded-брокере (`@EmbeddedKafka`).
- **ADR-004** — `process-engine` независим от `process-model` (без межмодульных зависимостей).
- **ADR-005** — REST `POST /api/v1/processes/{processKey}/start` → **202** + `processInstanceId`; 400/404.

**Модель данных/контракт CloudEvents v1.0.1:**
- `type` = `net.tyt.process.task.started` / `.completed` (DEC-013 + DEC-014);
- `data.eventType` = `STARTED` | `COMPLETED`; `subject` = `processInstanceId:taskDefinitionKey`;
- `datacontenttype=application/json`; источники `source=process-engine`.

**Основные риски:** разнобой версий Boot в реакторе (4.0.x vs 4.2.0) — снят независимостью
модулей (ADR-004); конфликт транзитивов стартера Camunda с BOM 4.0.x — аудит `dependency:tree`;
Jackson 3.1/3.2 — не пересекаются по classpath; потеря события при откате транзакции —
вне scope (простой сценарий). Полный перечень — design.md §16.

**Альтернативы (отклонены):** standalone-ядро Camunda (`camunda-engine`+`camunda-engine-spring`)
вместо Boot-стартера; TaskListener/BPMN-event вместо ExecutionListener; `200` вместо `202`;
префикс `com.tyt` вместо `net.tyt`.

## Ответ пользователя

- Итерация согласования: 1/3 → ревизии 2/3 (DEC-010/011/012, DEC-013); 2/3 →
  ревизия 4 (DEC-014, `com.tyt` → `net.tyt`); 3/3 → согласовано.
- Ответ пользователя (итерация 3/3): **Согласовать, к разработке.**

## Решение

- Вынесено решение: **APPROVED_BY_USER**.
- Дизайн ревизии 4 и ADR-001..005 утверждены без изменений.
- DEC-014 подтверждено; дополнительных правок не запрошено.

## Следующий шаг

DEVELOPMENT (round-01) — разработчик приступает к реализации по `tasks.md`
(T-01..T-08) и design.md (ревизия 5).

---

## Ревизия 5 — пересогласование (по блокеру Q-DEV-03, DEC-017)

- Дата: 2026-12-02. Итерация согласования: отдельное пересогласование после блокера.
- Причина: утверждённый ранее вариант B (Camunda через `camunda-bpm-spring-boot-starter`
  7.24.0 на Boot 4.0.x) **не работает** — автоконфигурация 7.24.0 ссылается на
  `org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration`
  (класс, удалённый в Boot 4.0.x) → контекст не стартует (Q-DEV-03).
- Рассмотрена альтернатива Camunda 8/Zeebe: **отклонена** — распределённый движок,
  не встраивается в jar (противоречит FR-01/DEC-003), не снимает Boot-совместимость,
  добавляет внешнюю инфраструктуру (Zeebe/Operate/Tasklist/Testcontainers).
- Ответ пользователя: **вариант A — standalone Camunda 7** (`camunda-engine` +
  `camunda-engine-spring-6` 7.24.0, ручная конфигурация через `ProcessEngineConfig` +
  `EngineDeployer`); модуль остаётся на Boot 4.0.x / Jackson 3.1.x (BOM 4.0.4 — DEC-015).
- Ревизия 5 утверждена без изменений. ADR-001 пересмотрен (вариант A → Accepted).
- Остаточный риск Q-ARCH-06 (совместимость `camunda-engine-spring-6` ↔ Spring-линия
  Boot 4.0.x) — проверяется разработчиком в T-01/T-02 (`dependency:tree` + smoke).
- Вердикт: **APPROVED_BY_USER** (ревизия 5).

---

## Ревизия 6 — пересогласование (DEC-018, гибрид + расширение событий)

- Дата: 2026-12-02. Основание: пользователь вернул на согласование по Q-DEV-02
  (taskId в STARTED) и выбрал **гибрид (C) + расширение списка событий**.
- Контракт (rev 6): 4 события — node STARTED/COMPLETED (`data.taskId` null) +
  task TASK_CREATED/TASK_COMPLETED (`data.taskId` не-null); механика —
  ExecutionListener (node) + TaskListener (task); `type` =
  `net.tyt.process.task.started/.completed/.task-created/.task-completed`. Порядок
  user-задачи: STARTED → TASK_CREATED → TASK_COMPLETED → COMPLETED.
- Пересмотрены DEC-012 (двухуровневая семантика taskId) и AC-05 (расширенное
  множество событий/eventType/taskId).
- Ответ пользователя: **Утвердить, к реализации**.
- Вердикт: **APPROVED_BY_USER** (ревизия 6).
