# Design: TASK-008 — передача задачи в процесс и проставление статуса из события движка (consumer), иконка «Запуск» в UI

- Роль: architect
- Раунд: 01 (ревизия дизайна **4**, цикл DELIVERY_REWORK round-07,
  основание DEC-012..DEC-016 + **DEC-019**; ревизия 4 не отменяет ревизию 3,
  а уточняет терминальное поведение по DEC-019)
- Ревизия: **4 (по DEC-019)** (2026-12-06)
- Входы: `00-intake/requirements.md` (FR-01..FR-07, NFR-01..NFR-06, AC-01..AC-07,
  доп. AC-08..AC-10), `00-intake/decisions.md` (DEC-001..**DEC-019**),
  `00-intake/questions.md` (Q-MGR-01..04), эталонные дизайны ревизий 1/2/3,
  `01-architecture/review.md` (round-01/02/04/06), `03-testing/round-05/questions-to-manager.md`
  (Q-TEST-02), код:
  `process-engine/src/main/java/net/tyt/process/engine/**`,
  `process-engine/src/main/resources/bpmn/sample-process.bpmn`,
  `process-model/src/main/java/net/tyt/process/model/**`.
- Статус: READY_FOR_DEVELOPMENT (по DEC-019; см. `step.json`)

## История ревизий

- **Ревизия 1** (2026-12-05): исходный дизайн. Реализует DEC-001..DEC-004.
  Новые ADR-001..006. Изменения локализуются в `process-engine` (расширение запуска +
  businessKey + событие завершения), `process-model` (Kafka-потребитель), `process-ui/frontend`
  (иконка «Запуск» + модал). `process-gateway` — без изменений. **Реализована и согласована
  (APPROVED_BY_USER); выявила на сдаче round-03 дефект, устранённый ревизией 2.**
- **Ревизия 2** (2026-12-05): **пересмотр по DEC-010** (замечание пользователя на сдаче round-03:
  «состояние после запуска не меняется; исключить повторный запуск; добавить колонку идентификатора
  процесса»). Добавляет: переходное состояние **«НЕ ОПРЕДЕЛЕНО»**, хранение `processInstanceId`/
  `processKey` на задаче, логика `launchable = state==initial && processInstanceId==null`,
  колонка «процесс» в UI, вторая ветка корреляции событий (по `processInstanceId`), новый
  эндпоинт обратной связи, разбор причины «статус не меняется» (§5.6). **Новый ADR-007.**
  **Дополнение ревизии 2:** debug-уровневое логирование получения и обработки событий
  (§9, ADR-008). **Реализована и согласована (APPROVED_BY_USER); выявила на live-проверке
  дефект (DEC-011/DEC-012), устранённый настоящей ревизией.**
- **Ревизия 3** (2026-12-06): **пересмотр по DEC-012** (замечание пользователя при live-проверке
  после DEC-011: «состояние задачи остаётся **«НЕ ОПРЕДЕЛЕНО»**»). Решение: **источник состояния
  задачи — поле `data.taskStatus` события** (processVariable `taskStatus`, публикуется
  process-engine в событии); если `taskStatus` не задан/пуст → состояние = **`"! " + taskDefinitionKey`**
  (идентификатор узла задачи). **Постоянное «НЕ ОПРЕДЕЛЕНО» как значение снимается** — состояние
  всегда = `taskStatus` (или fallback). **Новый ADR-009.** Решения ревизий 1/2 (ADR-001..008,
  DEC-001..011) сохраняются — переписывание задним числом запрещено; ревизия 3 их только
  уточняет/суперседирует в части источника состояния.
  **Финал ревизии 3 (DEC-013/014/015):** закрыты Q-ARCH-04/05, уточнены поведение на
  `PROCESS_COMPLETED`, источник `taskStatus` в демо-процессе и судьба устаревшей конфигурации.
  Требования к демо-статусу (DEC-013) выносят задание `taskStatus` в `sample-process.bpmn`
  **в scope** ревизии 3 (в ревизии «до финала» это было вне scope / вопросе).
  **Дополнение финала ревизии 3 (DEC-016, Q-TEST-02):** демо-процесс, построенный на ручном
  userTask, в live доходит только до `TASK_CREATED` (никто не завершает userTask). Решение:
  **заменить ручной userTask `sampleTask` на автоматически завершающийся шаг** (serviceTask),
  устанавливающий `taskStatus`; демо само доходит до `PROCESS_COMPLETED`; цепочка оказывается
  `STARTED → COMPLETED → PROCESS_COMPLETED` (task-уровневые `TASK_*` для serviceTask не
  публикуются — допустимо, см. ADR-010).
- **Ревизия 4** (2026-12-06): **пересмотр по DEC-019** (замечание пользователя на сдаче
  round-07): при получении события **`PROCESS_COMPLETED`** состояние задачи **всегда
  «ЗАВЕРШЕНО»**, **независимо от `data.taskStatus`**; фолбэк `! <taskDefinitionKey>` на
  завершении **не применяется**. Для **промежуточных** событий (STARTED/COMPLETED/TASK_*)
  источник состояния **остаётся `data.taskStatus`, при пустом — `! <key>`** (DEC-013/ADR-009
  сохраняется для не-терминальных событий). **Новая ревизия ADR-009 (терминальное поведение);
  ADR-010 (демо-цепочка) — без изменений.** Решения ревизий 1/2/3 сохраняются; ревизия 4
  уточняет только **условие формирования состояния на терминальном событии**.
  **Следствие:** в демо (`taskStatus` = «На согласовании», DEC-013/016) финальное состояние
  теперь **«ЗАВЕРШЕНО»** (а не «На согласовании»), как и ожидал пользователь в live.

---

## 1. Контекст и цели

`process-model` (8081) хранит задачи с историей состояний (Task + TaskState, начальное
«СОЗДАНА»), `process-engine` (8082, standalone-ядро Camunda 7.24) запускает процессы и
публикует CloudEvents-события в Kafka `task-events`, `process-gateway` (8080) маршрутизирует
`/api/v1/tasks/**` → model и `/api/v1/processes/**` → engine, `process-ui` — SPA (React+TS+Vite)
с разделами «Задачи»/«Процессы».

Ревизия 1 связала задачу с процессом по `businessKey` (== id задачи, processVariable `taskId`),
ревизия 2 добавила хранение `processInstanceId`/`processKey`, переходное «НЕ ОПРЕДЕЛЕНО»,
резервную корреляцию по `processInstanceId` и колонку «процесс». **По итогам live-проверки
после DEC-011 (fix Kafka в docker-compose) пользователь обнаружил:** состояние задачи
**остаётся «НЕ ОПРЕДЕЛЕНО»** (переходное состояние ревизии 2 зафиксировалось как постоянное —
процесс либо не публиковал события, либо маппинг не давал читаемого статуса).
Причина и устранение — §5.6. Далее (DEC-013/014/015) решено обеспечить **человекочитаемый
live-статус**: `taskStatus` задаётся в `sample-process.bpmn` (DEC-013), финальное состояние
на `PROCESS_COMPLETED` при пустых `taskStatus`/`taskDefinitionKey` = **«ЗАВЕРШЕНО»** (DEC-014),
устаревшая конфигурация `undefinedState`/`eventStateMapping` удаляется (DEC-015).

### Цели (DEC-001..004 + DEC-010 + DEC-012..DEC-015, FR-01..07, AC-01..10)

1. **FR-01/FR-02**: в списке задач вместо ручной смены статуса — **иконка «Запуск»**, доступная
   **только** для запускаемых задач.
2. **FR-03**: по клику — модал выбора процесса и запуск, **передавая задачу в процесс**
   (`businessKey = id задачи` + processVariable `taskId`) (DEC-002).
3. **FR-04**: статус задачи обновляется **из события движка** (Kafka-потребитель).
4. **FR-05**: ручная смена статуса в UI удаляется.
5. **FR-06/FR-07**: ошибки — в UI; после запуска список обновляется; статусы меняются по событиям.
6. **DEC-010/AC-08**: **исключить повторный запуск** — `launchable = state==initial &&
   processInstanceId==null`; после успешного запуска `processInstanceId`+`processKey`
   сохраняются на задаче; при повторной попытке — блокировка.
7. **AC-09 (в части DEC-012/014)**: состояние задачи корректно обновляется по событиям движка;
   **источник состояния — `data.taskStatus`** (processVariable `taskStatus`); при его
   отсутствии/пустоте — fallback `"! " + taskDefinitionKey`; при пустых `taskStatus` **и**
   `taskDefinitionKey` (процесс-уровневое `PROCESS_COMPLETED`) — состояние **«ЗАВЕРШЕНО»**.
   **Постоянное «НЕ ОПРЕДЕЛЕНО» снимается** — состояние всегда отражает `taskStatus`
   (или fallback).
8. **DEC-010/AC-10**: **колонка «процесс»** в UI: `processInstanceId` + `processKey`, при
   отсутствии процесса — `-`; данные из контракта process-model.
9. **DEC-013 (Q-ARCH-04, часть о live-статусе)**: задать processVariable `taskStatus`
   (например **«На согласовании»**) в `sample-process.bpmn` на автоматически завершающемся
   шаге (по DEC-016 — serviceTask `sampleTask`) — демо-статус человекочитаемый; fallback
   `! <key>` остаётся **только** для процессов/переменных, где `taskStatus` не задан.
10. **DEC-014 (Q-ARCH-04, часть о PROCESS_COMPLETED)**: при `PROCESS_COMPLETED` с пустыми
    `taskStatus` и `taskDefinitionKey` — состояние **«ЗАВЕРШЕНО»** (не `! null`, не сохранять
    предыдущее).
11. **DEC-015 (Q-ARCH-05)**: удалить устаревшие `process-model.task.undefined-state`
    и `event-state-mapping` (ADR-005). Источник состояния — `data.taskStatus`, fallback
    `! <key>`, `PROCESS_COMPLETED` → «ЗАВЕРШЕНО».
12. **DEC-016 (Q-TEST-02)**: демо-процесс должен **сам доходить до `PROCESS_COMPLETED`** —
    ручной `userTask` `sampleTask` заменяется на **автоматически завершающийся `serviceTask`**,
    устанавливающий `taskStatus`; цепочка `STARTED → COMPLETED → PROCESS_COMPLETED` видна в
    live; статус обновляется по `taskStatus`/fallback (ADR-010).
13. **DEC-019 (ревизия 4)**: при получении события **`PROCESS_COMPLETED`** состояние задачи
    **всегда «ЗАВЕРШЕНО»**, независимо от `data.taskStatus`; фолбэк `! <taskDefinitionKey>`
    на завершении **не применяется**. Для **промежуточных** событий (STARTED/COMPLETED/TASK_*)
    источник состояния **остаётся `data.taskStatus`, при пустом — `! <key>`** (DEC-013/ADR-009
    сохраняется для не-терминальных событий).

Стек/инфраструктура — **без изменений** (NFR-02): та же Camunda/Kafka/React; новых
UI-библиотек нет.

## 2. Границы решения и что вне scope

Входит (ревизия 3, финал):

- **process-engine** (изменяется):
  - `TaskEventPayload` — добавить поле `taskStatus` (из processVariable `taskStatus`; при
    отсутствии — `null`/пусто); заполнить `taskStatus` в **обоих** слушателях
    (node `TaskEventPublishingListener`, task `TaskEventPublishingTaskListener`) и в
    `ProcessCompletionListener`. Контракт запуска (`POST /api/v1/processes/{key}/start`,
    businessKey, переменная `taskId`) — **без изменений** (ADR-001/002, ревизия 1).
  - `bpmn/sample-process.bpmn` — **задать processVariable `taskStatus`** (например
    **«На согласовании»**) и **перевести ручной `userTask` `sampleTask` в автоматически
    завершающийся `serviceTask`** (DEC-013 + **DEC-016**): `taskStatus` устанавливается
    **до** публикующих слушателей (шаг `scriptTask` `setTaskStatus`), `sampleTask` сам
    доходит до конца узла и процесса → демо публикует `STARTED → COMPLETED →
    PROCESS_COMPLETED` (task-уровневые `TASK_CREATED`/`TASK_COMPLETED` для serviceTask
    не публикуются — допустимо, ADR-010).
- **process-model**: consumer/сервис — **состояние задачи зависит от типа события**
  (ревизия 4, **DEC-019**): если событие **`PROCESS_COMPLETED`** → состояние **всегда
  «ЗАВЕРШЕНО»** (независимо от `data.taskStatus`, без фолбэка `! <key>`); для **промежуточных**
  событий (STARTED/COMPLETED/TASK_*) — источник `data.taskStatus`; если `taskStatus` null/blank →
  `"! " + taskDefinitionKey`; при пустых обоих (для промежуточных недостижимо, т.к. node/task-
  события всегда несут `taskDefinitionKey`) → **«ЗАВЕРШЕНО»** (DEC-014 как защитный рубеж,
  суперседированный на терминальном событии веткой DEC-019). **Снятие постоянного
  «НЕ ОПРЕДЕЛЕНО»** и **удаление** `task.undefinedState` и `task.eventStateMapping`
  (DEC-015); `associateProcess` больше не append'ит «НЕ ОПРЕДЕЛЕНО». Логика `launchable`,
  корреляция, дедупликация — **сохраняются**.
- **process-ui/frontend**: **без изменений по существу** (ревизия 3 не меняет контракт DTO
  задачи — состояние остаётся строкой `state`, колонка «Состояние» отображает то, что
  записано потребителем из `taskStatus`/fallback). Колонка «процесс» — как в ревизии 2.
- **process-gateway**: **без изменений** (маршруты уже определены).

Вне scope (ревизия 3 — без изменений от ревизий 1/2):

- аутентификация/авторизация, отображение диаграмм/инстансов;
- другие разделы меню/функциональность задач;
- сторонние UI-библиотеки и иконочные наборы;
- переработка механизма событий движка (только расширение: `businessKey`, событие завершения,
  **поле `taskStatus`**);
- удаление `PUT /api/v1/tasks/{id}/state` (остаётся для обратной совместимости);
- маршрутизация gateway;
- иные BPMN-процессы (правка `sample-process.bpmn` — только демо; прочие BPMN вне scope —
  их `taskStatus` задаёт сам процесс, иначе действует fallback).

## 3. Компоненты и их ответственность

### 3.1 process-engine (порт 8082) — изменения ревизии 3 (финал)

| Класс/файл | Ответственность | Изменения в ревизии 3 |
|---|---|---|
| `event/TaskEventPayload` | record данных события | **+** компонент `String taskStatus` (процессная переменная `taskStatus`, nullable) — размещается **последним** (после `businessKey`) |
| `listener/TaskEventPublishingListener` | node-уровень (STARTED/COMPLETED) | **+** `taskStatus = (String) execution.getVariable("taskStatus")` в payload |
| `listener/TaskEventPublishingTaskListener` | task-уровень (TASK_CREATED/TASK_COMPLETED) | **+** `taskStatus = (String) delegateTask.getVariable("taskStatus")` в payload |
| `listener/ProcessCompletionListener` | process-level (PROCESS_COMPLETED) | **+** `taskStatus = (String) execution.getVariable("taskStatus")` в payload |
| `bpmn/sample-process.bpmn` | демо-процесс | **+ (DEC-013 + DEC-016)** задать processVariable `taskStatus` (например **«На согласовании»**) и **заменить ручной `userTask` `sampleTask` на автоматически завершающийся `serviceTask`** — демо само доходит до `PROCESS_COMPLETED` (см. §3.1.1) |

> Источник `taskStatus` — **processVariable `taskStatus`** (DEC-012). Значение задаётся/
> продвигается самим процессом (посредством BPMN/скриптов/сервисных задач); движок лишь
> читает переменную и кладёт её в событие. Если переменная не задана → `null` → потребитель
> применяет fallback (см. §5.5). **В `sample-process.bpmn` переменная устанавливается**
> (DEC-013: шаг `setTaskStatus` **перед** автоматически завершающимся `serviceTask`
> `sampleTask` по DEC-016) — в демо состояние будет человекочитаемым («На согласовании»)
> на **всех** событиях `STARTED`/`COMPLETED`/`PROCESS_COMPLETED`; fallback `! <key>`
> остаётся для прочих процессов/переменных, где `taskStatus` не задан.

### 3.1.1 Структура демо-BPMN — авто-прогресс процесса (DEC-016)

**Проблема (Q-TEST-02):** демо-процесс на ручном `userTask` `sampleTask` в live доходит
только до `TASK_CREATED` — никто не завершает userTask, поэтому `COMPLETED`,
`PROCESS_COMPLETED` не публикуются и задача «застревает» на промежуточном статусе.

**Решение (DEC-016):** ручной `userTask` заменяется на **автоматически завершающийся
шаг**; `taskStatus` ставится в процессе. Демо само доходит до `PROCESS_COMPLETED`.

Рекомендуемая структура `sample-process.bpmn` (два шага — для наглядности и гарантии
установки `taskStatus` **до** публикующего узла):

```xml
<process id="sampleProcess" name="Sample process (task event audit)" isExecutable="true"
         camunda:historyTimeToLive="30">
  <extensionElements>
    <!-- process-level: завершение процесса → PROCESS_COMPLETED (ADR-003) -->
    <camunda:executionListener event="end" delegateExpression="${processCompletionListener}"/>
  </extensionElements>
  <startEvent id="startEvent" name="Start"/>
  <sequenceFlow id="flow1" sourceRef="startEvent" targetRef="setTaskStatus"/>
  <!-- Шаг 1: задаём processVariable taskStatus ДО публикующего узла (DEC-013) -->
  <scriptTask id="setTaskStatus" name="Set task status (demo)" scriptFormat="groovy">
    <script>execution.setVariable('taskStatus', 'На согласовании')</script>
  </scriptTask>
  <sequenceFlow id="flow2" sourceRef="setTaskStatus" targetRef="sampleTask"/>
  <!-- Шаг 2: автоматически завершающийся шаг демо (DEC-016); сам доходит до конца узла и процесса -->
  <serviceTask id="sampleTask" name="Sample auto task (demo)"
               delegateExpression="${sampleAutoCompleteDelegate}">
    <extensionElements>
      <!-- node-уровень (вход/выход узла; работает и для user, и для service; FR-04) -->
      <camunda:executionListener event="start" delegateExpression="${taskEventPublishingListener}"/>
      <camunda:executionListener event="end" delegateExpression="${taskEventPublishingListener}"/>
      <!-- task-уровень (TASK_CREATED/TASK_COMPLETED) НЕ используется: только user/external;
           serviceTask их не публикует (DEC-016) -->
    </extensionElements>
  </serviceTask>
  <sequenceFlow id="flow3" sourceRef="sampleTask" targetRef="endEvent"/>
  <endEvent id="endEvent" name="End"/>
</process>
```

Новый компонент `process-engine`:

| Класс | Ответственность |
|---|---|
| `delegate/SampleAutoCompleteDelegate` | новый Spring-бин (`implements JavaDelegate`), **no-op** `execute(...)` — обеспечивает автоматическое завершение `serviceTask` `sampleTask` (узел входит и сразу выходит). Диапазон — только демо `sample-process.bpmn` (DEC-016). |

**Ключевые следствия (согласованы с ADR-003, DEC-013, DEC-014; ревизия 4 — DEC-019):**

- **`taskStatus` устанавливается на первом шаге (`setTaskStatus`)** — поэтому на промежуточных
  событиях `STARTED` (вход в `sampleTask`) и `COMPLETED` (выход) `data.taskStatus` непуст и
  человекочитаем («На согласовании») — **не** fallback `! sampleTask`.
- **`PROCESS_COMPLETED` → всегда «ЗАВЕРШЕНО»** (ревизия 4, **DEC-019**), **независимо** от
  `data.taskStatus` (в демо `taskStatus` = «На согласовании» — значение игнорируется на
  терминальном событии; фолбэк `! <key>` не применяется). Так демо завершается именно
  «ЗАВЕРШЕНО», как ожидал пользователь в live.
- **Порядок событий для демо — 3 события:** `STARTED → COMPLETED → PROCESS_COMPLETED`
  (вместо 5 при userTask). `TASK_CREATED`/`TASK_COMPLETED` **не публикуются** — task-уровневые
  `TaskListener` срабатывают только на user/external task; для serviceTask это корректно и
  ожидаемо (FR-04 покрывается node-уровнем `STARTED`/`COMPLETED`). Цепочка видна в live
  (AC-04) и завершается `PROCESS_COMPLETED` (ADR-003).
- **`taskDefinitionKey`** на node-событиях остаётся `sampleTask`; на `PROCESS_COMPLETED` —
  `null` (ADR-003). `taskId` — `null` на node-/process-уровне (DEC-018), корреляция — по
  `businessKey` (ADR-002).
- **Обратная совместимость события:** тип `TaskEvent`/контракт `data` не меняются;
  добавляется только поле `taskStatus` (ревизия 3). Количество событий демо меняется
  (5 → 3) — это изменение **демо-процесса**, а не контракта движка; прочие user/external
  процессы при необходимости по-прежнему публикуют `TASK_*` (слушатель
  `TaskEventPublishingTaskListener` сохранён).
- **Альтернатива (отклонена):** один узел `sampleTask`, где `taskStatus` ставит первый
  `executionListener event="start"` (скрипт) перед публикующим. Менее явно; при равенстве
  предпочтена двухшаговая структура из-за читаемости и простоты проверки в IT.

### 3.2 process-model (порт 8081) — изменения ревизии 3 (финал)

| Класс/файл | Ответственность | Изменения в ревизии 3 |
|---|---|---|
| `event/TaskEventPayload` | зеркало контракта движка | **+** компонент `String taskStatus` (nullable) — зеркало поля движка |
| `service/TaskEventService` | применение события к задаче | **источник состояния переопределён (ревизия 4, DEC-019):** `stateText = (eventType == PROCESS_COMPLETED) ? "ЗАВЕРШЕНО" : (taskStatus не пуст ? taskStatus : (taskDefinitionKey не пуст ? "! " + taskDefinitionKey : "ЗАВЕРШЕНО"))`; **условие терминального «ЗАВЕРШЕНО» теперь безусловное по `eventType`, а не по пустоте `taskStatus`/`taskDefinitionKey`**; `stateTextFor` принимает `eventType`; **удаляется** `undefinedState`; `eventStateMapping` **удаляется** (DEC-015, суперседирован); `applyProcessEvent` принимает `taskStatus`, `taskDefinitionKey` и `eventType` |
| `kafka/TaskEventConsumer` | потребитель | **+** чтение `data.taskStatus`/`data.taskDefinitionKey`, передача в `applyProcessEvent`; **+** DEBUG-лог с `taskStatus` (ADR-008, §9.1) |
| `TaskProperties` (`task`) | конфигурация | **-** `task.undefinedState` (значение «НЕ ОПРЕДЕЛЕНО» снимается, DEC-012); **-** `task.eventStateMapping` (**удалён полностью**, DEC-015, ADR-005 суперседирован) |
| `service/TaskService.associateProcess` | обратная связь | **-** `undefinedState`-append (append «НЕ ОПРЕДЕЛЕНО» удаляется); остается установка `processInstanceId`/`processKey` + guard 409; состояние после старта — до первого события остаётся предыдущим («СОЗДАНА») — см. §5.6 |
| `controller/TaskController`, `exception/*` | REST | без изменений (эндпоинт `POST /api/v1/tasks/{id}/process` сохраняется, 409-guard сохраняется) |

### 3.3 process-ui/frontend — без изменений (ревизия 3)

Контракт DTO задачи не меняется (состояние — строка `state`); колонка «Состояние» отображает
записанное потребителем значение (из `taskStatus`/fallback). Колонка «процесс» (AC-10),
иконка по `task.launchable` (AC-01/DEC-008), модал и обратная связь `POST /api/v1/tasks/{id}/process`
— как в ревизии 2. `types/task.ts`, `tasksApi.ts`, `LaunchControl.tsx`, `TaskListView.tsx`,
`LaunchProcessModal.tsx`, `App.tsx` **не требуют правок** в ревизии 3.

## 4. API-контракт

### 4.1 process-engine — расширение запуска (ADR-001) — без изменений (ревизия 1)

`POST /api/v1/processes/{processKey}/start`, опц. тело `StartProcessRequest { taskId }` →
`202` `StartProcessResponse(processInstanceId)`. Ревизия 1.

### 4.2 process-engine — контракт события (ревизия 3, ADR-009)

CloudEvents-событие в topic `task-events` (structured, `data` — `TaskEventPayload`).
**Добавляется поле `taskStatus`** (после `businessKey`):

```json
{
  "specversion": "1.0",
  "id": "...",
  "type": "net.tyt.process.task.started",
  "subject": "<processInstanceId>:<taskDefinitionKey>",
  "time": "...",
  "data": {
    "processInstanceId": "9f8fad5b-...",
    "taskId": null,
    "taskDefinitionKey": "sampleTask",
    "eventType": "STARTED",
    "timestamp": "...",
    "businessKey": "0f8fad5b-...",
    "taskStatus": "На согласовании"
  }
}
```

| Поле `data` | Тип | Nullable | Семантика (ревизия 3) |
|---|---|---|---|
| `businessKey` | String | да | == id доменной задачи (processVariable `taskId`) — корреляция (ADR-002) |
| **`taskStatus`** | String | **да** | **processVariable `taskStatus`** (DEC-012) — **основной источник состояния задачи**; `null`/пусто, если переменная не задана. В `sample-process.bpmn` задан (DEC-013) — непуст, напр. «На согласовании» |
| `taskId`, `taskDefinitionKey`, `eventType`, `timestamp`, `processInstanceId` | — | — | как в ревизиях 1/2 (`taskDefinitionKey` — на node-/task-уровне, `null` на process-уровне) |

**Обратная совместимость (NFR-05):** добавление нового nullable-поля в `data` — расширение
контракта событий; существующие поля не изменяются. Потребитель (process-model) для
толерантности к отсутствию поля читает `taskStatus` как nullable.

### 4.3 process-model — DTO задачи (ревизия 2, без изменений от ревизии 3)

`dto/Task` (record), `launchable` (boxed `Boolean`, DEC-009), `processKey`/`processInstanceId`
(nullable) — как в ревизии 2. Поле `state` — **строка** (открытое множество, DEC-005);
ревизия 3 меняет **происхождение** значения `state`, но не контракт DTO.

### 4.4 process-model — эндпоинт обратной связи (ревизия 2/3, ADR-007)

`POST /api/v1/tasks/{id}/process` (приём `TaskProcessLink {processKey, processInstanceId}`) →
`200` `dto.Task`; ошибки 404/400/409 — без изменений. **Изменение ревизии 3:** при привязке
**не** добавляется запись состояния «НЕ ОПРЕДЕЛЕНО» (значение снято); записываются только
`processInstanceId`/`processKey`. Состояние задачи после старта остаётся предыдущим
(«СОЗДАНА») до прихода первого события — см. §5.6.

### 4.5 process-model — контракт состояний (без изменений пути)

`GET /tasks/{id}/state`, `GET /tasks/{id}/history`, `PUT /tasks/{id}/state` — без изменений.
`dto.TaskState` — без новых полей.

## 5. Событийная модель (тема, формат, корреляция, дедупликация, идемпотентность, состояние)

### 5.1 Тема и формат — без изменений

Topic `task-events`, CloudEvents v1.0.1 structured (`application/cloudevents+json`).

### 5.2 Типы событий — без изменений (ревизия 1)

`STARTED`, `COMPLETED`, `TASK_CREATED`, `TASK_COMPLETED`, `PROCESS_COMPLETED`.
`data.businessKey` == id доменной задачи (processVariable `taskId`). **Ревизия 3** добавляет
`data.taskStatus` (processVariable `taskStatus`, в демо задан в BPMN — DEC-013).
**DEC-016:** типы событий не меняются, но **демо-процесс (`sampleProcess`) теперь публикует
только `STARTED`/`COMPLETED`/`PROCESS_COMPLETED`** — `TASK_*` (только для user/external)
в демо не публикуются (переход на serviceTask); `TASK_*` остаются доступными для прочих
user/external процессов.

### 5.3 Корреляция с задачей (ADR-002 + ADR-007) — без изменений

- **Основная ветка:** корреляция по `data.businessKey` == id задачи (DEC-003).
- **Резервная ветка (ревизия 2, ADR-007):** если `businessKey` не разрешился — найти задачу
  по `data.processInstanceId`, сопоставленному с сохранённым на задаче `task.processInstanceId`.
  Порядок: `businessKey` → `processInstanceId`; иначе `WARN`+ack.

### 5.4 Дедупликация / идемпотентность — без изменений

`CloudEvent.id` → `TaskState.sourceEventId`, `UNIQUE (task_id, seq)`, `@Transactional`,
`DataIntegrityViolationException` → ERROR-лог (один потребитель на партицию).

### 5.5 Маппинг «событие → состояние» (ревизия 4, DEC-012/014/015 + **DEC-019**) — **ПЕРЕОПРЕДЕЛЁН**

**Новая логика** состояния задачи (ревизия 4 — **зависит от типа события**; источник для
промежуточных — `data.taskStatus`):

```
stateText =
    (eventType == PROCESS_COMPLETED)                        → "ЗАВЕРШЕНО"    // DEC-019: БЕЗУСЛОВНО,
                                                                независимо от data.taskStatus
                                                                и без фолбэка ! <key>
    : (taskStatus != null && !taskStatus.isBlank())          → taskStatus     // DEC-012: из processVariable taskStatus;
                                                                только для не-терминальных событий
    : (taskDefinitionKey != null && !taskDefinitionKey.isBlank()) → "! " + taskDefinitionKey
                                                                             // DEC-012: fallback: ! <идентификатор узла>
    :                                                         → "ЗАВЕРШЕНО"    // DEC-014 (защитный рубеж): для не-терминальных
                                                                 // практически недостижимо (node/task-события
                                                                 // всегда несут taskDefinitionKey)
```

> **Ревизия 4 (DEC-019):** ветка `PROCESS_COMPLETED → «ЗАВЕРШЕНО»` становится **безусловной по
> типу события** и **больше не зависит** от пустоты `taskStatus`/`taskDefinitionKey`. Ветка
> «ЗАВЕРШЕНО» как защитный рубеж (DEC-014) сохраняется только для не-терминальных событий,
> но на них не достигается (node/task-события несут `taskDefinitionKey`). **`stateTextFor`
> теперь принимает `eventType`** (сигнатура расширяется первым аргументом).

| `eventType` | `data.taskStatus` | Значение `state` | Обоснование |
|---|---|---|---|
| **`PROCESS_COMPLETED`** | любой (непуст/пуст/`null`) | **«ЗАВЕРШЕНО»** | **DEC-019:** терминальное событие всегда «ЗАВЕРШЕНО», независимо от `taskStatus`; фолбэк `! <key>` не применяется |
| `STARTED`/`COMPLETED`/`TASK_*` | не пуст | `taskStatus` | источник состояния — processVariable `taskStatus` (DEC-012) для не-терминальных событий |
| `STARTED`/`COMPLETED`/`TASK_*` | пуст/`null`, `taskDefinitionKey` есть | `"! " + taskDefinitionKey` | fallback (DEC-012): идентификатор узла задачи (напр. `! sampleTask`) |
| `STARTED`/`COMPLETED`/`TASK_*` | пуст/`null`, `taskDefinitionKey` `null` | **«ЗАВЕРШЕНО»** | **DEC-014** (защитный рубеж): недостижимо — node/task-события всегда несут `taskDefinitionKey` (ADR-003) |

**Ключевые следствия (DEC-012/014/015 + DEC-019):**

- **«НЕ ОПРЕДЕЛЕНО» как постоянное значение снимается.** `taskProperties.undefinedState`
  (default `НЕ ОПРЕДЕЛЕНО`) **удаляется**; `associateProcess` и `stateTextFor` больше
  **не** используют `undefinedState`.
- **`eventStateMapping` (ADR-005) **удалён полностью** (DEC-015)** — состояние теперь
  всегда из `taskStatus` / fallback `! <key>` / «ЗАВЕРШЕНО»; ключ не читается из
  `application.yml` (см. §8.2).
- **`PROCESS_COMPLETED` → «ЗАВЕРШЕНО» безусловно** (DEC-019): финальное состояние всегда
  осмысленно («ЗАВЕРШЕНО»), независимо от того, задал ли процесс `taskStatus`. Это
  **меняет поведение демо**: на `PROCESS_COMPLETED` `taskStatus` «На согласовании»
  **игнорируется** → финал «ЗАВЕРШЕНО» (в ревизии 3 было «На согласовании»).
- **Промежуточные события — без изменений от ревизии 3** (DEC-013/ADR-009): `taskStatus`,
  при пустом — `! <key>`.
- Состояния хранятся как **открытые строки** (DEC-005) — `taskStatus`/`! <key>`/«ЗАВЕРШЕНО»
  не образует enum; UI отображает строку как есть.

**Обратная связь `associateProcess` (ревизия 3):** при старте **не** создаётся запись
состояния — задача остаётся в текущем состоянии («СОЗДАНА») до прихода первого события.
Это осознанно: состояние всегда отражает `taskStatus` (событие), а не синтетическое
переходное значение.

> **Примечание о взаимосвязи DEC-013/DEC-014 и DEC-019.** В `sample-process.bpmn` `taskStatus`
> задан шагом `setTaskStatus` и сохраняется до конца процесса, поэтому на
> `PROCESS_COMPLETED` он, как правило, непуст → в ревизии 3 финальное состояние = «На
> согласовании». **DEC-019 меняет это**: на `PROCESS_COMPLETED` значение `taskStatus`
> **игнорируется** → финальное состояние **«ЗАВЕРШЕНО»**. Это согласуется с ожиданием
> пользователя в live (демо всегда завершается «ЗАВЕРШЕНО»), а «На согласовании» остаётся
> на промежуточных событиях (`STARTED`/`COMPLETED`).

### 5.6 Причина «состояние остаётся НЕ ОПРЕДЕЛЕНО» (ревизия 3, DEC-012) — уточнена

Ревизия 2 (DEC-010) ввела переходное «НЕ ОПРЕДЕЛЕНО» для `COMPLETED`/`TASK_COMPLETED` и в
`associateProcess`. При live-проверке после DEC-011 (fix Kafka) **состояние осталось
«НЕ ОПРЕДЕЛЕНО»**: для процесса с единственным user-task события идут практически пачкой
(`STARTED → TASK_CREATED → TASK_COMPLETED → COMPLETED → PROCESS_COMPLETED`), а маппинг ревизии 2
переводил `COMPLETED`/`TASK_COMPLETED` в «НЕ ОПРЕДЕЛЕНО» — при этом `eventStateMapping` (пустой,
default = имя `eventType`) не давал человекочитаемого статуса, и **визуально** задача
«застряла» на «НЕ ОПРЕДЕЛЕНО». Дополнительно: параметр состояния не был связан с фактическим
процессом (ни одна переменная процесса не несла «смыслового» статуса).

**Исправление (DEC-012/013/014/015):**
1. **Источник состояния — `data.taskStatus`** (processVariable `taskStatus`). Состояние
   задачи теперь напрямую отражает то, что задаёт процесс, а не вычисляется из `eventType`
   и не подменяется синтетическим «НЕ ОПРЕДЕЛЕНО».
2. **Fallback `"! " + taskDefinitionKey`** — если переменная не задана, состояние
   остаётся информативным (идентификатор узла).
3. **Снятие «НЕ ОПРЕДЕЛЕНО»** как константы и **удаление `undefinedState`/`eventStateMapping`**
   (DEC-015) — устраняет «залипание» и мёртвую конфигурацию.
4. **«ЗАВЕРШЕНО» на `PROCESS_COMPLETED`** при пустых `taskStatus`/`taskDefinitionKey`
   (DEC-014) — осмысленное финальное состояние вместо `! null`.
5. **`taskStatus` задан в `sample-process.bpmn`** (DEC-013) — промежуточный демо-статус
   человекочитаемый, в демо на `STARTED`/`COMPLETED` состояние = «На согласовании»
   (а не fallback `! sampleTask`).
6. **DEC-016: демо-процесс больше не «застревает»** — ручной `userTask` заменён
   автоматически завершающимся `serviceTask`, поэтому в live публикуются `STARTED →
   COMPLETED → PROCESS_COMPLETED` (а не только `STARTED → TASK_CREATED`); статус доходит
   до финального без ручного шага (Q-TEST-02, ADR-010).
7. **DEC-019 (ревизия 4): терминальный «ЗАВЕРШЕНО» безусловен** — на `PROCESS_COMPLETED`
   состояние всегда «ЗАВЕРШЕНО» (независимо от `taskStatus`), поэтому финал демо — именно
   «ЗАВЕРШЕНО», а не «На согласовании». Промежуточные события — без изменений.

### 5.7 Порядок событий — обновлён (DEC-016; ревизия 4 — DEC-019)

Для **демо-процесса `sampleProcess`** (после перехода на автоматически завершающийся
`serviceTask` `sampleTask`):

```
STARTED → COMPLETED → PROCESS_COMPLETED        (3 события; task-уровневые TASK_* не публикуются)
```

Для **user/external-процесса** (если используется `TaskEventPublishingTaskListener`) порядок
остаётся прежним (5 событий): `STARTED → TASK_CREATED → TASK_COMPLETED → COMPLETED →
PROCESS_COMPLETED`. **Промежуточные события** (STARTED/COMPLETED/TASK_*) — состояние =
`taskStatus` (в демо «На согласовании», задан в `setTaskStatus`, DEC-013) либо fallback
`! <key>`; **терминальное `PROCESS_COMPLETED` — всегда «ЗАВЕРШЕНО»** (DEC-019, ревизия 4),
независимо от `taskStatus`. Для демо статус: «На согласовании» → «На согласовании» →
**«ЗАВЕРШЕНО»**.

## 6. Модель данных, миграции, транзакционные границы

### 6.1 process-model — ревизия 2/3

- `domain/Task` — два nullable-поля (`processInstanceId`, `processKey`) — **без изменений** (ревизия 2).
- `domain/TaskState` — без изменений (состояние — открытая строка; **смена происхождения**
  значения не требует изменения схемы: `state` VARCHAR(100) вмещает `taskStatus`/`! <key>`/«ЗАВЕРШЕНО»).
- Схема — Hibernate `ddl-auto=update`; **ревизия 3 не добавляет колонок** (только смена
  логики) — миграций не требуется.
- **Транзакционные границы:**
  - `associateProcess` — `@Transactional` (write): проверка задачи + guard `processInstanceId==null`
    (иначе 409) + установка полей. **Append состояния (undefinedState) удалён** (DEC-012/015).
  - `applyProcessEvent` — `@Transactional` (write): дедупликация + проверка задачи + append
    состояния (`taskStatus`/`! <key>`/«ЗАВЕРШЕНО») + (опц.) запись `processInstanceId` при `null` — без изменений.

### 6.2 process-engine — без изменений схемы

Собственная персистентность Camunda (`ACT_*`); добавление поля в событие и правка
`sample-process.bpmn` (переменная `taskStatus`, DEC-013) не требуют миграций.

## 7. Безопасность и разграничение доступа — без изменений

Аутентификация/авторизация — вне scope; доступ через `process-gateway` same-origin без CORS
(NFR-03); секретов нет (NFR-04); логи без PII и секретов (в т.ч. `taskStatus` — как строковый
статус, без чувствительных данных).

## 8. Конфигурация и секреты

### 8.1 process-engine — без изменений конфигурации

Добавление `taskStatus` и правка `sample-process.bpmn` (DEC-013) — кодовая правка, конфигурация
не меняется.

### 8.2 process-model — `application.yml` (ревизия 3, финал)

```yaml
process-model:
  kafka:
    topic: task-events
  task:
    initial-state: "СОЗДАНА"      # без изменений (DEC-005/DEC-008)
    # event-state-mapping: {}     # УДАЛЕНО (DEC-015, ADR-005 суперседирован ADR-009):
    #                              # источник состояния — taskStatus, а не eventType.
    # undefined-state: ...        # УДАЛЕНО (DEC-012/DEC-015): «НЕ ОПРЕДЕЛЕНО» как значение
    #                              # снято. Состояние = taskStatus | fallback "! <key>"
    #                              # | PROCESS_COMPLETED → «ЗАВЕРШЕНО» (DEC-014).

# ADR-008: debug-логирование приёма/обработки событий (по умолчанию DEBUG выключен — INFO).
logging:
  level:
    net.tyt.process.model.kafka: INFO
    net.tyt.process.model.service: INFO
```

> **DEC-015:** ключи `process-model.task.event-state-mapping` и `process-model.task.undefined-state`
> **удаляются из конфигурации и из `@ConfigurationProperties`** (поля `TaskProperties`
> удаляются). Внешние переменные окружения, ссылающиеся на удалённые ключи, в рамках
> локального контура не поддерживаются (см. риски §14).

`spring.kafka.*` (consumer) — без изменений от ревизии 1. Секретов нет; переопределение
переменными окружения (`PROCESS_MODEL_TASK_INITIAL_STATE`, `LOGGING_LEVEL_*` и др.).

### 8.3 process-ui — без изменений (NFR-02).

## 9. Наблюдаемость

`process-model`: `/actuator/health`, `/actuator/info`; метрики Micrometer; логи — потребитель
(INFO применение события с taskId/eventType/seq; WARN пропуски с причиной: businessKey null /
не-UUID / задача не найдена / не совпал processInstanceId), сервис — INFO при `associateProcess`
(без PII). `process-engine` — без изменений. UI — ошибки в модале.

### 9.1 Debug-логирование получения и обработки событий (ревизия 2, ADR-008) — ревизия 3 дополняет

Вводится **debug-уровневое логирование** в process-model (уровень `DEBUG` по умолчанию
выключен — INFO, включается по требованию через `logging.level.<package>`).

**Ревизия 3 (DEC-012) — добавить `taskStatus` и `taskDefinitionKey` в debug-лог:**

- **`kafka/TaskEventConsumer` (приём события, package `net.tyt.process.model.kafka`):**
  DEBUG при приёме сырого сообщения (topic/partition/offset, `data.eventType`,
  `data.businessKey`, `data.processInstanceId`, **`data.taskStatus`**, `data.taskDefinitionKey`,
  `cloudEvent.id`/`type`); DEBUG по итогу корреляции (какая ветка сработала / причина пропуска).
- **`service/TaskEventService.applyProcessEvent` (package `net.tyt.process.model.service`):**
  DEBUG при применении: `taskId`, `eventType`, `sourceEventId`, `seq`, `businessKey`,
  `processInstanceId`, **`taskStatus`**, `taskDefinitionKey` → **итоговое состояние**
  (прошлое → новое: `taskStatus`/`! <key>`/«ЗАВЕРШЕНО») или причина пропуска/дедупликации.
  DEBUG при дедупликации (повтор `sourceEventId` → skip).

Поля — без PII и секретов (NFR-04). Критерии: DEBUG-лог пишется при приёме/обработке каждого
события (в т.ч. при пропуске); `logging.level.*=INFO` убирает логи без изменения поведения.

## 10. Нефункциональные требования — как достигаются

Как в ревизиях 1/2 (NFR-01..NFR-06). Ревизия 3: **не добавляет новых зависимостей** (NFR-02);
контракт события расширяется добавочным nullable-полем `taskStatus` (обратная совместимость,
NFR-05); контракт DTO задачи не меняется; изменения локализованы в `process-engine` +
`process-model` (NFR-05); **удаление** `undefinedState`/`eventStateMapping` из конфигурации —
не API-разрыв (по умолчанию `state` вычисляется из `taskStatus`/`! <key>`/«ЗАВЕРШЕНО»);
пути относительные (NFR-03); debug-лог (§9.1) без PII (NFR-04), по умолчанию выключен.

## 11. Критерии приёмки — способ проверки

| AC | Способ проверки (ревизия 4) |
|---|---|
| AC-01 | Разбор `LaunchControl`/`TaskListView`: иконка по `task.launchable`; `npm run build` |
| AC-02 | Ручной + разбор модала; `listProcesses()`; `npm run build` |
| AC-03 | IT движка (ревизия 1): `start` с `taskId` → 202 + businessKey/переменная; UI передаёт id задачи |
| AC-04 | IT потребителя (`@EmbeddedKafka`, end-to-end) + IT движка: демо-процесс сам доходит до `PROCESS_COMPLETED` (DEC-016), цепочка `STARTED → COMPLETED → PROCESS_COMPLETED`; **промежуточные** статусы из `data.taskStatus` («На согласовании»); при пустом → `! <taskDefinitionKey>`; **финал `PROCESS_COMPLETED` → всегда «ЗАВЕРШЕНО»** (DEC-019) |
| AC-05 | Ручной + разбор: нет `StateChangeControl`; `changeState` не вызывается; список без регресса; `npm run build` |
| AC-06 | `./mvnw -B verify` BUILD SUCCESS; существующие IT не регрессируют; `start` без тела → 202 |
| AC-07 | Ручной: ошибки запуска/обработки → `ApiError.message` в модале, модал не закрывается |
| **AC-08** | IT/юнит process-model: `POST /api/v1/tasks/{id}/process` → 200, поля записаны, `launchable` → false; повторный `POST` → 409; `launchable = state==initial && processInstanceId==null` |
| **AC-09** *(переопределён DEC-012/014 + DEC-019)* | IT потребителя (ревизия 4): **не-терминальное** событие с непустым `data.taskStatus` → состояние = `taskStatus`; с пустым `taskStatus` + `taskDefinitionKey` → `! <key>`; **при `PROCESS_COMPLETED` → состояние = «ЗАВЕРШЕНО» независимо от `data.taskStatus`** (в т.ч. когда `taskStatus` непуст); **нет постоянного «НЕ ОПРЕДЕЛЕНО»**; `associateProcess` не создаёт запись «НЕ ОПРЕДЕЛЕНО». Проверка `history`/`state` |
| **AC-10** | Ручной + контракт: `types/task.ts` поля процесса; колонка «процесс»; `npm run build`; данные из контракта process-model |

> **Замечание по AC-09:** ревизия 2 трактовала AC-09 как «переходное НЕ ОПРЕДЕЛЕНО»;
> ревизия 3 (DEC-012/014) переопределяет его: состояние = `taskStatus` | fallback `! <key>`
> | `PROCESS_COMPLETED` → «ЗАВЕРШЕНО» (при пустых `taskStatus`/`taskDefinitionKey`);
> постоянное «НЕ ОПРЕДЕЛЕНО» снято. **Ревизия 4 (DEC-019)** сужает условие терминального
> «ЗАВЕРШЕНО»: оно теперь **безусловно при `PROCESS_COMPLETED`** (не зависит от пустоты
> `taskStatus`); промежуточные события — без изменений (DEC-013/ADR-009). Это уточнение
> решения пользователем.

## 12. Трассировка требований

| Требование | Где | ADR | Задачи |
|---|---|---|---|
| FR-01/FR-02 | §3.3, §11 | ADR-006 | T-11 (rev1) |
| FR-03 | §4.1, §3.3 | ADR-001, ADR-006 | T-01..T-03 (rev1), T-10 (rev1) |
| FR-04 | §5, §6.1 | ADR-002..005, ADR-009 | T-01..T-10 (rev1), **T-21..T-24 (rev3)** |
| FR-05 | §3.3 | ADR-006 | T-10 (rev1) |
| FR-06/FR-07 | §3.3, §9 | ADR-006 | T-10 (rev1) |
| AC-08 | §4.4, §5.5, §6.1 | ADR-007 | T-13..T-16 (rev2) |
| **AC-09** | §5.5, §4.4 | **ADR-009** (переопределяет ADR-007; ревизия 4 — терминальное поведение по DEC-019) | **T-21..T-24 (rev3/4)** |
| AC-10 | §4.3, §3.3 | ADR-007 | T-17..T-19 (rev2) |
| NFR-01..06 | §10 | — | все |
| AC-01..AC-07 | §11 | — | T-01..T-12 (rev1) |
| DEC-013 (человекочитаемый live-статус) | §3.1, §4.2, §5.7 | ADR-009 | **T-21, T-24 (rev3)** |
| DEC-014 (PROCESS_COMPLETED → «ЗАВЕРШЕНО») | §5.5 | ADR-009 | **T-23 (rev3)** |
| DEC-015 (удаление `undefinedState`/`eventStateMapping`) | §8.2, §3.2 | ADR-009 | **T-23 (rev3)** |
| DEC-016 (авто-прогресс демо: userTask → serviceTask + `taskStatus`) | §3.1.1, §5.7 | **ADR-010** | **T-24 (rev3)** |
| **DEC-019 (PROCESS_COMPLETED → всегда «ЗАВЕРШЕНО», без фолбэка `! <key>`)** | §5.5, §5.6, §5.7 | **ADR-009 (ревизия 4)** | **T-22/T-23 (rev4)**, IT `TaskEventConsumerIT` |

## 13. ADR

| ADR | Тема | Статус |
|---|---|---|
| ADR-001 | Расширение запуска: `businessKey = id` + processVariable `taskId`; опц. тело | Accepted (rev1) |
| ADR-002 | Корреляция события↔задача через `businessKey` | Accepted (rev1), расширен ADR-007 |
| ADR-003 | Детекция завершения процесса → `PROCESS_COMPLETED` | Accepted (rev1) |
| ADR-004 | Kafka-потребитель в process-model | Accepted (rev1) |
| ADR-005 | Маппинг «событие→состояние»: конфигурируемый, default = eventType | **Superseded (ADR-009 / DEC-015) — удалён** |
| ADR-006 | UI: иконка «Запуск» + модал вместо инлайн-редактора | Accepted (rev1) |
| ADR-007 | Хранение `processInstanceId`/`processKey`; переходное «НЕ ОПРЕДЕЛЕНО»; `launchable`; резервная корреляция | Accepted (rev2), **частично суперседирован ADR-009 (снятие «НЕ ОПРЕДЕЛЕНО»)** |
| ADR-008 | Debug-логирование приёма/обработки событий | Accepted (rev2) |
| **ADR-009** | **Источник состояния задачи — `data.taskStatus` (processVariable `taskStatus`) + fallback `"! " + taskDefinitionKey` + «ЗАВЕРШЕНО» (DEC-014); снятие постоянного «НЕ ОПРЕДЕЛЕНО», удаление `undefinedState`/`eventStateMapping` (DEC-015); задание `taskStatus` в `sample-process.bpmn` (DEC-013)** | **Accepted (rev3, финал)** |
| **ADR-010** | **Авто-прогресс демо-процесса (DEC-016): ручной `userTask` `sampleTask` → автоматически завершающийся `serviceTask` + шаг `setTaskStatus`; цепочка `STARTED → COMPLETED → PROCESS_COMPLETED`; task-уровневые `TASK_*` в демо не публикуются** | **Accepted (rev3, финал — DEC-016)** |

## 14. Риски и снижение

| Риск | Влияние | Снижение |
|---|---|---|
| **`taskStatus` в `sample-process.bpmn` задан** (DEC-013) — но переменная вводится новым механизмом (скрипт-шаг `setTaskStatus`) | Требует корректного порядка: `taskStatus` должен быть установлен **до** публикующих слушателей, иначе `data.taskStatus` будет пуст (fallback) | Реализация по ADR-009/ADR-010: в `sample-process.bpmn` добавить `scriptTask` `setTaskStatus` (напр. скрипт `execution.setVariable("taskStatus", "На согласовании")`) **перед** `serviceTask` `sampleTask`; проверка в IT движка (T-24) — `data.taskStatus` непуст на всех событиях |
| **Переход демо на `serviceTask` (DEC-016) сокращает число событий демо с 5 до 3** (`TASK_*` не публикуются для serviceTask) | Контракт IT движка, ожидавший 5 событий, перестаёт соответствовать демо; TE/контрактный тест может фейлиться | Сознательное следствие DEC-016 (AGENTS: демо должно само доходить до `PROCESS_COMPLETED`); обновить IT движка/потребителя на цепочку `STARTED → COMPLETED → PROCESS_COMPLETED` (зона тестировщика — T-24/IT); `TASK_*` остаются для user/external процессов (слушатель `TaskEventPublishingTaskListener` сохранён) |
| Демо-статус «На согласовании» на автозавершающемся шаге семантически условен | Пользователь может ожидать терминальную метку «ЗАВЕРШЕНО» | По DEC-013 задаётся человекочитаемый `taskStatus` (пример), а по DEC-014 «ЗАВЕРШЕНО» — только при пустых `taskStatus`/`taskDefinitionKey`. Оба решения согласованы; без изменения демо (см. §5.5, ADR-009/010) |
| **`PROCESS_COMPLETED` имеет `taskDefinitionKey=null`** → ранее fallback давал `! null` | Нечитаемый статус на финальном событии | **DEC-014:** при пустых `taskStatus` и `taskDefinitionKey` → состояние **«ЗАВЕРШЕНО»**; реализовано в `applyProcessEvent` (T-23) и покрыто IT/юнитом |
| Снятие «НЕ ОПРЕДЕЛЕНО» меняет трактовку AC-09 | После старта задача остаётся в «СОЗДАНА» до прихода первого события; в демо статус = «На согласовании» | Осознанное следствие DEC-012/013/014 («состояние всегда = taskStatus / fallback / «ЗАВЕРШЕНО»»); до первого события — предыдущее состояние; критичности нет |
| `eventStateMapping`/`undefinedState` **удаляются** (DEC-015) | Внешний конфиг/переменные окружения, ссылающиеся на удалённые ключи, могут привести к сбою конфигурации | Локальный контур, не API-контракт; ключи удалены из `@ConfigurationProperties` и `application.yml`; при необходимости обратной совместимости — зафиксировать отдельным решением (в рамках DEC-015 не требуется) |
| Взаимосвязь DEC-013/DEC-014: `taskStatus` сохраняется до конца → `PROCESS_COMPLETED` несёт «На согласовании», а не «ЗАВЕРШЕНО» | Финальное состояние демо — «На согласовании» | Соответствует букве DEC-013 (taskStatus задан) и DEC-014 (терминальная метка — предохранитель для пустых `taskStatus`). Задокументировано в §5.5; без изменения демо |
| Источник `taskStatus` — переменная процесса, значение задаёт сам процесс | Если процесс не продвигает переменную, состояние статично (`! <key>`) | Это соответствует DEC-012 (источник — процесс); движок не вычисляет статус; резервная роль — fallback `! <key>` / «ЗАВЕРШЕНО» (DEC-014) |
| Обратная совместимость контракта событий (новое nullable-поле) | Ошибка десериализации у старого потребителя | Поле nullable; потребитель (process-model) читает `taskStatus` как nullable — толерантно к отсутствию (Jackson 3, `null` при отсутствии); NFR-05 |
| Резервная корреляция по `processInstanceId` требует записи `processInstanceId` | Для задач, запущенных до ревизии 2 — только основной веткой | Основная ветка (businessKey) остаётся; `processInstanceId` пишется синхронно (§4.4) и резервно потребителем на первом событии |

## 15. Открытые вопросы

**Открытых вопросов `Q-ARCH-*` нет.** Вопросы ревизии 3 закрыты решениями менеджера/пользователя:

- **Q-ARCH-04** (`PROCESS_COMPLETED` при пустых `taskStatus`/`taskDefinitionKey`; источник
  `taskStatus` в процессе) — закрыт: **DEC-014** (состояние **«ЗАВЕРШЕНО»**) и **DEC-013**
  (задать `taskStatus` в `sample-process.bpmn`, напр. «На согласовании»).
- **Q-ARCH-05** (судьба `eventStateMapping`/`undefinedState`) — закрыт: **DEC-015**
  (удалить оба ключа).

**Вопрос тестировщика `Q-TEST-02`** (авто-прогресс демо в live, round-05) — закрыт:
**DEC-016** (заменить ручной `userTask` `sampleTask` на автоматически завершающийся
`serviceTask` + шаг `setTaskStatus`; демо само доходит до `PROCESS_COMPLETED`; цепочка
`STARTED → COMPLETED → PROCESS_COMPLETED`). Реализация — ADR-010, задачи T-24/IT.

См. `questions-to-manager.md`.
