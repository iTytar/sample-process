# ADR-011: Поле `taskName` в событии движка (node-level) — источник имени узла и обратная совместимость

- Статус: Accepted
- Дата: 2026-12-06
- Задача: TASK-010
- Основание: FR-01, FR-02, FR-03, FR-05, NFR-03; DEC-002, DEC-003, DEC-005; согласование Q-ARCH-01 → DEC-006 (вариант B)

## Контекст

Событие движка (`TaskEventPayload`) несёт `taskDefinitionKey` (id узла), `taskStatus`,
`businessKey`, но не имя BPMN-узла. Требуется, чтобы имя шага («Шаг 1» / «Sample auto
task (demo)») попадало в событие node-level (`STARTED`/`COMPLETED`) и использовалось в
`process-model` как текст состояния.

## Рассмотренные варианты

- **A. Добавить поле `taskName` (String) в `TaskEventPayload`** (движок + зеркало в
  process-model), заполнять в `TaskEventPublishingListener` из
  `execution.getCurrentActivityName()` с fallback на `getCurrentActivityId()`
  (`taskDefinitionKey`). — выбрано.
- B. Использовать уже существующий `taskStatus` (processVariable) и не добавлять поле —
  противоречит DEC-002/DEC-005 и не даёт имени узла.
- C. Вычислять имя узла на стороне `process-model` из BPMN-определения — требует
  доступа к модели процесса в потребителе; увеличивает связность, противоречит
  разделению зон (движок владеет BPMN) и FR-01.
- D. Передавать имя через `subject` CloudEvent (`pi:key:name`) — ломает существующий
  контракт `subject` и обратную совместимость (NFR-03), смешивает семантику.

## Решение

1. **Имя поля — `taskName`**, тип `String`, значение null. (DEC-005)
2. Для node-level `STARTED`/`COMPLETED` — `taskName` = `getCurrentActivityName()`;
   если `null`/blank → `getCurrentActivityId()` (== `taskDefinitionKey`) (DEC-002).
3. Для `TASK_CREATED`/`TASK_COMPLETED`/`PROCESS_COMPLETED` — `taskName = null` (DEC-003).
4. В `TaskEventPayload` обеих зон — обратно-совместимые конструкторы (с прежним числом
   аргументов), чтобы существующие вызовы/тесты компилировались и старые события
   десериализовались (NFR-03).
5. В `CloudEvent` структура не меняется — расширяется поле `data` (обратная совместимость).

## Последствия

- Положительные:
  - История задачи получает осмысленное имя шага.
  - Без новых зависимостей и правок `pom.xml` (NFR-02); UI не затронут (NFR-05).
  - Обратная совместимость Kafka: старые события → `taskName=null` → fallback;
    старые потребители игнорируют новое поле.
- Отрицательные/риски:
  - Для node-level `STARTED` меняется смысл `state` (имя вместо `taskStatus`) —
    согласовано решением DEC-006 (вариант B); для `COMPLETED` смысл не меняется
    (остаётся «НЕ ОПРЕДЕЛЕНО»).
  - Зависимость надёжности `getCurrentActivityName()` на node-level end.
