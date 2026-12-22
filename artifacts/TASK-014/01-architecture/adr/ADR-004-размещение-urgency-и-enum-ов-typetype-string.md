# ADR-004 — Urgency и enum-ы: Urgency в domain, TaskEvent в engine, common-eventType = String

Статус: принято (round 1, 2026-12-22)
Основание: FR-07, NFR-01

## Контекст

1. `Urgency` (LOW/MEDIUM/HIGH/CRITICAL) используется и JPA-сущностью
   (`@Enumerated(STRING)`, колонка `task.urgency`), и DTO `Task`
   (JSON-поле). После рефакторинга сущность — `jpa`, DTO — `domain`.
2. `TaskEvent` (engine enum: STARTED/COMPLETED/TASK_CREATED/TASK_COMPLETED/
   PROCESS_COMPLETED + `typeSuffix()`) используется engine-слушателями при
   построении события; common-`TaskEventPayload` (ADR-002) должен описать
   `data.eventType`, а model-консьюмер уже работает со `String`
   (`"STARTED".equals(eventType)` и т.д.).

## Варианты

**Urgency:**
- **U1.** `Urgency` — в `model.domain` (рекомендация FR-07): сущность
  `jpa.TaskEntity` импортирует enum из domain.
- **U2.** `Urgency` — в `model.jpa`: domain-`Task` (REST-контракт) зависел бы
  от persistence-слоя — нарушение направления domain→jpa.

**Тип `eventType` в common-`TaskEventPayload`:**
- **E1.** `String` (текущая модель model; JSON-значение — имя enum engine).
- **E2.** enum `TaskEvent` (переносится в common): model-десериализация
  неизвестного `eventType` (новые/чужие значения) стала бы
  `MismatchedInputException` → не-ack → бесконечная передоставка события
  (текущее поведение model: неизвестный тип → состояние `{unknown, "!"+key}`,
  ack). Изменение поведения потребителя + зависимость common от engine-концепции.

## Решение

- **U1:** `Urgency` остаётся в `net.tyt.process.model.domain`. Хранимые значения
  (`LOW|MEDIUM|HIGH|CRITICAL`, `@Enumerated(STRING)`) и JSON-значения не
  меняются (NFR-01/NFR-02). В common enum не выносится — он не межмодулен.
- **E1:** `TaskEventPayload.eventType` — `String`. `TaskEvent` остаётся в
  `net.tyt.process.engine.event` (engine-specific: маппинг Camunda-слушателей,
  `typeSuffix()`).
- **Совместимость JSON (NFR-01):** engine сериализовал enum `TaskEvent` по имени
  (`"STARTED"`, `"COMPLETED"`, `"TASK_CREATED"`, `"TASK_COMPLETED"`,
  `"PROCESS_COMPLETED"`); после рефакторинга engine передаёт
  `event.name()` — строки те же, JSON байт-в-байт совпадает. Order/имена
  остальных полей record не меняются.
- **Обратно-совместимый 6-арг. конструктор** `TaskEventPayload` (без `taskName`)
  сохраняется в common (используется тестами и историческими вызовами).

## Последствия

+ Direction-зависимости: domain не зависит от jpa; common не зависит от engine.
+ Поведение model-консьюмера на неизвестном `eventType` сохранено (R4 design).
− Две «копии» знаний о типе события: enum в engine и строки в model/common —
  уже существуют (mirror-контракт, ADR-004 TASK-008); синхронизация — IT
  обоих модулей (ассерты на JSON).
− `TaskEvent.name()` в 3 engine-слушателях (T-06) — точка регрессии, закрыта
  unit-тестами слушателей.
