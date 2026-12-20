# ADR-013: Глобальная публикация node-level `STARTED`/`COMPLETED` для всех activity-узлов через `BpmnParseListener`

- Статус: Accepted (revision round-02, DEC-009/DEC-010)
- Дата: 2026-12-06
- Задача: TASK-010
- Основание: **DEC-009** (диагностика: node-слушатель только на `sampleTask`), **DEC-010** (требование пользователя: node-level `STARTED`/`COMPLETED` публикуются **для всех узлов без исключения, глобально**, без ручного `camunda:executionListener` в BPMN); ADR-011 (контракт `taskName`), ADR-002 (node-уровень события)

## Контекст

Сейчас node-level события публикуются **только на узле `sampleTask`**: в
`sample-process.bpmn` на этом узле вручную прописан `camunda:executionListener`
(`start`/`end`) с `delegateExpression="${taskEventPublishingListener}"`. Добавленные
моделлером узлы (userTask «Шаг 3» и др.) такого слушателя **не имеют** → для них
`sampleTask`-подобные `STARTED`/`COMPLETED` **не приходят**, имя шага не отображается
(наблюдаемый пользователем симптом «процесс остановился после шага 1» и «должно прийти
STARTED с именем шаг 3»). Требование DEC-010 — публиковать node-level события для
**всех узлов глобально**, без ручной простановки в BPMN.

Механизм должен работать на **standalone-ядре** Camunda 7.24.0
(`SpringProcessEngineConfiguration`, создаётся вручную в `config/ProcessEngineConfig`,
Boot-стартер отменён — ADR-001/Q-DEV-03), `delegateExpression` резолвится через
`SpringExpressionManager`.

## Рассмотренные варианты

- **A. Глобальный `BpmnParseListener`** (реализация `AbstractBpmnParseListener`), который
  при парсинге **автоматически** добавляет node-level execution listener
  (`start`/`end`) на каждый TASK-подобный `ActivityImpl`, используя уже существующий
  Spring-бин `TaskEventPublishingListener` (`activity.addExecutionListener(...)`).
  Регистрируется на `SpringProcessEngineConfiguration` через
  `setCustomPreBPMNParseListeners(...)` (идиоматичный путь Camunda 7, официальный
  пример `process-engine-plugin/bpmn-parse-listener`) либо через `ProcessEnginePlugin`.
  — **выбрано.**
- B. Ручная простановка `camunda:executionListener` на каждый узел в BPMN (статус-кво,
  расширенный на все узлы) — требует правки BPMN моделлером/вручную при каждом
  добавлении узла, прямо противоречит DEC-010 («без ручного проставления»); не
  масштабируется.
- C. Замена на `TaskListener` (`camunda:taskListener`) на всех узлах — **неверный
  уровень**: task-уровень покрывает только user/external task и не даёт node-level
  `STARTED`/`COMPLETED` для service/script узлов (ADR-002, DEC-018), не отвечает
  требованию node-уровня.
- D. Глобальный процесс-уровневый слушатель через `RuntimeService`/событийную шину
  процесса (вмешательство в ядро на enter/leave activity) — Camunda 7 не предоставляет
  чистого глобального hook'а «вход/выход узла» на уровне процесса; потребовал бы
  переопределения движка — слишком инвазивно, не рекомендуется.

## Решение

1. **Механизм — `BpmnParseListener`.** Новый класс
   `GlobalActivityNodeEventPublishingBpmnParseListener extends AbstractBpmnParseListener`
   (`@Component`), которому инжектится существующий бин
   `TaskEventPublishingListener` (тот самый, что публикует node-level `STARTED`/
   `COMPLETED`; ADR-002/ADR-011). В каждом переопределённом методе
   (`parseUserTask`/`parseServiceTask`/`parseScriptTask`/`parseManualTask`/
   `parseBusinessRuleTask`/`parseReceiveTask`/`parseSendTask`/`parseTask`/
   `parseCallActivity`/`parseSubProcess`/`parseTransaction`) вызывается общий helper
   `addNodeExecutionListeners(activity)`:
   ```java
   activity.addExecutionListener(ExecutionListener.EVENTNAME_START, taskEventPublishingListener);
   activity.addExecutionListener(ExecutionListener.EVENTNAME_END,   taskEventPublishingListener);
   ```
   Классическая причина множества override-методов: у `AbstractBpmnParseListener`
   **нет** единого `parseActivity` — только per-тип методы (подтверждено по исходнику
   7.24.0). Все они диджергейтят в один helper, поэтому расширение на новые типы — одна
   строка.

2. **Регистрация на standalone-конфиге.** В
   `ProcessEngineConfig.springProcessEngineConfiguration(...)` добавить
   `cfg.setCustomPreBPMNParseListeners(List.of(globalNodeEventBpmnParseListener))`.
   В `preInit`-хук через `ProcessEnginePlugin` (идиоматичный вариант) — альтернатива;
   при ручной сборке конфига прямая регистрация проще и не требует лишнего класса.
   `pre`-слушатели соответствуют официальному примеру Camunda (добавление execution
   listener в `parse*` работает в pre); `post` — тоже допустим, но за основу берём
   официально документированный `pre`.

3. **Охват — TASK-подобные activity-узлы** (имеют «жизненный цикл» входа/выхода, для
   которых осмыслен node-level `STARTED`/`COMPLETED`): userTask, serviceTask, scriptTask,
   manualTask, businessRuleTask, receiveTask, sendTask, task, callActivity, subProcess,
   transaction. **Не включаются**: `startEvent`, `endEvent`, `gateway` (exclusive/
   inclusive/parallel/eventBased), `sequenceFlow`, `boundaryEvent`,
   `intermediateCatch/ThrowEvent` — это структурные элементы без task-семантики;
   node-level `STARTED`/`COMPLETED` для них не несут смысла «именованного шага».
   Требование «для всех узлов без исключения» в литеральном прочтении уточняется до
   «всех activity-узлов с task-семантикой» — см. **Q-ARCH-02**.

4. **taskName.** Поведение не меняется: `TaskEventPublishingListener.notify` уже
   вычисляет `taskName = getCurrentActivityName()` с fallback на `taskDefinitionKey`
   (DEC-002, ADR-011). Глобальный parse-listener лишь обеспечивает вызов этого
   слушателя на каждом узле; источник имени — прежний.

5. **Дублирование с ручным слушателем (критично).** Глобальный parse-listener добавляет
   node-listener **на каждый** узел, включая `sampleTask`. Если в BPMN останется ручной
   `camunda:executionListener` на `sampleTask`, узел будет публиковать результат
   **дважды** (глобальный + ручной). **Решение:** при переходе на глобальный механизм
   **вычистить ручные `camunda:executionListener` (`start`/`end`) из `sampleTask`**
   в `sample-process.bpmn`. В BPMN остаётся только процесс-уровневый
   `processCompletionListener` (`event="end"` на `<process>`) — он **не** попадает под
   node-listener (другой уровень/элемент, не `ActivityImpl`) и не дублируется.
   Дополнительно (защитная страховка): в helper желательно проверить
   `activity.getExecutionListeners(EVENTNAME_START)` — если узел уже имеет ручной
   node-listener, не добавлять повторно (защита от двойной публикации при переносе
   старых BPMN). Целевое состояние — BPMN **без** ручных node-listener'ов.

6. **Не-регресс (разделение уровней сохраняется).** Глобальный механизм трогает **только**
   node-уровень (`STARTED`/`COMPLETED`). Регистрация task-level (`TASK_CREATED`/
   `TASK_COMPLETED`, `TaskEventPublishingTaskListener`) и process-level
   (`PROCESS_COMPLETED`, `ProcessCompletionListener`) **не изменяется**.
   Корреляция (pi + taskDefinitionKey), дедупликация по `(task_id, source_event_id)` и
   `seq=max+1` — без изменений. `taskName`: node-level — имя/fallback, task/process-level —
   `null` (DEC-003, ADR-011) — сохраняется.

## Последствия

- Положительные:
  - Node-level `STARTED`/`COMPLETED` приходят на **любой** task-подобный узел,
    добавленный моделлером, **без** ручного `camunda:executionListener` — закрывает
    DEC-010 и первичный симптом («Шаг 3» получает STARTED с именем).
  - Один источник правды — существующий бин `TaskEventPublishingListener`; контракт
    события и `taskName` не меняются; новые узлы автоматически попадают в публикацию.
  - Расширение на новый тип узла — одна строка в parse-listener.
- Отрицательные/риски:
  - **Глобальное изменение поведения всех процессов** (все activity-узлы начнут
    публиковать node-события) — требует решения пользователя (зафиксировано в DEC-010).
  - **Может возникнуть дублирование**, если в деплое останутся ручные node-listener'ы —
    митигируется вычисткой BPMN (+ защитная проверка в helper).
  - Публикация теперь также покрывает `setTaskStatus` и другие сервис-узлы демо-процесса —
    добавится node-события, которые раньше не генерировались; потребитель должен это
    выдерживать (обратная совместимость — событие то же по контракту).
  - Parse-listener выполняется на каждом деплое (незначительно); доля BPMN-элементов
    обрабатывается по типу, без обращения к модели в рантайме.
