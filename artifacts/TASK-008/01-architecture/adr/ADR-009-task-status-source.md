# ADR-009: Источник состояния задачи — `data.taskStatus` (processVariable `taskStatus`); снятие постоянного «НЕ ОПРЕДЕЛЕНО»

- Статус: **Accepted** (ревизия **5** — финал, DEC-012..DEC-015 + **DEC-019** + **DEC-020 +
  DEC-020-a**; демо-шаг `taskStatus` уточнён по DEC-016 — см. ADR-010; терминальное поведение
  пересмотрено по DEC-019; маппинг состояния — **явный по типу события** по DEC-020/DEC-020-a)
- Дата: 2026-12-06
- Роль: architect (TASK-008)
- Основание: DEC-012, DEC-013, DEC-014, DEC-015, **DEC-019**, **DEC-020**, **DEC-020-a**,
  FR-04, AC-04, AC-09; **уточнение демо-шага — DEC-016 (ADR-010)**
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

## Дополнение ревизии 4 (DEC-019): терминальное поведение пересмотрено

### DEC-019 — `PROCESS_COMPLETED` → «ЗАВЕРШЕНО» безусловно (по типу события, не по пустоте)
- **Контекст:** ревизия 3 (DEC-014) выводила «ЗАВЕРШЕНО» на `PROCESS_COMPLETED` **только при
  пустых** `taskStatus` **и** `taskDefinitionKey`; в демо переменная `taskStatus` задана
  (DEC-013) и сохраняется до конца, поэтому финальное состояние демо было **«На согласовании»**.
  По замечанию пользователя на сдаче round-07 демо-процесс должен **всегда** завершаться
  состоянием **«ЗАВЕРШЕНО»**, независимо от того, задал ли процесс `taskStatus`.
- **Решение (пересмотр терминального поведения):** при получении события **`PROCESS_COMPLETED`**
  состояние задачи **всегда «ЗАВЕРШЕНО»** — безусловно, **по типу события**, **независимо** от
  `data.taskStatus` и без применения фолбэка `! <taskDefinitionKey>`. Условие **больше не**
  привязано к пустоте `taskStatus`/`taskDefinitionKey` (в отличие от **DEC-014**, который
  суперседируется в части терминального события).
- **Промежуточные события (DEC-013 сохраняется):** для `STARTED`/`COMPLETED`/`TASK_*` источник
  состояния остаётся **`data.taskStatus`**; при пустом `taskStatus` — фолбэк
  **`"! " + taskDefinitionKey`**; (защитный «ЗАВЕРШЕНО» DEC-014 остаётся только как
  трудно достигаемый рубеж не-терминальных событий).
- **Итоговая формула состояния (ревизия 4):**
  ```
  stateText = (eventType == PROCESS_COMPLETED) ? "ЗАВЕРШЕНО"
            : (taskStatus не пуст)             ? taskStatus
            : (taskDefinitionKey не пуст)      ? "! " + taskDefinitionKey
            :                                    "ЗАВЕРШЕНО"   // DEC-014, защитный рубеж
  ```
- **Последствия:** финальное состояние демо = **«ЗАВЕРШЕНО»** (было «На согласовании» в ревизии 3);
  «На согласовании» остаётся на промежуточных событиях (`STARTED`/`COMPLETED`).
  ADR-010 (демо-цепочка `STARTED → COMPLETED → PROCESS_COMPLETED`) — **без изменений**.
- **Реализация:** `stateTextFor` (или эквивалент в `TaskEventService`) **принимает `eventType`**
  первым аргументом; `applyProcessEvent` принимает `eventType`, `taskStatus`, `taskDefinitionKey`.

## Дополнение ревизии 5 (DEC-020 + DEC-020-a): явный маппинг состояния по типу события

### DEC-020 — явный и простой маппинг по типу события (решение пользователя на согласовании rev4)
- **Контекст:** ревизия 4 (DEC-019) оставила для **не-терминальных** событий источник
  `data.taskStatus` (при пустом — `"! " + taskDefinitionKey`), т.е. вложенный фолбэк, а для
  `COMPLETED` — `taskStatus`/`! <key>`. Пользователь на согласовании rev4 потребовал **явной
  и простой** формулы состояния по типу события, кода без сложного вложенного фолбэка
  для `COMPLETED`.
- **Решение (пересмотр маппинга для промежуточных событий):** маппинг — **явный по типу события**:
  - **`PROCESS_COMPLETED`** → **«ЗАВЕРШЕНО»** (сохраняется безусловно, DEC-019, без изменений);
  - **`COMPLETED`** (и прочие не-терминальные `TASK_CREATED`/`TASK_COMPLETED`) → **«НЕ ОПРЕДЕЛЕНО»**
    — явное значение по типу события, **без** вложенного фолбэка `! <taskDefinitionKey>`;
  - **`STARTED`** → **`data.taskStatus`** (processVariable `taskStatus`); при непустом — он сам,
    при пустом/`null` — фолбэк **`"! " + taskDefinitionKey`** (см. DEC-020-a).
- **Суперседирует:** DEC-012/DEC-013/DEC-014 в части фолбэка `! <taskDefinitionKey>` для
  `COMPLETED`/не-терминальных `TASK_*` (для них теперь всегда «НЕ ОПРЕДЕЛЕНО»). Терминальное
  «ЗАВЕРШЕНО» (DEC-019) — **без изменений**.

### DEC-020-a — фолбэк для `STARTED` при неопределённом `taskStatus`
- **Контекст:** уточнение пользователя на вопрос «что будет, если для `STARTED` `data.taskStatus`
  не определён».
- **Решение:** для **`STARTED`** при неопределённом/пустом `data.taskStatus` фолбэк —
  **`"! " + taskDefinitionKey`** (информативный по ключу узла, напр. `! sampleTask`).
  Применяется **только для `STARTED`**; для `COMPLETED` — всегда «НЕ ОПРЕДЕЛЕНО», для
  `PROCESS_COMPLETED` — всегда «ЗАВЕРШЕНО».

### Итоговая формула состояния (ревизия 5, DEC-020 + DEC-020-a)
```
stateTextFor(eventType, taskStatus, taskDefinitionKey) =
    (eventType == PROCESS_COMPLETED)             → "ЗАВЕРШЕНО"    // DEC-019/020: всегда
  : (eventType == COMPLETED)                     → "НЕ ОПРЕДЕЛЕНО" // DEC-020: явное значение по типу события
  : /* STARTED (и TASK_CREATED/TASK_COMPLETED) */
      (taskStatus != null && !taskStatus.isBlank()) → taskStatus   // DEC-012: источник — processVariable taskStatus
                                                  : "! " + taskDefinitionKey  // DEC-020-a: фолбэк по ключу узла
```
- `taskDefinitionKey` используется **только** в ветке `STARTED` (фолбэк); для `COMPLETED` и
  `PROCESS_COMPLETED` — **не используется** для формирования состояния.
- **«НЕ ОПРЕДЕЛЕНО» возвращается** как **явное** значение маппинга для `COMPLETED` (и прочих
  не-терминальных `TASK_*`) — но **не** как залипший/синтетический статус: это сознательная
  метка по типу события (DEC-020). `undefinedState` по-прежнему удалён (DEC-015).

### Последствия ревизии 5
- Демо-статус (`taskStatus` = «На согласовании», DEC-013): `STARTED` → **«На согласовании»**;
  `COMPLETED` → **«НЕ ОПРЕДЕЛЕНО»**; `PROCESS_COMPLETED` → **«ЗАВЕРШЕНО»**. В ревизии 4 было
  «На согласовании» → «На согласовании» → «ЗАВЕРШЕНО»; изменение — по явному требованию простоты
  DEC-020.
- `taskDefinitionKey` **не используется** для состояния на `COMPLETED`; фолбэк `! <key>`
  остаётся только для `STARTED` (DEC-020-a).
- **Реализация:** `stateTextFor(String eventType, String taskStatus, String taskDefinitionKey)`;
  `applyProcessEvent(...)` — ветка по типу события (`PROCESS_COMPLETED` → «ЗАВЕРШЕНО»,
  `COMPLETED` → «НЕ ОПРЕДЕЛЕНО`, иначе `STARTED`-ветка). Задачи: T-23 (уточнение) + T-25.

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
- **Источник `taskStatus` — переменная процесса**: для не-терминальных событий, если процесс её
  не задаёт, состояние идёт по fallback (`! <key>`). В `sample-process.bpmn` переменная задана
  (DEC-013) → демо-статус «смысловой» (риск снят).
- **`PROCESS_COMPLETED` имеет `taskDefinitionKey=null`** — на терминальном событии состояние
  **всегда «ЗАВЕРШЕНО»** по типу события (DEC-019, ревизия 4); проблема `"! null"`/неопределённости
  **устранена**, условие больше не зависит от пустоты `taskStatus`/`taskDefinitionKey`.
- **`eventStateMapping`/`undefinedState` удаляются из конфигурации** (DEC-015) — при обращении к
  удалённому ключу возможен сбой конфигурации (локальный контур, приемлемо).
- AC-09 переопределяется (переходное «НЕ ОПРЕДЕЛЕНО» → состояние из `taskStatus`/fallback;
  терминальное — «ЗАВЕРШЕНО» всегда).

## Затрагиваемые компоненты

- `process-engine`: `event/TaskEventPayload` (+`taskStatus`), `listener/TaskEventPublishingListener`,
  `listener/TaskEventPublishingTaskListener`, `listener/ProcessCompletionListener`,
  `bpmn/sample-process.bpmn` (+`taskStatus` через `scriptTask` `setTaskStatus`, DEC-013;
  `userTask` → `serviceTask` `sampleTask` по DEC-016 — см. ADR-010).
- `process-model`: `event/TaskEventPayload` (+`taskStatus`), `service/TaskEventService`,
  `service/TaskService.associateProcess`, `kafka/TaskEventConsumer`, `TaskProperties`.
  **Ревизия 4 (DEC-019):** `service/TaskEventService` — `stateTextFor` **принимает `eventType`**
  (ветка по `eventType == PROCESS_COMPLETED` → «ЗАВЕРШЕНО» безусловно); процессор события
  (`applyProcessEvent`) — ветка по `eventType == PROCESS_COMPLETED`, плюс передача `taskStatus`
  и `taskDefinitionKey` для промежуточных.
  **Ревизия 5 (DEC-020 + DEC-020-a):** `service/TaskEventService.stateTextFor(String eventType,
  String taskStatus, String taskDefinitionKey)` — **явный маппинг по типу события**:
  `PROCESS_COMPLETED` → «ЗАВЕРШЕНО»; `COMPLETED` (и прочие не-терминальные `TASK_*`) →
  «НЕ ОПРЕДЕЛЕНО»; `STARTED` → `taskStatus` / при пустом `"! " + taskDefinitionKey`. Ветка
  `taskDefinitionKey` используется **только** в `STARTED`. `kafka/TaskEventConsumer` —
  чтение/передача `eventType`+`taskStatus`(+`taskDefinitionKey`) в `applyProcessEvent`.
- `process-gateway`, `process-ui/frontend`: **без изменений**.

## Альтернативы, отклонённые явно

- Вариант A (статус-кво, `eventType` + «НЕ ОПРЕДЕЛЕНО») — первопричина замечания пользователя.
- Вариант C (без processVariable) — конфликтует с DEC-012.
