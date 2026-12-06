# ADR-009: Источник состояния задачи — `data.taskStatus` (processVariable `taskStatus`); снятие постоянного «НЕ ОПРЕДЕЛЕНО»

- Статус: **Accepted** (ревизия 3 — финал, DEC-012..DEC-015; демо-шаг `taskStatus` уточнён
  по DEC-016 — см. ADR-010)
- Дата: 2026-12-06
- Роль: architect (TASK-008)
- Основание: DEC-012, DEC-013, DEC-014, DEC-015, FR-04, AC-04, AC-09; **уточнение демо-шага —
  DEC-016 (ADR-010)**
- Суперседирует (частично): ADR-005 (первичный источник состояния — **полностью удалён**,
  DEC-015), ADR-007 (переходное «НЕ ОПРЕДЕЛЕНО»)

## Контекст

Ревизия 2 (DEC-010) ввела переходное состояние **«НЕ ОПРЕДЕЛЕНО»**: оно записывалось
синхронно в `associateProcess` (после «Старт») и для событий `COMPLETED`/`TASK_COMPLETED`;
прочие события маппились `eventStateMapping.getOrDefault(eventType, eventType)`
(ADR-005, default = имя `eventType`).

По итогам live-проверки после DEC-011 (fix Kafka в docker-compose) пользователь обнаружил:
**состояние задачи остаётся «НЕ ОПРЕДЕЛЕНО»** — за счёт того, что маппинг ревизии 2 переводил
`COMPLETED`/`TASK_COMPLETED` в «НЕ ОПРЕДЕЛЕНО», а `eventStateMapping` (пустой, default = имя
`eventType`) не давал человекочитаемого статуса. Синтетическое «НЕ ОПРЕДЕЛЕНО» «залипло» как
постоянное значение и не отражало фактический статус процесса.

Корень проблемы: состояние вычислялось из **типа события** (`eventType`), а не из того,
что **задаёт процесс**. Ни одна переменная процесса не несла «смыслового» статуса.

## Варианты

### A) Состояние из `eventType` + переходное «НЕ ОПРЕДЕЛЕНО» (ревизия 2, статус-кво)
- Плюсы: реализовано.
- Минусы: даёт технические/синтетические статусы (`COMPLETED`, `НЕ ОПРЕДЕЛЕНО`), не связанные
  с фактическим ходом процесса; «залипает» на «НЕ ОПРЕДЕЛЕНО». Отклонён (DEC-012).

### B) Состояние из processVariable `taskStatus` событии + fallback `! <taskDefinitionKey>` (предлагаемое)
- Движок публикует в событие поле **`data.taskStatus`** = processVariable `taskStatus`;
  потребитель: `stateText = (taskStatus не пуст) ? taskStatus : "! " + taskDefinitionKey`.
- Плюсы: состояние **напрямую отражает то, что задаёт процесс** (единственный осмысленный
  источник); fallback `! <key>` информативен (идентификатор узла), а не «застрявшее» значение;
  снимает постоянное «НЕ ОПРЕДЕЛЕНО» и зависимость от `eventType` (ADR-005 суперседируется).
- Минусы: требует, чтобы процесс задавал `taskStatus` (иначе — fallback); process-уровневое
  событие (`PROCESS_COMPLETED`) имеет `taskDefinitionKey=null` → строгая формула даёт `! null`
  (см. риски и Q-ARCH-04).

### C) Состояние из имени/текста BPMN-узла без processVariable
- Плюсы: не требует переменной процесса.
- Минусы: узел не всегда отражает статус задачи; конфликтует с DEC-012 («источник — processVariable
  taskStatus»). Отклонён.

## Решение

**Вариант B.** Источник состояния задачи — **`data.taskStatus`** (processVariable `taskStatus`),
публикуемая process-engine в событии. Если `taskStatus` не задан/пуст → состояние =
**`"! " + taskDefinitionKey`**. Постоянное **«НЕ ОПРЕДЕЛЕНО»** как значение снимается.

- `process-engine/event/TaskEventPayload` — добавить компонент `String taskStatus` (nullable,
  после `businessKey`); заполнить в `TaskEventPublishingListener` (node: `(String)
  execution.getVariable("taskStatus")`), `TaskEventPublishingTaskListener` (task: `(String)
  delegateTask.getVariable("taskStatus")`) и `ProcessCompletionListener` (process-level,
  как правило `null`).
- `process-model/event/TaskEventPayload` — зеркальное поле `taskStatus`.
- `process-model/service/TaskEventService.applyProcessEvent` — `stateText = (taskStatus не
  пуст) ? taskStatus : "! " + taskDefinitionKey`; **удаляется** `undefinedState`;
  `eventStateMapping` **не используется как первичный источник** (рекомендация — удалить,
  см. ADR-009 «последствия» и Q-ARCH-05).
- `process-model/service/TaskService.associateProcess` — **убирается** append записи
  «НЕ ОПРЕДЕЛЕНО» (значение снято); остаются установка `processInstanceId`/`processKey`
  и guard 409 (AC-08).
- `process-model/TaskProperties` — **удаляется** `task.undefinedState` (default «НЕ ОПРЕДЕЛЕНО»);
  `task.eventStateMapping` **удаляется полностью** (DEC-015).

## Дополнения финала ревизии 3 (DEC-013/014/015)

### DEC-013 — человекочитаемый live-статус: задать `taskStatus` в `sample-process.bpmn`
- **Контекст:** DEC-012 вводит источником состояния `data.taskStatus`, но в `sample-process.bpmn`
  переменная не задавалась → демо-статус шёл по fallback `! <key>`.
- **Решение:** задать **processVariable `taskStatus`** в `bpmn/sample-process.bpmn`
  (шаг **`scriptTask` `setTaskStatus`** — например **«На согласовании»**), выполняемый **до**
  публикующих слушателей, чтобы `data.taskStatus` был непустым и человекочитаемым. По
  **DEC-016** публикующим шагом является автоматически завершающийся `serviceTask`
  `sampleTask` (не userTask) — задача `taskStatus` теперь ставится перед ним (ADR-010).
  Fallback `! <key>` остаётся только для процессов/переменных, где `taskStatus` не задан.
  Правка BPMN — **в scope** ревизии 3.
- **Последствие:** в демо состояние по всем событиям = «На согласовании» (не `! sampleTask`).

### DEC-014 — `PROCESS_COMPLETED` при пустых `taskStatus` и `taskDefinitionKey`
- **Контекст:** process-уровневое событие `PROCESS_COMPLETED` имеет `taskDefinitionKey=null`;
  строгий fallback давал `! null`.
- **Решение:** при пустых `taskStatus` **и** `taskDefinitionKey` → состояние **«ЗАВЕРШЕНО»**
  (не `! null`, не сохранять предыдущее). Терминальная метка-предохранитель; в демо (DEC-013)
  `taskStatus` сохранён до конца, поэтому финальное состояние = «На согласовании».

### DEC-015 — удаление устаревшей конфигурации
- **Решение:** удалить `process-model.task.undefined-state` и `process-model.task.event-state-mapping`
  (ADR-005). Источник состояния — `data.taskStatus`, fallback `! <key>`, `PROCESS_COMPLETED` →
  «ЗАВЕРШЕНО». `eventStateMapping` больше не первичный источник (суперседирован полностью).

## Последствия

### Положительные
- Состояние задачи **всегда отражает `taskStatus` процесса** (DEC-012); уходит «залипание» на
  «НЕ ОПРЕДЕЛЕНО» (первопричина замечания пользователя).
- Fallback `! <taskDefinitionKey>` даёт информативный статус при непустой переменной процесса.
- Логика `launchable`/корреляция/дедупликация/«процесс» в UI (AC-08/AC-10) **сохраняются**
  неизменными (ревизия 3 их не затрагивает).
- Не требуется миграций (состояние — открытая строка; смена происхождения значения).
- Обратная совместимость контракта событий: новое nullable-поле `taskStatus` (NFR-05).

### Отрицательные / ограничения
- **Источник `taskStatus` — переменная процесса**: если процесс её не задаёт, состояние идёт
  по fallback (`! <key>`); в `sample-process.bpmn` переменная не устанавливается → в демо статус
  не «смысловой» (риск, см. §14; Q-ARCH-04).
- **`PROCESS_COMPLETED` имеет `taskDefinitionKey=null`** → строгая формула fallback даёт
  `"! null"`; требуется уточнение (Q-ARCH-04) либо отдельный обработчик.
- **`eventStateMapping`/`undefinedState` удаляются из конфигурации** — судьба ключей требует
  решения (Q-ARCH-05); при обращении к удалённому ключу возможен сбой конфигурации.
- AC-09 переопределяется (переходное «НЕ ОПРЕДЕЛЕНО» → состояние из `taskStatus`/fallback).

## Затрагиваемые компоненты

- `process-engine`: `event/TaskEventPayload` (+`taskStatus`), `listener/TaskEventPublishingListener`,
  `listener/TaskEventPublishingTaskListener`, `listener/ProcessCompletionListener`,
  `bpmn/sample-process.bpmn` (+`taskStatus` через `scriptTask` `setTaskStatus`, DEC-013;
  `userTask` → `serviceTask` `sampleTask` по DEC-016 — см. ADR-010).
- `process-model`: `event/TaskEventPayload` (+`taskStatus`), `service/TaskEventService`,
  `service/TaskService.associateProcess`, `kafka/TaskEventConsumer`, `TaskProperties`.
- `process-gateway`, `process-ui/frontend`: **без изменений**.

## Альтернативы, отклонённые явно

- Вариант A (статус-кво, `eventType` + «НЕ ОПРЕДЕЛЕНО») — первопричина замечания пользователя.
- Вариант C (без processVariable) — конфликтует с DEC-012.
