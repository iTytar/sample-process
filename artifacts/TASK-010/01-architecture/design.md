# Design: TASK-010 — имя шага в событии движка (node-level) как значение состояния

- Задача: **TASK-010** (изолирована от TASK-009, DEC-001)
- Шаг: 01-architecture, **round-03** (ревизия дизайна — DESIGN_REVISION под **DEC-015**)
- Роль: architect
- Основание: `00-intake/requirements.md` (FR-01..05, NFR-01..05, AC-01..05), `00-intake/decisions.md` (DEC-001..015, особенно **DEC-015**), `01-architecture/adr/ADR-013`, `01-architecture/adr/ADR-014`
- Статус: ревизия под **DEC-015** (полное удаление `taskStatus`, состояние — имя шага `taskName`; удаление demo-делегата `SetTaskStatusDelegate`). Вердикт `READY_FOR_DEVELOPMENT`; **Q-ARCH-02 закрыт** (DEC-011 — task-семантика). Отмечено в §11/§12.

> **Ревизия round-03 (DEC-015).** Настоящая ревизия **удаляет `taskStatus`** из
> контракта события, логики состояния и логов; состояние задачи определяется **именем
> шага (`taskName`)**. Демо-делегат `SetTaskStatusDelegate` («На согласовании») и узел
> `setTaskStatus` из `sample-process.bpmn` **удаляются**. Формула состояния — вариант B
> **без `taskStatus`** (ADR-014). Прежние разделы §3.4/§3.5 (вариант B с `taskStatus`)
> и §11 (риски с `taskStatus`) заменены на актуальные.

---

## 1. Контекст и цели

Сейчас движок публикует CloudEvents-событие узла, но данные (`TaskEventPayload`) несут
только `taskDefinitionKey` (id узла), `taskStatus`, `businessKey` и т.д. — **имени узла**
(`name` из `<bpmn:* name="...">`) в событии нет. `process-model` (`TaskEventService.
stateTextFor`) формирует текст состояния из `taskStatus`, при пустом — fallback
`"! " + taskDefinitionKey`.

**Цель:** добавить в событие движка **node-level** (`STARTED`/`COMPLETED`) имя BPMN-узла и
использовать его в `process-model` как **текст состояния** задачи (`TaskState.state`)
**вместо** прежней логики `stateTextFor` (DEC-004). Это даёт отображение осмысленного
имени шага («Шаг 1» / «Sample auto task (demo)») в истории задачи вместо технического
`taskDefinitionKey`. **Ревизия round-03 (DEC-015):** `taskStatus` **полностью удаляется**
— источник состояния — только `taskName`; технический `taskStatus` (processVariable
«На согласовании» от demo-делегата) и сам делегат/узел убираются (ADR-014).

## 2. Границы решения

**В scope:**

- `process-engine`: контракт события `TaskEventPayload` (поле `taskName`; **`taskStatus`
  удаляется** — ADR-014), заполнение в `TaskEventPublishingListener` (node-level),
  корректная сериализация в CloudEvent → Kafka. **Глобальная публикация** node-level
  `STARTED`/`COMPLETED` для всех task-подобных activity-узлов через `BpmnParseListener`
  (DEC-010, ADR-013) + вычистка ручных node-listener'ов из BPMN.
- `process-model`: зеркальный `TaskEventPayload` (`taskName`; `taskStatus` удаляется),
  извлечение `taskName` в `TaskEventConsumer`, использование как текста состояния в
  `TaskEventService` (`TaskState.state`), обратная совместимость.
- **Удаление demo-делегата и узла (DEC-015):** `SetTaskStatusDelegate` +
  `serviceTask setTaskStatus` из `sample-process.bpmn` (см. §3.8).

**Вне scope:**

- `TASK_CREATED`/`TASK_COMPLETED` и `PROCESS_COMPLETED` — имя шага **не несут**
  (DEC-003): `taskName = null`.
- UI (`process-ui/**`) **не затрагивается** (NFR-05).
- Поведение REST-контроллеров TASK-009 не меняется.
- Механизм публикации/потребления, корреляция, дедупликация — без изменений.
- Моделлер-свойства (properties-панель) — вне scope.

## 3. Решение

### 3.1 Граничные условия (из intake)

| DEC | Суть |
|---|---|
| DEC-002 | В событие — **и `name`, и `id`**; если `name` пуст/null → в поле имени подставляется `taskDefinitionKey`. |
| DEC-003 | Имя шага несут **только** node-level `STARTED`/`COMPLETED`; `TASK_*`/`PROCESS_COMPLETED` — нет. |
| DEC-004 | `process-model` использует имя шага **вместо `state`** (`TaskState.state`). |
| DEC-005 | Имя поля в событии — **`taskName`** (String); в CloudEvent `data` — дополнительное поле. |
| DEC-006 | **Вариант B**: имя шага используется в `state` **только для node-level `STARTED`**; для node-level `COMPLETED` сохраняется «НЕ ОПРЕДЕЛЕНО» (DEC-020 не нарушается). Имя шага в событии для `COMPLETED` остаётся, но в `state` не подставляется. |

### 3.2 Имя поля

Контрактное имя — **`taskName`** (DEC-005), зеркально `taskDefinitionKey`. Тип `String`.
Для node-level `STARTED`/`COMPLETED` — непустое (имя или, при пустом/null, fallback на
`taskDefinitionKey`); для task-level и process-level — `null`.

### 3.3 Как добыть имя узла в движке

В `TaskEventPublishingListener.notify(DelegateExecution execution)` (node-level start/end)
есть два пути:

- **`execution.getCurrentActivityName()`** — возвращает `name` атрибута текущего
  BPMN-элемента (того узла, для которого срабатывает listener). Это основной и
  предпочтительный источник (простой, без обращения к модели).
- `execution.getBpmnModelElementInstance().getName()` — альтернатива через модель;
  не требуется, если `getCurrentActivityName()` даёт значение.

**Логика заполнения (DEC-002):**

```java
String activityName = execution.getCurrentActivityName();
String taskName = (activityName == null || activityName.isBlank())
        ? execution.getCurrentActivityId()   // fallback: id узла == taskDefinitionKey
        : activityName;
```

- На `start` и `end` узла текущий activity — сам узел, поэтому `getCurrentActivityName()`
  корректно возвращает имя узла на обоих node-level событиях.
- Если по какой-то причине имя недоступно (null/пусто) — в поле имени кладём
  `taskDefinitionKey` (`getCurrentActivityId()`, == `taskDefinitionKey`). Это поведение
  делегат уже обеспечивает через совпадение источника: `getCurrentActivityName()`
  берётся из того же элемента, что `getCurrentActivityId()`.

> **Риск надёжности:** `getCurrentActivityName()` на `end`-событии узла может вернуть
> имя узла, а не предыдущего. Это ожидаемое поведение (имя завершаемого узла) и
> согласуется с целью — в истории отображается имя шага, который завершился.
> Дополнительная страховка — fallback на `taskDefinitionKey` (DEC-002), исключает
> пустое имя. При выявлении в ходе реализации аномалий (когда имя на `end` не
> достоверно) — отдельный вопрос менеджеру, но дизайн исходит из надёжности
> `getCurrentActivityName()`.

### 3.4 process-model: имя шага вместо `state`

#### 3.4.1 Тексты состояния (формула DEC-015, вариант B **без `taskStatus`**)

**FR-04/DEC-004 — «имя шага вместо `state`»** применяется для node-level `STARTED`.
Для node-level `COMPLETED` сохраняется «НЕ ОПРЕДЕЛЕНО». **`taskStatus` полностью удалён**
(DEC-015, ADR-014). Приоритет (ревизия round-03):

```
Новая логика stateTextFor(eventType, taskDefinitionKey, taskName):
1. eventType == STARTED (node-level) И taskName непуст
     → state = taskName                          // DEC-004/FR-04: имя шага (вместо taskStatus)
2. eventType == PROCESS_COMPLETED
     → state = «ЗАВЕРШЕНО»                       // DEC-019/020 — без изменений
3. eventType == COMPLETED (node-level)
     → state = «НЕ ОПРЕДЕЛЕНО»                    // DEC-020 сохраняется (вариант B):
       //  имя шага НЕ подставляется, даже если taskName непуст.
       //  Для старых событий без taskName — тоже «НЕ ОПРЕДЕЛЕНО» (обратная совместимость).
4. остальные (STARTED без имени / TASK_CREATED / TASK_COMPLETED)
     → state = "! " + taskDefinitionKey          // DEC-020-a; источника taskStatus больше нет
```

Пояснение по каждому типу:

- **`STARTED` (node-level)**: при непустом `taskName` → имя шага. При пустом/`null`
  `taskName` (старое событие / fallback) → `"! " + taskDefinitionKey`.
  **Это единственное место применения имени шага в `state`.**
- **`COMPLETED` (node-level)**: всегда «НЕ ОПРЕДЕЛЕНО» (DEC-020, сохраняется по
  варианту B). Имя шага в событии для `COMPLETED` остаётся (в `data`), но в `state`
  **не подставляется**.
- **`PROCESS_COMPLETED`**: «ЗАВЕРШЕНО», **без изменений** (не node-level, имя не несёт,
  DEC-003).
- **`TASK_CREATED`/`TASK_COMPLETED`**: `"! " + taskDefinitionKey` (DEC-015, ADR-014).
  **Изменение относительно прежнего:** раньше текст был `taskStatus`; теперь источника
  `taskStatus` нет → fallback `! key`. Ожидаемое следствие DEC-015.

> **Примечание (обратная совместимость):** `taskName` извлекается из события **всегда**,
> но в `state` используется **только** при `STARTED` и непустом `taskName`. Для
> `COMPLETED` имя шага игнорируется в состоянии — прежние IT TASK-008, ожидающие
> «НЕ ОПРЕДЕЛЕНО» для `COMPLETED`, не ломаются.

Итог (демо-цепочка после удаления `setTaskStatus`, `STARTED → COMPLETED →
PROCESS_COMPLETED`): `«Sample auto task (demo)» → «НЕ ОПРЕДЕЛЕНО» → «ЗАВЕРШЕНО»`.

#### 3.4.2 Сигнатура `TaskEventService.applyProcessEvent`

**`taskStatus` удалён из сигнатуры** (DEC-015, ADR-014). Канонический метод принимает
`taskName`; для обратной совместимости (существующие unit/IT) сохраняется
делегирующий overload без `taskName`:

```java
// обратно-совместимый — без taskName, taskName = null (существующие unit/IT)
public TaskState applyProcessEvent(UUID taskId, String eventType, String eventId,
        String processInstanceId, String taskDefinitionKey) {
    return applyProcessEvent(taskId, eventType, eventId, processInstanceId,
            taskDefinitionKey, null);
}

// новый канонический
public TaskState applyProcessEvent(UUID taskId, String eventType, String eventId,
        String processInstanceId, String taskDefinitionKey, String taskName) { ... }
```

`stateTextFor` — приватный, принимает `taskName` и реализует приоритеты из §3.4.1.
`truncateState` (лимит 100) — сохраняется.

### 3.5 Контракт события / CloudEvent data

**`TaskEventPayload` (process-engine)** — поле `taskName`; **`taskStatus` удалён**
(ревизия round-03, DEC-015/ADR-014). Канонический рекорд (7 полей):

```java
public record TaskEventPayload(
        String processInstanceId,
        String taskId,
        String taskDefinitionKey,
        TaskEvent eventType,
        Instant timestamp,
        String businessKey,
        String taskName) {

    // обратно-совместимый конструктор (6 аргументов, taskName = null) —
    // сохраняет компиляцию существующих вызовов/тестов (DEC-005, NFR-03)
    public TaskEventPayload(String processInstanceId, String taskId,
            String taskDefinitionKey, TaskEvent eventType, Instant timestamp,
            String businessKey) {
        this(processInstanceId, taskId, taskDefinitionKey, eventType, timestamp,
                businessKey, null);
    }
}
```

**`TaskEventPayload` (process-model, зеркало)** — `taskName` (String, после
`businessKey`); **`taskStatus` удалён**. Обратно-совместимые конструкторы: 6-аргументный
(без `taskName`, `taskName = null`). Прежний конструктор, принимавший `taskStatus`,
**удаляется**. Поле `taskName` опционально при чтении: старые события без `taskName`
десериализуются как `null` (Jackson 3 `tools.jackson`, поле-рекорд — отсутствие ключа
в JSON → `null`), потребитель обрабатывает `null`/blank как «имя не задано» → fallback.
**Старые события с `taskStatus` читаются корректно:** неизвестный ключ `taskStatus`
игнорируется (Jackson, `FAIL_ON_UNKNOWN_PROPERTIES=false` по умолчанию в Spring Boot) —
read-compat сохраняется (ADR-014 §«Обратная совместимость»).

**`CloudEvent`** — без изменений структуры; `data` — `TaskEventPayload`. Удаление поля
`taskStatus` — **breaking-change** для записи новых событий (контракт не несёт
`taskStatus`); чтение старых событий совместимо (см. §11, риск №1; ADR-014).

**Наполнение по уровням:**

| Событие | Уровень | `taskName` | `taskStatus` |
|---|---|---|---|
| `STARTED` | node | имя узла (`getCurrentActivityName()`) / fallback `taskDefinitionKey` | — (удалён) |
| `COMPLETED` | node | имя узла / fallback `taskDefinitionKey` | — (удалён) |
| `TASK_CREATED` | task | `null` (DEC-003) | — (удалён) |
| `TASK_COMPLETED` | task | `null` (DEC-003) | — (удалён) |
| `PROCESS_COMPLETED` | process | `null` (DEC-003) | — (удалён) |

### 3.6 Поток данных

**process-engine:**
`TaskEventPublishingListener.notify` → вычислить `taskName` (§3.3) → `new TaskEventPayload(..., taskName)`
(без `taskStatus`) → `publisher.publish(event, payload)` → `CloudEvent.of(...)` → JSON в Kafka.
Слушатели больше **не читают** `processVariable "taskStatus"` (DEC-015).

**process-model:**
`TaskEventConsumer.onEvent` → `objectMapper.readValue(payload, CloudEvent.class)` →
`event.data().taskName()` (nullable) → `taskEventService.applyProcessEvent(taskId,
eventType, eventId, processInstanceId, taskDefinitionKey, taskName)` (без `taskStatus`).

### 3.7 Глобальная публикация node-level событий для всех activity-узлов (DEC-009/DEC-010, ADR-013)

**Проблема.** Node-level события (`STARTED`/`COMPLETED`) публикуются только на узле
`sampleTask`, т.к. `camunda:executionListener` с `${taskEventPublishingListener}`
проставлен вручную в `sample-process.bpmn` только на этом узле. Добавленные моделлером
узлы (userTask «Шаг 3» и др.) такого слушателя не имеют → `STARTED`/`COMPLETED` с
именем шага для них не приходит (симптом «процесс остановился после шага 1»/«должен
прийти STARTED с именем шаг 3», DEC-009). Требование (DEC-010): node-события должны
публиковаться **для всех узлов глобально** без ручного проставления в BPMN.

**Механизм (ADR-013) — `BpmnParseListener`.** Новый класс
`GlobalActivityNodeEventPublishingBpmnParseListener extends AbstractBpmnParseListener`
(`@Component`), которому инжектится существующий бин `TaskEventPublishingListener`.
В каждом переопределённом методе (`parseUserTask`/`parseServiceTask`/`parseScriptTask`/
`parseManualTask`/`parseBusinessRuleTask`/`parseReceiveTask`/`parseSendTask`/`parseTask`/
`parseCallActivity`/`parseSubProcess`/`parseTransaction`) вызывается общий helper:

```java
private void addNodeExecutionListeners(ActivityImpl activity) {
    activity.addExecutionListener(ExecutionListener.EVENTNAME_START, taskEventPublishingListener);
    activity.addExecutionListener(ExecutionListener.EVENTNAME_END,   taskEventPublishingListener);
}
```

> Почему несколько override-методов, а не один: у `AbstractBpmnParseListener` нет
> единого `parseActivity` — только per-тип методы (подтверждено по исходнику 7.24.0).
> Все переопределения диджергейтят в один helper, поэтому расширение на новый тип —
> одна строка.

**Регистрация на standalone-конфиге** — в
`ProcessEngineConfig.springProcessEngineConfiguration(...)`:
`cfg.setCustomPreBPMNParseListeners(List.of(globalNodeEventBpmnParseListener))`;
`pre`-путь соответствует официальному примеру Camunda (добавление execution listener в
`parse*` работает в pre); `ProcessEnginePlugin.preInit` — идиоматичная альтернатива,
при ручной сборке конфига прямая регистрация проще. Отдельная
`processEnginePlugins`-настройка (`camunda.bpm.*`) при standalone-ядре **не читается**
(DEC/Q-DEV-03) — поэтому регистрируем в Java-конфиге.

**Охват узлов.** Включаются **task-подобные activity-узлы** (жизненный цикл входа/выхода,
для которых осмыслен node-level `STARTED`/`COMPLETED`): userTask, serviceTask, scriptTask,
manualTask, businessRuleTask, receiveTask, sendTask, task, callActivity, subProcess,
transaction. **Не включаются** `startEvent`/`endEvent`/`gateway`/`sequenceFlow`/
`boundaryEvent`/`intermediate*Event` — структурные элементы без task-семантики
(литеральное «без исключения» уточняется до «все activity-узлы с task-семантикой» —
**Q-ARCH-02**).

**taskName.** Не меняется: `TaskEventPublishingListener.notify` по-прежнему вычисляет
`taskName = getCurrentActivityName()` с fallback на `taskDefinitionKey` (DEC-002,
ADR-011). Parse-listener лишь гарантирует вызов слушателя на каждом узле.

**Дублирование (критично).** Глобальный parse-listener добавит node-listener и на
`sampleTask`; если оставить ручной `camunda:executionListener` — узел публикует
**дважды**. Поэтому при переходе на глобальный механизм **вычистить ручные
node-listener'ы** (`start`/`end`) из `sampleTask` в `sample-process.bpmn`; остаётся
только процесс-уровневый `processCompletionListener` на `<process>` (не `ActivityImpl`,
не дублируется). Защитная страховка в helper — проверять
`activity.getExecutionListeners(EVENTNAME_START)`, чтобы не добавлять повторно, если
ручной node-listener уже есть (защита при переносе старых BPMN).

**Не-регресс.** Механизм затрагивает только node-уровень: task-level
(`TASK_CREATED`/`TASK_COMPLETED`) и process-level (`PROCESS_COMPLETED`) регистрируются
по-прежнему и не дублируются. Корреляция (pi + taskDefinitionKey), дедупликация, `taskName`
(уровни, DEC-003/ADR-011) — без изменений. Проверка — `./mvnw -B verify` (NFR-01).

Новое: node-события теперь публикуются и для любых сервис-узлов глобально, которые
раньше их не генерировали — контракт события тот же, потребитель обрабатывает без
изменений (обратная совместимость, NFR-03).

### 3.8 Удаление `taskStatus`: demo-делегат и узел `setTaskStatus` (ревизия round-03, DEC-015/ADR-014)

**Решения:**

- **Удалить `SetTaskStatusDelegate`** (``process-engine/.../delegate/SetTaskStatusDelegate.java``)
  и его unit-тест `SetTaskStatusDelegateTest`. Делегат задавал processVariable
  `taskStatus = "На согласовании"` — источник состояния, который больше не используется
  (состояние — `taskName`, DEC-015). Оставшийся бин без ссылки — мёртвый код.
- **Удалить узел `serviceTask setTaskStatus`** из `sample-process.bpmn` и пере-связать
  потоковые переходы: было `startEvent → setTaskStatus → sampleTask → endEvent`; стало
  `startEvent → sampleTask → endEvent` (потоки `flow1`/`flow2` пере-связываются,
  `setTaskStatus` и его `<sequenceFlow>` удаляются). Узел существовал **только** для
  установки `taskStatus`; после удаления делегата он ссылался бы на отсутствующий бин
  `${setTaskStatusDelegate}` → деплой упал бы.
- **Сохранить** `sampleTask` (`SampleAutoCompleteDelegate`, авто-завершение), процесс-
  уровневый `processCompletionListener`, `startEvent`/`endEvent`. Демо-цепочка
  упрощается до одного автоматически завершающегося сервисного шага.
- **`SampleAutoCompleteDelegate`** — обновить javadoc (убрать ссылки на
  `SetTaskStatusDelegate`/`taskStatus`); исполнение no-op не меняется.

**Последствия для демо-цепочки:** раньше было 2 узла (`setTaskStatus`, `sampleTask`);
теперь 1 узел. Отпадает `STARTED(setTaskStatus)` с `taskName=null` (имя было бы
«Set task status (demo)»), а `STARTED(setTaskStatus)` с `taskStatus=null` — больше не
существует. Итоговая последовательность событий демо-процесса:
`STARTED(sampleTask) → COMPLETED(sampleTask) → PROCESS_COMPLETED`.

**Проверка:** IT (`ProcessStartWithTaskIdIT`, `ProcessLifecycleEventsIT`) обновляются —
ожидают 3 события (`STARTED`/`COMPLETED`/`PROCESS_COMPLETED`) без `setTaskStatus` и без
`taskStatus`; `TaskEventConsumerIT` — состояние по новой формуле (ADR-014).

## 4. Модель данных и транзакции

- **БД**: без изменений схемы. Поле `taskName` → только в тексте `TaskState.state`
  (колонка `state`, `length=100`). Имя шага BPMN должно укладываться в 100 символов.
- **Транзакции**: `applyProcessEvent` остаётся `@Transactional`; добавление `taskName` —
  чистая логика вычисления текста состояния, транзакционные границы не меняются.
- Дедупликация по `(task_id, source_event_id)` и `seq = max+1` — без изменений.

## 5. API-контракт (Kafka / data)

Изменения контракта (ревизия round-03, DEC-015/ADR-014): добавлено поле `data.taskName`
(String) и **удалено** поле `data.taskStatus`. Пример `data` для node-level `STARTED`:

```json
{
  "processInstanceId": "42",
  "taskId": null,
  "taskDefinitionKey": "sampleTask",
  "eventType": "STARTED",
  "timestamp": "2026-12-06T00:00:00Z",
  "businessKey": "11111111-1111-1111-1111-111111111111",
  "taskName": "Sample auto task (demo)"
}
```

Для `TASK_*`/`PROCESS_COMPLETED` — `"taskName": null`. Поля `taskStatus` в `data` новых
событий **нет**; старые события, пришедшие с `taskStatus`, читаются (ключ игнорируется
Jackson), но `taskStatus` в модели/логах не используется (read-compat, §11 риск №1).

## 6. Безопасность / разграничение доступа

Изменений нет. Поле `taskName` — содержимое имени BPMN-узла, не является секретом.
Логирование — без PII (NFR-04).

## 7. Конфигурация и секреты

Изменений нет. Новых свойств, переменных окружения, секретов — не добавляется. Никаких
новых зависимостей (NFR-02): используется уже имеющийся `getCurrentActivityName()` из
Camunda API.

## 8. Наблюдаемость

- **DEBUG-лог приёма события** в `TaskEventConsumer`: `taskName` в лог-строке наряду с
  `taskDefinitionKey` (без PII, NFR-04); **`taskStatus` из лога удалён** (DEC-015).
- **INFO-лог применения события** (`TaskEventConsumer`): `taskName`,
  `taskDefinitionKey`, `seq` — **без `taskStatus`** (DEC-015).
- **DEBUG-лог применения события** в `TaskEventService`: включить `taskName` и
  `state='old'→'new'`; **без `taskStatus`**.
- **INFO-логи движка** (`TaskEventPublishingListener`/`ProcessCompletionListener`/
  `TaskEventPublishingTaskListener`): убрать `status={}` (`taskStatus`) — логировать
  только `key`/`name`/идентификаторы (без PII, NFR-04).
- Поведение метрик/health — без изменений.

## 9. Нефункциональные требования

| NFR | Как достигается |
|---|---|
| NFR-01 `./mvnw -B verify` BUILD SUCCESS | Изменения локальны и обратно-совместимы; unit + IT зелёные |
| NFR-02 Без новых зависимостей; зоны process-engine + process-model | Только уже доступные API Camunda/Jackson; без правок `pom.xml` |
| NFR-03 Обратная совместимость Kafka | `data.taskName` — добавление поля (обратно совместимо); **`taskStatus` удаляется** — read-compat сохранён (неизвестный ключ игнорируется Jackson), produce — осознанный breaking-change (DEC-015, ADR-014, §11 риск №1) |
| NFR-04 Секреты/PII | `taskName` — имя BPMN-узла; логи без PII и без `taskStatus` |
| NFR-05 Зоны записи | process-engine (событие/слушатель/DTO + удаление делегата/узла), process-model (потребитель/сервис состояния); UI не трогаем |

## 10. Покрытие требований

| Требование | Решение | Способ проверки (AC) |
|---|---|---|
| FR-01 `TaskEventPayload` + поле имени узла, заполнение из BPMN `name`, fallback `taskDefinitionKey` | §3.2, §3.3 | AC-01 (unit тест заполнения) |
| FR-02 только node-level, для TASK_*/PROCESS_COMPLETED null | §3.5 (таблица) | AC-02 (IT: для TASK_*/PROCESS_COMPLETED `taskName` null) |
| FR-03 CloudEvent data переносит поле, обратно-совместимо | §3.5 | AC-05, AC-04 |
| FR-04 process-model использует имя шага вместо `state` | §3.4 | AC-03 (unit/IT: `TaskState.state` == имя шага) |
| FR-05 существующие поля сохраняются | §3.2/§3.5 | AC-05 |
| **DEC-010** node-level `STARTED`/`COMPLETED` публикуются для всех activity-узлов глобально, без ручного `camunda:executionListener` в BPMN | §3.7, ADR-013 | IT/unit: деплой BPMN с userTask (без ручного слушателя) → приходит `STARTED`/`COMPLETED` с `taskName`; `sampleTask` не дублируется; task/process-уровень не затронут (AC-01..05) |
| **DEC-015** `taskStatus` удалён из контракта события/логики состояния/логов; состояние — имя шага (`taskName`); удалён demo-делегат `SetTaskStatusDelegate` | §3.4/§3.5/§3.8, ADR-014 | IT/unit: в `data` нет `taskStatus`; `stateTextFor` — формула ADR-014 (STARTED+имя→`taskName`; COMPLETED→«НЕ ОПРЕДЕЛЕНО»; PROCESS_COMPLETED→«ЗАВЕРШЕНО»; прочие→`! key`); делегат/узел `setTaskStatus` отсутствуют; демо-цепочка — 3 события |

## 11. Риски и снижение

1. **Breaking-change Kafka: удаление `data.taskStatus`** (DEC-015, ADR-014). новые
   события не несут `taskStatus`; внешний потребитель, полагавшийся на `taskStatus`,
   сломается (получит отсутствие/`null`). **Снижение:** в рамках репо все производители/
   потребители (`process-engine` → `process-model`) обновляются в одном раунде; внешних
   задокументированных потребителей `task-events`-топика нет (см. Q-ARCH-03). NFR-03
   (аддитивная совместимость) не распространяется на удаление — это осознанное изменение.
2. **Read-compat старых событий** (пришли с `taskStatus`): поле отсутствует в рекорде →
   Jackson игнорирует неизвестный ключ (`FAIL_ON_UNKNOWN_PROPERTIES=false` по умолчанию
   Spring Boot). **Снижение:** проверяется IT «старое событие с `taskStatus` парсится,
   `taskStatus` не читается».
3. **Изменение состояния `TASK_CREATED`/`TASK_COMPLETED`:** теперь `"! " + taskDefinitionKey`
   вместо `taskStatus`. **Снижение:** согласовано DEC-015; `! key` — корректный fallback
   при отсутствии источника статуса.
4. **Изменение смысла `state` для node-level `STARTED`** (имя шага вместо прежнего
   источника): согласовано DEC-006/вариант B; `COMPLETED` остаётся «НЕ ОПРЕДЕЛЕНО».
5. **Надёжность `getCurrentActivityName()` на node-level end:** потенциально иное имя.
   **Снижение:** fallback на `taskDefinitionKey`; проверка в IT движка.
6. **Глобальное изменение поведения** (все activity-узлы публикуют node-события):
   осознанное решение DEC-010; контракт события не меняется сверх удаления `taskStatus`,
   потребитель обратно совместим.
7. **Дублирование с ручным `camunda:executionListener`**: вычистка ручных node-listener'ов
   из `sample-process.bpmn` + защитная проверка в helper parse-listener (ADR-013) —
   уже закрыт фиксом round-04.

## 12. Открытые вопросы

**Открыт (не блокирует): Q-ARCH-03** (ревизия round-03, DEC-015) — удаление `data.taskStatus`
из Kafka-контракта является **breaking-change** для записи новых событий. Запросить у
менеджера/пользователя подтверждение, что внешних потребителей `task-events`-топика,
зависящих от `taskStatus`, нет (иначе — их потребуется согласовать/обновить). Дизайн и
ADR-014 построены под удаление (DEC-015); при наличии внешнего потребителя — вернуться
к ADR-014 (вариант B: оставить поле `null`). Не блокирует проектирование/реализацию.

**Закрыт: Q-ARCH-01** (node-level `COMPLETED` — имя шага или «НЕ ОПРЕДЕЛЕНО») —
решением менеджера **DEC-006 — вариант B**: имя шага только для `STARTED`; `COMPLETED`
остаётся «НЕ ОПРЕДЕЛЕНО». Подтверждено в ADR-014.

**Закрыт: Q-ARCH-02** (охват «всех узлов» глобальной публикации) — решением менеджера
**DEC-011**: только task-семантические activity-узлы.
