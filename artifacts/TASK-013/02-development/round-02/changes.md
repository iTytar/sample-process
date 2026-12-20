# Changes: TASK-013, DEVELOPMENT round-02 (DELIVERY_REWORK, DEC-009)

## Корневая причина дефекта (установлена диагностикой на стенде)

**Вариант (B) в уточнённой форме (B′): `PROCESS_COMPLETED` не применяется,
потому что старое определение его **вообще не публикует** — процесс-уровневый
end-listener отсутствует в BPMN-XML, а глобального process-level механизма
в движке нет.** Не корреляция и не формат события: события не существует в
топике (выдержки — self-check.md).

Цепочка (подтверждено кодом + логами + репродом):

1. Пользовательский процесс `Process_1` (v3, задеплоен до нормализации
   TASK-012) — plain `<bpmn:task>` узлы **без каких-либо
   execution-listener'ов** в XML (проверено `GET /api/v1/processes/Process_1/bpmn`).
2. Текущий образ process-engine содержит глобальный **node-level** parse-listener
   (TASK-010, `GlobalActivityNodeEventPublishingBpmnParseListener`), поэтому на
   каждом task-узле публикуются `STARTED`/`COMPLETED` — отсюда «все шаги
   проскакивают started - completed» (plain `task`-узел не ждёт — Camunda
   завершает его сразу; нормализация TASK-012 конвертирует только
   `serviceTask → userTask`, plain `task` не затрагивает).
3. `PROCESS_COMPLETED` публикует `ProcessCompletionListener`, который
   регистрируется **единственным** способом — в XML BPMN:
   `<extensionElements><camunda:executionListener event="end"
   delegateExpression="${processCompletionListener}"/></extensionElements>` на
   `<process>` (так оно вшито в classpath-демо `sample-process.bpmn`). В старом
   BPMN `Process_1` такого вшитого слушателя **нет** → движок не публикует
   `PROCESS_COMPLETED` **никогда**.
4. state-машина process-model работает штатно по полученным событиям:
   `STARTED(test_id)` → `{test_id, «test»}`; `COMPLETED(test_id)` (трекер пуст)
   → `{undefined, «НЕ ОПРЕДЕЛЕНО»}`; `STARTED(test2-id)` → `{test2-id, «test2»}`;
   `COMPLETED(test2-id)` → `{undefined, «НЕ ОПРЕДЕЛЕНО»}` — **финал**.
   «ЗАВЕРШЕНО» применить нечем: события `PROCESS_COMPLETED` нет.

Кандидаты отклонены:

- **(A) reorder COMPLETED после PROCESS_COMPLETED** — в репрод-сценарии не
  воспроизведён (одна партиция, ключ = pi, порядок offset'ов строгий; в топике
  для pi=2725 ровно 4 node-события, PROCESS_COMPLETED нет). Тем не менее
  robustness-фикс (ниже) его закрывает как класс сценариев.
- **(C) ретрансляция дубля COMPLETED** — дедупликация по `sourceEventId`
  работает; ретрансляция с **новым** id (не дедуплируется) закрыта тем же
  robustness-фиксом (live-проверено на стенде).
- **формат/evenType (B, классический)** — не подтверждён: событие не «в
  ином формате», а отсутствует.

### Системный пробел — ЗАКРЫТ в этом раунде (DEC-010)

Любое определение, задеплоенное **без** вшитого process-level end-listener'а
(в т.ч. **созданное в UI** — UI не добавляет его, движок при деплое тоже),
раньше **никогда** не публиковало `PROCESS_COMPLETED` → финал задачи
«НЕ ОПРЕДЕЛЕНО». **DEC-010 (решение менеджера по Q-DEV-01, вариант B)**:
`StepNormalizationService.normalize` теперь **гарантирует** process-level
`camunda:executionListener event="end"`
`delegateExpression="${processCompletionListener}"` на каждом `<process>` —
на обеих точках деплоя (REST `ProcessService.deployProcess` и classpath-автодеплой
`EngineDeployer` — общая точка нормализации). Идемпотентно: идентичный
listener уже вшит (демо-схема `sample-process.bpmn`) → дубль не добавляется
(подтверждено на стенде: при старте engine класс-путь автодеплоя
`добавлено process-level listener'ов (DEC-010) = 0`). Детали — ниже,
«DEC-010 (process-engine)».

## DEC-010 (process-engine): гарантия process-level завершающего listener'а

**Что**: `StepNormalizationService.normalize(byte[])` теперь, помимо замены
`serviceTask → userTask`, вызывает `ensureProcessCompletionListeners(model)`:
на **каждом** `<process>` модели гарантируется
`camunda:executionListener event="end"`
`delegateExpression="${processCompletionListener}"` (конвенция
`sample-process.bpmn`, сверена по атрибутам/namespace).

- Listener добавляется в `extensionElements` процесса (при отсутствии —
  создаётся типизированным сеттером `setExtensionElements`; позиция среди
  дочерних элементов функционально не значима для парсера Camunda — формат
  элемента/атрибутов идентичен конвенции).
- **Идемпотентность**: `hasProcessCompletionListener` — поиск идентичного
  listener'а (`event="end"` + тот же `delegateExpression`) по
  `extensionElements`; найден → не дублируется; чужие listener'ы (иное
  событие/выражение) не мешают — свой гарантируется.
- **Оба пути деплоя** покрыты одним механизмом: `ProcessService.deployProcess`
  (REST/UI) и `EngineDeployer` (classpath-автодеплой) вызывают общий
  `normalize` — изменения в обоих не требуются.
- **Идемпотентность байтов расширена**: без `serviceTask` **и** со всеми
  process-level listener'ами — исходные байты без пересериализации (было:
  только «без serviceTask»); DEBUG-лог дополнен счётчиком добавленных
  listener'ов.
- `process-engine/pom.xml` — **0 изменений** (только moddle-API, зависимость
  уже есть).

**Почему это закрывает дефект класса**: публикация `PROCESS_COMPLETED`
становится свойством **любого** деплоя (UI/API, старые определения при
редеплое, classpath) → state-машина process-model всегда получает событие и
применяет «ЗАВЕРШЕНО».

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `process-engine/src/main/java/net/tyt/process/engine/service/StepNormalizationService.java` | `ensureProcessCompletionListeners` + `hasProcessCompletionListener` (private); `normalize` вызывает их до early-return; идемпотентность байтов расширена на listener'ы; константы `PROCESS_COMPLETION_LISTENER`/`PROCESS_END_EVENT`; javadoc класса/метода | DEC-010: гарантия `PROCESS_COMPLETED` для всех деплоев | DEC-010 (решение по Q-DEV-01) |
| `process-engine/src/test/java/net/tyt/process/engine/service/StepNormalizationServiceTest.java` | +5 кейсов DEC-010: ① `addsProcessCompletionListenerWhenAbsent` (plain task-модель без listener'а → добавлен, ровно один, атрибуты конвенции в XML); ② `doesNotDuplicateExistingProcessCompletionListener` (демо-схема с вшитым + serviceTask → 1, нормализация intact); ③ `ensuresListenerEvenWithoutServiceTask` (только userTask, listener'а нет → пересериализация + listener); ④ `addsListenerToEachProcessInMultiProcessModel` (2 `<process>` → по 1); ⑤ `addsListenerToProcessWithoutId` (процесс без id — moddle автогенерирует id при сериализации, listener на обоих). Прежний `returnsOriginalBytesWithoutReserializationWhenNoServiceTask` переделан в `...AndListenerPresent` (идемпотентный путь теперь включает listener) | DEC-010: покрытие правила + идемпотентность | DEC-010 |
| `process-engine/src/test/java/net/tyt/process/engine/service/ProcessServiceTest.java` | `deployProcessDeploysOriginalBytesWhenNoServiceTask` → `...AndListenerPresent`: тестовая модель дополнена вшитым listener'ом (конвенция) — сохранение идемпотентного пути «байты как есть» при DEC-010; прочее — без изменений | DEC-010: семантика идемпотентности deployProcess | DEC-010 |
| `process-model/src/main/java/net/tyt/process/model/service/TaskEventService.java` | В `applyProcessEvent` (канон. 6-арг) после дедуп-блока — **терминальный guard**: если последняя запись истории задачи `stateId == "completed"` (процесс уже завершён) и событие — node-level `COMPLETED` (с ключом или без) либо повторный `PROCESS_COMPLETED` → **no-op**: DEBUG-лог + return предыдущего DTO; **без** записи в трекер, **без** append в историю, **без** резервной записи pi (в духе существующего дедуп-early-return — до всех записей). Javadoc класса и метода дополнен. | DEC-009 п.1: `COMPLETED` без остаточного активного шага не должен затирает `{completed, «ЗАВЕРШЕНО»}` (reorder/ретрансляция после `PROCESS_COMPLETED`); ретрансляции после завершения — то же | DEC-009 (DELIVERY_REWORK) |
| `process-model/src/test/java/net/tyt/process/model/service/TaskEventServiceTest.java` | +4 unit-кейса (секция «защита терминального состояния»): ① `completedAfterProcessCompletedIsNoOpAndKeepsDone` — COMPLETED (key+pi) после `{completed,…}` → `verifyNoInteractions(processStepService)`, `never save`, DTO = `{completed, «ЗАВЕРШЕНО»}`, seq прежний; ② `completedWithoutKeyAfterProcessCompletedIsNoOp` — COMPLETED без key после завершения → no-op; ③ `processCompletedRedeliveryWithNewEventIdIsNoOp` — ретрансляция PROCESS_COMPLETED с **новым** eventId → no-op (clearProcess повторно не вызывается, дубль в историю не пишется); ④ `completedWithoutRemainingStillAppendsUndefinedWhenProcessNotDone` — негативная граница: процесс НЕ завершён (последнее состояние — шаг), остаточных нет → по-прежнему append `{undefined, «НЕ ОПРЕДЕЛЕНО»}` (не сломать существующее поведение; дублирует границу `completedWithoutRemainingMapsToUndefined`). Javadoc класса обновлён. Существующие кейсы — **без изменений** | DEC-009 п.1 (покрытие robustness-правила) | DEC-009 (DELIVERY_REWORK) |

**design §5.3** state-машины **дополняется** (синхронизацию в review выполняет
архитектор): строка «`COMPLETED` (node, key) → иначе `{undefined, «НЕ ОПРЕДЕЛЕНО»}`»
условливается — *если процесс ещё не завершён*; новое правило:
**«`COMPLETED` (и повторный `PROCESS_COMPLETED`), пришедшие после применения
`PROCESS_COMPLETED` (последнее состояние задачи — `stateId == "completed"`), →
no-op: состояние остаётся `{completed, «ЗАВЕРШЕНО»}` — запись в историю не
добавляется»**.

### Правило state-машины (robustness, round-02)

- **Триггер**: `eventType ∈ {COMPLETED, PROCESS_COMPLETED}` И последняя запись
  append-only истории задачи (в той же транзакции, `findFirstByTaskIdOrderBySeqDesc`)
  имеет `stateId == "completed"`.
- **Действие**: no-op — DEBUG-лог («Событие пропущено — процесс уже завершён
  (терминальное состояние не затирается)»), return текущего состояния;
  ни трекер, ни история, ни `processInstanceId` не изменяются.
- **Обоснование маркера «последнее состояние == completed»** (выбран из двух
  допустимых DEC-009 вариантов): (1) не вводит новую сущность/колонку
  (append-only история уже есть, `stateId` пишется только
  `PROCESS_COMPLETED`/`PUT /state`); (2) читается в той же транзакции —
  согласованно; (3) корректность: при применении `PROCESS_COMPLETED` уже
  выполнен `clearProcess(pi)` — трекер инстанса очищен, «остаточного активного
  шага по этому pi» быть не может (задача ↔ процесс 1:1), т.е. условие
  «COMPLETED **без** остаточного активного шага» в момент завершения всегда
  истинно и не требует дополнительного чтения трекера; (4) дедупликация по
  `sourceEventId` остаётся первой линией (идентичное событие), guard ловит
  reorder/ретрансляцию с **новым** eventId.
- **Ограничение (документировано)**: двойной reorder (поздний `STARTED`
  записал шаг-состояние, затем поздний `COMPLETED` того шага) — guard не
  сработает (последнее состояние уже не «completed») → финал «НЕ ОПРЕДЕЛЕНО»
  вместо «ЗАВЕРШЕНО». Вероятность низкая (два последовательных нарушения
  порядка одного ключа-партиции); гарантированное наличие `PROCESS_COMPLETED`
  (DEC-010) основной причиной дефекта более не является; при необходимости —
  отдельный completion-трекер (новая ревизия).

## Операционная фиксация: старые определения

> **Определениям, задеплоенным до нормализации TASK-012 (plain `task`/
> ненормализованные шаги без wait-state), нужен редеплой через UI/API
> (GET `…/processes/{key}/bpmn` → POST `…/processes`)**: новая версия
> нормализуется движком (`serviceTask → userTask` + **DEC-010: гарантия
> process-level end-listener'а на каждом `<process>`**), шаги после редеплоя
> ждут «закончить шаг» (`POST /tasks/{id}/complete-step`), публикация
> `PROCESS_COMPLETED` и финал «ЗАВЕРШЕНО» гарантированы движком — **ручное
> вшивание listener'а в XML не требуется**. Auto-завершение старых
> определений — **не код-дефект** (поведение Camunda для plain `task`),
> wait-state достигается только редеплоем.

На стенде (через gateway :8080) выполнен редеплой `Process_1` (v3 → **v4**,
deploymentId 2738, HTTP 201): plain `task` → `serviceTask` (нормализованы
движком в `userTask`), listener вшит вручную в демо-BPMN (до DEC-010) —
проверял операторский сценарий. Детали демо — self-check.md §3–4.

**DEC-010 (после)**: демо-процесс `demoProcess` (v1, deploymentId 2801)
задеплоен **без каких-либо listener'ов в XML** (`grep -c executionListener` = 0)
→ движок при деплое добавил listener нормализацией (DEBUG-лог
`добавлено process-level listener'ов (DEC-010) = 1`), процесс запустился,
завершился `PROCESS_COMPLETED` → задача `{completed, «ЗАВЕРШЕНО»}` — детали
self-check.md §4.

## Git-статус

- Коммит этого шага: **только** 3 файла process-engine
  (`StepNormalizationService.java` + `StepNormalizationServiceTest.java` +
  `ProcessServiceTest.java`) + 2 файла process-model (main + test) + артефакты
  `artifacts/TASK-013/02-development/round-02/` (plan/changes/self-check/
  questions/step.json).
- Незакоммиченные изменения других задач в working tree **не включены**:
  `artifacts/TASK-009/**`, `artifacts/TASK-010/**`, `.gitignore`,
  `opencode.jsonc`, `.opencode/**`, `process-engine/**` **кроме трёх файлов
  выше** (вкл. чистые TASK-010 hunk'и listener'ов/payload/ProcessEngineConfig
  и untracked `GlobalActivityNodeEventPublishingBpmnParseListener.java`,
  `ProcessBpmnDto.java` и др.) — добавлялись явным списком путей, diff каждого
  проверен.
- `TaskEventConsumerIT.java` (и вообще `*IT.java`) — не тронуты; чужие правки
  TASK-010 в них — не затронуты.
- `manifest.json`/`history.md` — правки отклонены permissions (зона менеджера)
  и в коммит не входят; обновить менеджеру на переходе шага.
