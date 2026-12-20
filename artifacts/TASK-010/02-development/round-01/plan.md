# Plan: TASK-010 — DEVELOPMENT, round-01

- Шаг: 02-development, round-01
- Роль: developer
- Основание: `01-architecture/design.md` (§3.2–§3.5), ADR-011, ADR-012 (вариант B, DEC-006),
  `01-architecture/tasks.md` (T-01..T-06)
- Зоны записи: `process-engine/src/main/**`, `process-model/src/main/**`,
  `artifacts/TASK-010/02-development/**`. UI, `process-gateway`, `pom.xml` — не трогаю.

## Закрываемые задачи

- **T-01 [eng]** — поле `taskName` в `TaskEventPayload` движка + обратно-совместимый 7-арг конструктор.
- **T-02 [eng]** — заполнение `taskName` в `TaskEventPublishingListener` (node-level STARTED/COMPLETED) с fallback на `taskDefinitionKey` (DEC-002).
- **T-03 [eng]** — фиксация `taskName = null` в task-/process-level слушателях (DEC-003).
- **T-04 [mdl]** — зеркальное поле `taskName` в `TaskEventPayload` модели + обратно-совместимые конструкторы.
- **T-05 [mdl]** — извлечение `taskName` из события в `TaskEventConsumer` и передача в `TaskEventService`; DEBUG-лог без PII.
- **T-06 [mdl]** — имя шага вместо `state` в `TaskEventService.stateTextFor(...)` — **вариант B (DEC-006)**; делегирующий overload с новым параметром; ограничение длины `state` (100).

Задачи T-07 / T-08 — интеграционные (`*IT.java`, зона тестировщика) — **в этом раунде не реализуются**, только unit-тесты (T-01..T-06).

## Порядок

1. T-01 → T-02 → T-03 (движок: контракт + заполнение + фиксация null).
2. T-04 → T-05 → T-06 (model: зеркало + извлечение + применение).
3. Unit-тесты для каждого изменения (движок и model).
4. `./mvnw -B -pl process-engine,process-model -am test` — зелёная.

## Затрагиваемые файлы

### process-engine (src/main)
- `event/TaskEventPayload.java` — T-01
- `listener/TaskEventPublishingListener.java` — T-02
- `listener/TaskEventPublishingTaskListener.java` — T-03
- `listener/ProcessCompletionListener.java` — T-03

### process-engine (src/test, unit)
- `event/TaskEventPayloadTest.java` — новый (T-01)
- `listener/TaskEventPublishingListenerTest.java` — T-02
- `listener/TaskEventPublishingTaskListenerTest.java` — T-03
- `listener/ProcessCompletionListenerTest.java` — T-03

### process-model (src/main)
- `event/TaskEventPayload.java` — T-04
- `kafka/TaskEventConsumer.java` — T-05
- `service/TaskEventService.java` — T-06

### process-model (src/test, unit)
- `event/TaskEventPayloadTest.java` — новый (T-04)
- `kafka/TaskEventConsumerTest.java` — T-05
- `service/TaskEventServiceTest.java` — T-06

## Критерии готовности раунда

- `./mvnw -B -pl process-engine,process-model -am test` — BUILD SUCCESS.
- Все unit-тесты зелёные; существующие — не сломаны (обратная совместимость).
- Изменения только в `process-engine`/`process-model`; UI и `pom.xml` не затронуты (NFR-02/05).
- `TaskEventPayload` обеих зон — поле `taskName`; слушатели/потребитель/сервис — по §3.4/§3.5 дизайна.
