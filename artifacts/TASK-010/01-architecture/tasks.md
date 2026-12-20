# Tasks: TASK-010 — имя шага в событии движка (node-level) как значение состояния

Декомпозиция для разработчика. Зоны: `process-engine` (событие/слушатель/DTO),
`process-model` (потребитель/сервис состояния). UI (`process-ui/**`) **не** затрагиваем
(NFR-05). `pom.xml` не правим (NFR-02).

> **Ревизия round-03 (DEC-015, ADR-014):** ниже добавлены задачи **T-17..T-26** на
> **полное удаление `taskStatus`** из контракта события, логики состояния, логов и
> удаление demo-делегата `SetTaskStatusDelegate` + узла `setTaskStatus`. Pre-движок
> (T-01..T-16) уже реализован в предыдущих раундах и сохраняется; новые задачи
> накладываются поверх.

Метки: `[eng]` — process-engine, `[mdl]` — process-model. Все задачи — зона разработчика
(`src/main/**`, `src/test/**` кроме `*IT.java`).

## Задачи

### T-01 [eng] — добавить поле `taskName` в `TaskEventPayload` движка
- Файл: `process-engine/src/main/java/net/tyt/process/engine/event/TaskEventPayload.java`
- Действие: добавить 8-й компонент рекорда `String taskName` (после `taskStatus`).
  Добавить обратно-совместимый 7-аргументный конструктор (`taskName = null`).
  Обновить javadoc: семантика по уровням (DEC-003/005, FR-01/02/05).
- Критерий готовности: рекорд компилируется; существующие 7-аргументные вызовы
  (слушатели, тесты) работают; поле сериализуется/десериализуется.
- Unit-тест: `TaskEventPayload` — 7-арг конструктор → `taskName == null`.

### T-02 [eng] — заполнить `taskName` в `TaskEventPublishingListener` (node-level)
- Файл: `process-engine/src/main/java/net/tyt/process/engine/listener/TaskEventPublishingListener.java`
- Действие: в `notify` вычислить `taskName = execution.getCurrentActivityName()`; если
  `null`/blank → `execution.getCurrentActivityId()` (DEC-002). Передать в конструктор
  `TaskEventPayload`. Для `TASK_*`/`PROCESS_COMPLETED` в других слушателях (`TASK_*`/
  `PROCESS_COMPLETED`) — `taskName = null` (они используют 7-арг конструктор, т.е. уже
  `null` — проверить и зафиксировать в javadoc).
- Критерий готовности: на node-level `STARTED`/`COMPLETED` `taskName` == имя узла;
  при пустом имени — `taskDefinitionKey`; task/process-level — `null`.
- Unit-тест (мок `DelegateExecution`): `getCurrentActivityName()` вернул «Sample auto
  task (demo)» → `taskName` == «Sample auto task (demo)»; `null` → `taskName ==
  getCurrentActivityId()`; blank → fallback на id. (Файл: `TaskEventPublishingListenerTest.java`.)

### T-03 [eng] — зафиксировать `taskName = null` в task-/process-level слушателях
- Файлы: `TaskEventPublishingTaskListener.java`, `ProcessCompletionListener.java`
- Действие: явно передать `null` в конструктор `TaskEventPayload` (или подтвердить через
  7-арг конструктор) и задокументировать `taskName = null` (DEC-003).
- Критерий готовности: для `TASK_CREATED`/`TASK_COMPLETED`/`PROCESS_COMPLETED`
  `taskName == null`.
- Unit-тест: новые тесты подтверждают `null`.

### T-04 [mdl] — добавить поле `taskName` в `TaskEventPayload` model (зеркало)
- Файл: `process-model/src/main/java/net/tyt/process/model/event/TaskEventPayload.java`
- Действие: добавить 8-й компонент `String taskName`; сохранить обратно-совместимые
  конструкторы (6- и 7-аргументные) с `taskName = null`. Обновить javadoc.
- Критерий готовности: рекорд компилируется; существующие вызовы работают; поле
  опционально при десериализации.
- Unit-тест: обратно-совместимые конструкторы → `taskName == null`.

### T-05 [mdl] — извлечь `taskName` в `TaskEventConsumer`
- Файл: `process-model/src/main/java/net/tyt/process/model/kafka/TaskEventConsumer.java`
- Действие: прочитать `event.data().taskName()` (nullable), добавить в DEBUG-лог приёма
  (NFR-04, без PII) и передать в `applyProcessEvent(..., taskName)` (новый аргумент).
- Критерий готовности: `taskName` из события доходит до сервиса; `null` допустим.
- Unit-тест: `TaskEventConsumerTest` — `taskName` пробрасывается в
  `applyProcessEvent`; для старого события (без поля) — `null`.

### T-06 [mdl] — имя шага вместо `state` в `TaskEventService` (вариант B, DEC-006)
- Файл: `process-model/src/main/java/net/tyt/process/model/service/TaskEventService.java`
- Действие: добавить параметр `taskName` к `applyProcessEvent`; добавить 6-арг
  делегирующий overload (`taskName = null`); в `stateTextFor(eventType, taskStatus,
  taskDefinitionKey, taskName)` реализовать приоритеты ADR-012 — **вариант B (DEC-006)**:
  1) `STARTED` (node-level) и непустой `taskName` → `taskName` (имя шага **только** для
     STARTED);
  2) `PROCESS_COMPLETED` → «ЗАВЕРШЕНО»;
  3) `COMPLETED` (node-level) → «НЕ ОПРЕДЕЛЕНО» — **независимо от `taskName`** (DEC-020
     сохраняется; имя шага в `state` не подставляется);
  4) прочие (STARTED без имени / TASK_CREATED / TASK_COMPLETED) → `taskStatus` |
     `"! " + taskDefinitionKey`.
  Важно: `taskName` извлекается из события **всегда** (передаётся в сервис и в
  `stateTextFor`), но используется в `state` **только** при `STARTED` и непустом
  значении; для `COMPLETED` — игнорируется в состоянии. Обновить DEBUG-лог применения
  (включить `taskName`).
- Критерий готовности: `TaskState.state` по node-level `STARTED` == имени шага (AC-03);
  по node-level `COMPLETED` == «НЕ ОПРЕДЕЛЕНО» (DEC-020/AC-05 для IT TASK-008);
  `TASK_*`/`PROCESS_COMPLETED` — прежнее поведение; старые события (null) — fallback.
- Unit-тест: `TaskEventServiceTest` — новые кейсы (node-level `STARTED` с `taskName` →
  имя шага; node-level `COMPLETED` с непустым `taskName` → «НЕ ОПРЕДЕЛЕНО»; `PROCESS_COMPLETED`
  → «ЗАВЕРШЕНО»; `TASK_*` → `taskStatus`; пустой `taskName` → fallback). Существующие
  тесты (6-арг) не ломаются.

### T-07 [eng] — IT-проверка сериализации `taskName` в Kafka (инструмент: tester, оставить метку)
- Файл: `process-engine/src/test/java/.../integration` (`*IT.java` — зона тестировщика).
- Действие (указание для testing-раунда): IT подтверждает, что в CloudEvent `data`
  появляется `taskName` на node-level и `null` на `TASK_*`/`PROCESS_COMPLETED` (AC-02).
- Заметка: `*IT.java` пишет тестировщик, а не разработчик. В раунде разработки — только
  unit-тесты (T-01..T-06). Эта задача — пометка для следующего шага TESTING.

### T-08 [mdl] — IT-проверка сквозного применения имени шага (tester)
- Файл: `process-model/src/test/java/.../model/TaskEventConsumerIT.java` (зона тестировщика).
- Действие (указание для testing-раунда, **вариант B DEC-006**): IT публикует node-level
  `STARTED` с `taskName` и проверяет `TaskState.state` == имя шага (AC-03); node-level
  `COMPLETED` с непустым `taskName` → `TaskState.state` == «НЕ ОПРЕДЕЛЕНО» (DEC-020
  сохраняется, AC-05); для `TASK_*`/`PROCESS_COMPLETED` — прежние значения; обратная
  совместимость (старое событие без `taskName`) — AC-05.
- Заметка: указывается для следующего шага TESTING.

### T-13 [eng] — глобальный `BpmnParseListener` (автопростановка node-execution-listener)
- Файл: `process-engine/src/main/java/net/tyt/process/engine/listener/GlobalActivityNodeEventPublishingBpmnParseListener.java`
- Действие: `@Component`-класс `extends AbstractBpmnParseListener`; инжектится
  существующий `TaskEventPublishingListener` (DI через конструктор). Переопределить
  методы task-семантических узлов: `parseUserTask`, `parseServiceTask`, `parseScriptTask`,
  `parseManualTask`, `parseBusinessRuleTask`, `parseReceiveTask`, `parseSendTask`,
  `parseTask`, `parseCallActivity`, `parseSubProcess`, `parseTransaction` — каждый
  делегирует общему `addNodeExecutionListeners(activity)`, который добавляет
  `activity.addExecutionListener(EVENTNAME_START, listener)` и
  `activity.addExecutionListener(EVENTNAME_END, listener)`. НЕ переопределять
  `parseStartEvent`/`parseEndEvent`/`parse*Gateway`/`parseSequenceFlow`/
  `parseBoundaryEvent`/`parseIntermediate*Event` (структурные элементы — вне scope, §3.7).
  Защитная страховка: если у узла уже есть ручной node-listener
  (`activity.getExecutionListeners(EVENTNAME_START)` непуст) — не добавлять повторно
  (защита от двойной публикации).
- Критерий готовности: на каждый task-подобный узел добавляются node-listener'ы
  start/end; на структурные элементы (start/end/gateway/flow) — не добавляются; при
  наличии ручного node-listener — не дублируется.
- Unit-тест: mock `ActivityImpl`/parse-колбэки — для каждого activity-типа вызывается
  `addExecutionListener` с `EVENTNAME_START`/`EVENTNAME_END`; для start/end/gateway/flow —
  не вызывается; при существующем ручном listener — повторный вызов отсутствует.

### T-14 [eng] — регистрация parse-listener в standalone `SpringProcessEngineConfiguration`
- Файл: `process-engine/src/main/java/net/tyt/process/engine/config/ProcessEngineConfig.java`
- Действие: в `springProcessEngineConfiguration(...)` добавить
  `cfg.setCustomPreBPMNParseListeners(List.of(globalNodeEventBpmnParseListener))`
  (параметр-бин parse-listener, ADR-013 §2). Разрешить инжекцию `@Component` parse-listener
  в метод конфига (Spring-бин создаётся до `buildProcessEngine`).
- Критерий готовности: список `customPreBPMNParseListeners` содержит
  `GlobalActivityNodeEventPublishingBpmnParseListener`; движок стартует, деплой BPMN проходит.
- Unit-тест: `ProcessEngineConfigTest` — `springProcessEngineConfiguration(...)` возвращает
  конфиг с parse-listener'ом в `getCustomPreBPMNParseListeners()`.

### T-15 [eng] — вычистить ручные node-listener'ы из BPMN
- Файл: `process-engine/src/main/resources/bpmn/sample-process.bpmn`
- Действие: удалить `camunda:executionListener event="start"`/`event="end"`
  (`${taskEventPublishingListener}`) из `<extensionElements>` узла `sampleTask`
  (они дублируются глобальным parse-listener'ом, ADR-013 §5). **Сохранить**
  процесс-уровневый `camunda:executionListener event="end"`
  (`${processCompletionListener}`) на `<process>` — он не попадает под node-listener
  (не `ActivityImpl`), не дублируется.
- Критерий готовности: BPMN не содержит ручных node-listener'ов `taskEventPublishingListener`
  на activity-узлах; process-уровневый `processCompletionListener` сохранён.
- Unit/IT: `sampleTask` публикует node-события ровно **один раз** (без дублей).

### T-16 [eng] — IT глобальной публикации для моделлер-добавленных узлов (инструмент: tester)
- Файл: `process-engine/src/test/java/.../integration` (`*IT.java` — зона тестировщика).
- Действие (указание для testing-раунда): задеплоить BPMN с userTask «Шаг 3» (без ручного
  node-listener), запустить, убедиться: приходит node-level `STARTED`/`COMPLETED` с
  `taskName` («Шаг 3»); `sampleTask` не дублируется; task-level (`TASK_*`)/process-level
  (`PROCESS_COMPLETED`) — без изменений; корреляция pi+taskDefinitionKey; дедупликация.
- Заметка: `*IT.java` пишет тестировщик. В раунде разработки — только unit-тесты (T-13..T-15).

## Зависимости

```text
T-01 -> T-02 -> T-03
T-04 -> T-05 -> T-06
T-02/T-06 независимы между модулями (нет межмодульной зависимости);
контракт синхронизирован по «зеркальному» имени поля `taskName` (DEC-005).
T-07/T-08 — последующие шаги TESTING (после каркаса разработки).
T-13 -> T-14 -> T-15 (глобальный parse-listener: реализация -> регистрация -> вычистка BPMN)
T-13/T-14/T-15 независимы от T-01..T-06 (контракт `taskName` не меняется; ADR-011).
T-16 — последующий шаг TESTING (после T-13..T-15).
```

## Порядок

1. T-01, T-02 (движок: контракт + заполнение).
2. T-04, T-05, T-06 (model: зеркало + извлечение + применение).
3. T-03 (фиксация null в task/process-слушателях).
4. T-13, T-14, T-15 (глобальная публикация node-level для всех activity-узлов, DEC-010).
5. `./mvnw -B verify` — зелёная (NFR-01).
6. Передача на TESTING с метками T-07/T-08/T-16.

## Критерии готовности раунда разработки

- Сборка `./mvnw -B verify` — BUILD SUCCESS (NFR-01, AC-04).
- Все unit-тесты зелёные; существующие не сломаны (обратная совместимость).
- Изменения только в `process-engine`/`process-model`, UI не затронут (NFR-05).
- Никаких новых зависимостей/правок `pom.xml` (NFR-02).
- `TaskEventPayload` (обе зоны) — поле `taskName`; слушатели/потребитель/сервис —
  по §3.4/§3.5 дизайна.
- Глобальная публикация (DEC-010): на каждый task-подобный activity-узел добавляется
  node-listener `start`/`end`; структурные элементы (start/end/gateway/flow) — не
  затрагиваются; ручные node-listener'ы вычищены из BPMN; `sampleTask` не публикует
  события дважды; task/process-уровень не затронут (§3.7, ADR-013).

---

# Задачи ревизии round-03 (DEC-015 — полное удаление `taskStatus`, ADR-014)

Зоны: `[eng]` — process-engine, `[mdl]` — process-model, `[tst]` — тестировщик
(`*IT.java`). Все `[eng]`/`[mdl]` — зона разработчика. UI не затрагиваем (NFR-05).

## Задачи

### T-17 [eng] — удалить поле `taskStatus` из `TaskEventPayload` движка
- Файл: `process-engine/src/main/java/net/tyt/process/engine/event/TaskEventPayload.java`
- Действие: удалить компонент рекорда `String taskStatus` (ADR-014). Канонический рекорд
  — 7 полей: `processInstanceId, taskId, taskDefinitionKey, eventType, timestamp,
  businessKey, taskName`. Конструктор, принимавший `taskStatus`, **удалить**; сохранить
  обратно-совместимый 6-аргументный конструктор (`taskName = null`). Обновить javadoc
  (убрать `taskStatus`, ADR-009 → ADR-014).
- Критерий готовности: рекорд из 7 полей; существующие вызовы (без `taskStatus`)
  компилируются; `taskStatus` отсутствует в сериализации/десериализации.
- Unit-тест: `TaskEventPayloadTest` — 6-арг конструктор → `taskName == null`; поле
  `taskStatus` отсутствует.

### T-18 [eng] — обновить слушатели движка (убрать `taskStatus`)
- Файлы: `TaskEventPublishingListener.java`, `TaskEventPublishingTaskListener.java`,
  `ProcessCompletionListener.java`
- Действие: перестать читать `execution/delegateTask.getVariable("taskStatus")`; убрать
  передачу `taskStatus` в конструктор `TaskEventPayload` (использовать 6-арг конструктор
  для task/process-уровня, node-level — канонический 7-арг); убрать `status={}` из
  INFO/DEBUG-логов. Обновить javadoc/комментарии.
- Критерий готовности: слушатели не обращаются к processVariable `taskStatus`;
  payload — без `taskStatus`; логи без него; `taskName`-логика неизменна.
- Unit-тесты: `TaskEventPublishingListenerTest`, `TaskEventPublishingTaskListenerTest`,
  `ProcessCompletionListenerTest` — убрать `taskStatus` из моков/проверок (вместо
  `payload.taskStatus()` — проверять отсутствие/`taskName`).

### T-19 [eng] — удалить `SetTaskStatusDelegate` и его тест
- Файл: `process-engine/src/main/java/net/tyt/process/engine/delegate/SetTaskStatusDelegate.java`
  (удалить), `process-engine/src/test/java/.../delegate/SetTaskStatusDelegateTest.java`
  (удалить)
- Действие: удалить класс и его unit-тест (DEC-015, ADR-014 §3/§3.8).
- Критерий готовности: класс и тест отсутствуют; нигде нет ссылок на
  `setTaskStatusDelegate`/`SetTaskStatusDelegate` (кроме `SampleAutoCompleteDelegate`
  javadoc — чистится в T-21) и `setTaskStatus` в BPMN (чистится в T-20).

### T-20 [eng] — удалить узел `setTaskStatus` из `sample-process.bpmn`
- Файл: `process-engine/src/main/resources/bpmn/sample-process.bpmn`
- Действие: удалить `<serviceTask id="setTaskStatus" .../>` и связанные `<sequenceFlow>`
  (`flow1`, `flow2`); пере-связать поток: `startEvent → sampleTask → endEvent`.
  Сохранить `sampleTask` (`sampleAutoCompleteDelegate`), `startEvent`/`endEvent`
  (`startEvent` → `flowNA`(sfl) → `sampleTask` → `flowNB` → `endEvent`), процесс-уровневый
  `processCompletionListener`. Обновить комментарии (убрать `taskStatus`/DEC-013).
- Критерий готовности: BPMN без узла `setTaskStatus` и без ссылок на
  `${setTaskStatusDelegate}`; процесс исполним (3 события: STARTED/COMPLETED/PROCESS_COMPLETED).
- IT: `EngineApplicationTests`/движок деплоит BPMN без ошибок.

### T-21 [eng] — обновить javadoc `SampleAutoCompleteDelegate
- Файл: `process-engine/src/main/java/net/tyt/process/engine/delegate/SampleAutoCompleteDelegate.java`
- Действие: убрать из javadoc ссылки на `SetTaskStatusDelegate`/`taskStatus`; исполнение
  no-op не меняется.
- Критерий готовности: javadoc без упоминания `taskStatus`/`SetTaskStatusDelegate`.

### T-22 [mdl] — удалить поле `taskStatus` из `TaskEventPayload` model
- Файл: `process-model/src/main/java/net/tyt/process/model/event/TaskEventPayload.java`
- Действие: удалить компонент `String taskStatus` (ADR-014). Канонический рекорд — 7 полей
  (`processInstanceId, taskId, taskDefinitionKey, eventType, timestamp, businessKey,
  taskName`). Удалить конструкторы, принимавшие `taskStatus`; сохранить обратно-совместимый
  6-аргументный конструктор (`taskName = null`). Обновить javadoc.
- Критерий готовности: рекорд без `taskStatus`; старые события (с `taskStatus`) читаются
  (поле игнорируется Jackson).
- Unit-тест: `TaskEventPayloadTest` (model) — 6-арг конструктор → `taskName == null`;
  поле `taskStatus` отсутствует.

### T-23 [mdl] — обновить `TaskEventConsumer` (убрать `taskStatus`)
- Файл: `process-model/src/main/java/net/tyt/process/model/kafka/TaskEventConsumer.java`
- Действие: убрать чтение `event.data().taskStatus()`; убрать из DEBUG-лога «Событие
  распарсено» и из INFO-лога «Применено событие движка»; в `applyProcessEvent` передавать
  без `taskStatus` (6-арг канонический: `taskId, eventType, eventId, processInstanceId,
  taskDefinitionKey, taskName`). Обновить javadoc.
- Критерий готовности: потребитель не читает/не логирует `taskStatus`; задача сервиса
  корректно вызывается.
- Unit-тест: `TaskEventConsumerTest` — убрать `taskStatus` из JSON и проверок.

### T-24 [mdl] — обновить `TaskEventService` (убрать `taskStatus` из `stateTextFor`/`applyProcessEvent`)
- Файл: `process-model/src/main/java/net/tyt/process/model/service/TaskEventService.java`
- Действие: убрать параметр `taskStatus` из `applyProcessEvent` (канонический 6-арг:
  `taskId, eventType, eventId, processInstanceId, taskDefinitionKey, taskName`); сохранить
  обратно-совместимый 5-арг overload (`taskName = null`). `stateTextFor(eventType,
  taskDefinitionKey, taskName)` — новая формула ADR-014 (§3.4.1):
  1) `STARTED` (node-level) + непустой `taskName` → `taskName`;
  2) `PROCESS_COMPLETED` → «ЗАВЕРШЕНО»;
  3) `COMPLETED` → «НЕ ОПРЕДЕЛЕНО»;
  4) прочие (`STARTED` без имени / `TASK_*`) → `"! " + taskDefinitionKey`.
  Удалить ветку `taskStatus`; `truncateState` сохранить. Обновить javadoc/DEBUG-лог.
- Критерий готовности: `TaskState.state` по новой формуле; `taskStatus` в методе/логе
  отсутствует; старые события (без `taskName`) → fallback `! key`.
- Unit-тест: `TaskEventServiceTest` — обновить кейсы (убрать `taskStatus`-аргумент);
  новые: `TASK_CREATED`/`TASK_COMPLETED` → `! key`; `STARTED`+имя → имя; `COMPLETED` →
  «НЕ ОПРЕДЕЛЕНО»; `PROCESS_COMPLETED` → «ЗАВЕРШЕНО».

### T-25 [mdl] — обновить javadoc `TaskProperties
- Файл: `process-model/src/main/java/net/tyt/process/model/TaskProperties.java`
- Действие: обновить javadoc — источник состояния задачи — `data.taskName` (имя шага),
  а не `data.taskStatus`.
- Критерий готовности: javadoc без упоминания `data.taskStatus` как источника состояния.

### T-26 [tst] — обновить IT-тесты (убрать `taskStatus`/узел/формулу)
- Файлы (зона тестировщика): `process-engine/.../it/ProcessStartWithTaskIdIT.java`,
  `process-engine/.../it/ProcessLifecycleEventsIT.java`,
  `process-model/.../TaskEventConsumerIT.java` (+ `ProcessStartWithTaskIdIT`).
- Действие (указание для TESTING-раунда): убрать ожидания `data.taskStatus` («На
  согласовании»); снять `STARTED(setTaskStatus)`-событие (узел удалён) — цепочка теперь
  3 события: `STARTED(sampleTask)` → `COMPLETED(sampleTask)` → `PROCESS_COMPLETED`;
  проверить отсутствие `taskStatus` в `data`, `taskName` на node-level, формулу состояния
  ADR-014, read-compat старого события (с `taskStatus` — игнорируется). Отдельное
  подтверждение: демо-процесс исполним без узла `setTaskStatus`.

## Зависимости (дополнение round-03)

```text
T-17 -> T-18 -> T-19 -> T-20 -> T-21   (движок: контракт -> слушатели -> делегат -> BPMN -> javadoc)
T-22 -> T-23 -> T-24 -> T-25           (model: зеркало -> consumer -> service -> javadoc)
T-17/T-22 — синхронны (зеркала контракта `taskName`/удаление `taskStatus`, ADR-014);
T-18/T-20 — независимы от T-22..T-25; T-19/T-20 — между собой (делегат, затем BPMN).
T-26 — последующий шаг TESTING (после T-17..T-25).
```

## Порядок (дополнение round-03, ДО передачи на TESTING)

1. T-17, T-18 (движок: контракт без `taskStatus` + слушатели).
2. T-22, T-23, T-24 (model: зеркало + consumer + service, новая формула ADR-014).
3. T-19, T-20, T-21 (удаление делегата/узла + javadoc SampleAutoCompleteDelegate).
4. T-25 (javadoc TaskProperties).
5. `./mvnw -B verify` — зелёная (NFR-01, AC-04).
6. Передача на TESTING с меткой T-26.

## Критерии готовности раунда (дополнение round-03)

- `taskStatus` отсутствует в: `TaskEventPayload` (обе зоны), слушателях движка,
  `TaskEventConsumer`, `TaskEventService` (`stateTextFor`/`applyProcessEvent`), логах,
  `TaskProperties`/`SampleAutoCompleteDelegate` javadoc, `sample-process.bpmn`,
  `SetTaskStatusDelegate` (файл удалён).
- Демо-цепочка — 3 события (STARTED/COMPLETED/PROCESS_COMPLETED), без `setTaskStatus`.
- Сборка `./mvnw -B verify` — BUILD SUCCESS (NFR-01, AC-04); unit + IT зелёные.
- Read-compat: старое событие с `taskStatus` парсится, `taskStatus` не читается/не логируется.
- Изменения только в `process-engine`/`process-model`; UI не затронут (NFR-05); `pom.xml`
  не правим (NFR-02).
