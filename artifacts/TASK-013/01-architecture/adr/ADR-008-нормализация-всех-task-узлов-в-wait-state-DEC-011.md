# ADR-008 (TASK-013): нормализация ВСЕХ task-узлов (кроме `userTask`) в wait-state: «каждый шаг останавливается и ожидает продолжения по клику» (DEC-011)

- Статус: принято (2026-12-20, основание **DEC-011** — замечания
  пользователя DELIVERY round-02, итерация 2/3; DESIGN_REVISION,
  следующая DELIVERY-итерация round-03 — финальная)
- Ревизия: **1** (2026-12-20; часть design рев. 5)
- Связь: DEC-011; **расширяет** TASK-012 ADR-002 (wait-state-
  нормализация `serviceTask` → `userTask`) и ADR-007 (гарантия
  process-level listener'а); `StepCompletionService` (TASK-012,
  ADR-005 — механизм завершения шага через tasklist); design.md
  §2/§3/§4.3/§7/§13 (NFR-04)/§14 (AC-01/AC-02/AC-06)/§15
  (R17–R19)

## Контекст

DELIVERY round-02: замечание пользователя — **«каждый шаг должен
останавливаться и ожидать продолжения по клику на состояние»**.

Диагноз (round-02, `02-development/round-02/plan.md`, корень B′,
подтверждено репродом): нормализация деплоя (TASK-012 + расширение
DEC-010) конвертирует в `userTask` **только `serviceTask`**. Прочие
task-узлы — plain `<bpmn:task>` (именно его рисует палитра
bpmn.io), `scriptTask`, `businessRuleTask`, `sendTask`, `manualTask`
— Camunda **автозавершает** при прохождении → такие шаги
«проскакивают» started→completed без ожидания клика. `receiveTask`
ждёт **сообщение** — message-инфраструктуры в движке нет (message-
API/корреляции не существуют), tasklist-задача не создаётся.

Ключевое ограничение механизма «закончить шаг» (TASK-012):
`StepCompletionService.completeStep` ищет шаг как **задачу tasklist**
(`taskService.createTaskQuery().taskDefinitionKey(...)` →
`taskService.complete(taskId)`). Задачу tasklist создаёт **только
`userTask`** → клик способен продолжить процесс **только на
`userTask`**. Любой task-узел, не конвертированный в `userTask`,
либо автозавершается (проскакивает), либо ждёт сообщение, которым
никто не пришлёт (зависает).

Вывод: требование DEC-011 достигается **только** тем, что при
нормализации деплоя **все** task-узлы, кроме `userTask`, становятся
`userTask`.

## Варианты

- **A — нормализация только plain `bpmn:task`** (то, что рисует
  палитра): отклонён — не закрывает требование «каждый шаг»:
  `scriptTask`/`businessRuleTask`/`sendTask`/`manualTask`/
  `receiveTask` продолжат проскакивать/зависать.
- **B — конверсия ВСЕХ элементов семейства `bpmn:Task` кроме
  `userTask` (принят, DEC-011)**: единый проход по модели, та же
  механика, что уже доказана для `serviceTask` (TASK-012); один
  wait-state-механизм для всех шагов; клик работает на любом шаге.
- **C — глобальные parse-listener'ы / signal-механика для
  автозавершаемых узлов** (завершать их через
  `runtimeService.signal` при клике): отклонён — `StepCompletionService`
  построен на tasklist-семантике (ADR-005 TASK-012), сигнал по
  execution — второй параллельный механизм завершения шага; сложнее,
  шире зона влияния; не нужен при B.

## Решение

`StepNormalizationService.normalize` (process-engine) — единый проход
по элементам семейства `bpmn:Task`: `model.getModelElementsByType(
Task.class)` (camunda moddle — **включая подтипы**; если семантика
API окажется другой — эквивалентно через `getModelElements()` +
`getType().isA("bpmn:task")`; фиксировать unit-кейсом T-10). Для
каждого элемента, **кроме `UserTask`**, — `replaceWithUserTask`
(общий код, обобщён с `ServiceTask` на `Task`; не копипаст):

1. **Перечень конвертируемых типов** (BPMN 2.0, наследники
   `bpmn:task` в camunda moddle — полный):
   - `Task` (plain `bpmn:task` — палитра bpmn.io «Task»);
   - `ServiceTask` (уже TASK-012 — нерегрессия обязательна);
   - `ScriptTask`;
   - `BusinessRuleTask`;
   - `SendTask`;
   - `ManualTask`;
   - `ReceiveTask` — **решение: конвертируется** (обоснование —
     «Граничные случаи»).
2. Новый `userTask` — с тем же `id`; копируются `name` и
   `documentation`; вставлен в тот же родитель на том же месте;
   in/out `sequenceFlow` и boundary-события переключены (id совпадает);
   **camunda-атрибуты реализаций** (`class`/`delegateExpression`/
   `expression`/`type`), **BPMN-специфичные атрибуты**
   (`script`, `implementation`/DMN, `messageRef`) и
   **extension-элементы узла** — **не переносятся** (правило
   DEC-001 TASK-012: «ручная» реализация не используется — единая
   стандартная реализация шага).
3. **Не трогать** (зафиксировано): `UserTask` (нативный wait-state —
   как есть); `CallActivity`, `SubProcess`, `AdHocSubProcess`,
   `ImplicitSubProcess`, `Transaction` — **не task-узлы**
   (контейнеры/вызов процесса); события, шлюзы, потоки. Шаги
   **внутри** контейнеров (embedded subprocess и т.п.) конвертируются
   тем же проходом — `getModelElementsByType` идёт по всей модели
   (как `serviceTask` в subprocess — кейс TASK-012).
4. **Байтовая идемпотентность расширена** (было: «без `serviceTask` и
   со всеми listener'ами»): модель **без task-узлов, требующих
   конверсии** (только `userTask`/не-task-элементы) **и** со всеми
   process-level listener'ами → исходные байты без пересериализации
   (условие `serviceTasks.isEmpty() && listenersAdded == 0` →
   `tasksToConvert.isEmpty() && listenersAdded == 0`).
5. **Обе точки деплоя** — без изменений (REST `ProcessService.
   deployProcess` + classpath-автодеплой `EngineDeployer` — общий
   `normalize`, ADR-007). DEBUG-лог: счётчик конвертированных узлов
   (по типам) + добавленных listener'ов (без PII).
6. `process-engine/pom.xml` — **0 изменений** (moddle-API —
   существующая зависимость).

## Граничные случаи

- **`ReceiveTask` — конвертируется** (решение). Обоснование:
  1. Механизм клика (TASK-012) работает только через tasklist —
     `receiveTask` не создаёт tasklist-задачу: процесс остановится
     на этом шаге, но клик вернёт 404 `ActiveStepNotFound` и
     **никогда** не продолжится (message-API в движке нет) —
     требование DEC-011 («ожидать продолжения **по клику**»)
     нарушено сильнее, чем при автозавершении (шаг не просто
     «проскочит» — процесс зависнет навсегда).
  2. Единый wait-state-механизм для всех шагов — намеренная
     семантика продукта (DEC-001 TASK-012): «шаг» = ожидание
     завершения пользователем.
  3. `messageRef` не переносится (правило п.2) — после конверсии
     узел — обычный шаг; семантика «точка входа по сообщению» в
     этом движке не существовала (сообщения не публикуются).
- **`CallActivity`** — **не трогать**: не task-узел; нативный
  wait-state на вызываемый процесс (ждёт завершения called-process);
  шаги **внутри** вызываемого процесса нормализуются в **его**
  деплое (тот же механизм).
- **`SubProcess`/`AdHocSubProcess`/`ImplicitSubProcess`/
  `Transaction`** — **не трогать**: контейнеры, не шаги; task-узлы
  **внутри** них конвертируются проходом по всей модели.
- **Узел без `id`** — moddle автогенерирует id при сериализации
  (как «процесс без id» в DEC-010); корреляция шага — по id.
- **Multi-instance** (`camunda:multiInstanceLoopCharacteristics`),
  camunda-атрибуты, прочие extension-элементы — не переносятся →
  единый wait-state шаг (R19; было то же для `serviceTask`).
- **Узел без `name`** — как сейчас (`handlesServiceTaskWithoutName`):
  `name = null` → отображение «! id» (R8).
- **Повторная нормализация** (идемпотентность): модель, где уже все
  шаги `userTask` и listener на месте → исходные байты (unit
  `serializationIsDeterministic` расширяется на все типы).

## Последствия

- **Требование «каждый шаг ждёт клик» (DEC-011)**: любой шаг любой
  задеплоенной модели — `userTask` → задача tasklist → клик
  `POST /tasks/{id}/complete-step` → `taskService.complete` →
  процесс продолжается; `PROCESS_COMPLETED` — ADR-007; финал
  `{completed, «ЗАВЕРШЕНО»}` гарантирован.
- **UI-редактор — без изменений**: пользователь рисует любые
  task-типы, бэк нормализует при деплое (GET/POST bpmn — контракт
  TASK-009 без изменений).
- **demo `sampleProcess` — без изменений** (`serviceTask` уже в
  перечне).
- **IT** (тестировщик, T-11): расширение
  `ProcessCompletionListenerGuaranteeIT`/`StandardStepDeploymentIT` —
  модели с plain `task`/`scriptTask`/`businessRuleTask`/`sendTask`/
  `manualTask`/`receiveTask` → нормализованы в `userTask`, каждый шаг
  ждёт клик, процесс доходит до `PROCESS_COMPLETED`; **нерегрессия
  TASK-012 (serviceTask-кейсы) — обязательна** (AC-06).
- **Нерегрессия**: поведение `serviceTask` — без изменений (тот же
  механизм, тот же результат); `userTask` — без изменений.
- **R17** (семантика `receiveTask`), **R18** (повторный редеплой:
  **все** определения с non-userTask task-узлами — включая
  отредеплоенные в round-02 — нужно перезагрузить ещё раз через UI),
  **R19** (потеря camunda-атрибутов/extension-элементов — правило
  DEC-001) — design §15.
- **Scope**: процесс-engine — только `StepNormalizationService` +
  unit-тесты (T-09/T-10); процесс-model, UI, gateway — **без
  изменений** в round-03.
