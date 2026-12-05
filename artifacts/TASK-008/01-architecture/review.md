# Review: TASK-008 — ARCHITECTURE_REVIEW, round-01

- Роль: architect
- Раунд: 01
- Вердикт: **APPROVED**
- Дата: 2026-12-05
- Проверяемая база: `design.md` (ревизия 1), `tasks.md` (T-01..T-12), ADR-001..006,
  решения DEC-001..007, требования FR-01..07 / NFR-01..06 / AC-01..07.
- Эталонная ревизия интерфейса: `01-architecture/approval.md` — `APPROVED_BY_USER` (1/3).

---

## 1. Что проверено

Сверка реализации с `design.md`, `tasks.md` и ADR по трём зонам записи:
process-engine (backend), process-model (backend), process-ui/frontend (UI). Каждый
пункт сопоставлен с проектным решением (ADR/§) и проверен по фактическому коду.

### 1.1 process-engine (дизайн §3.1, §4.1; ADR-001/002/003)

| Пункт | Ожидание | Факт | Оценка |
|---|---|---|---|
| `dto/StartProcessRequest` | record `{ UUID taskId }`, опц. | `public record StartProcessRequest(UUID taskId)` (`dto/StartProcessRequest.java:17`) | ✅ |
| `ProcessController.start` | `@RequestBody(required=false)`, передача `taskId` (или `null`) в сервис; `202` + `StartProcessResponse` | `ProcessController.java:78-86`: `required=false`, `taskId = (request != null) ? request.taskId() : null`, `ResponseEntity.accepted()` | ✅ |
| `ProcessService.startProcess(processKey, taskId)` | blank key → `IllegalArgumentException` (400); не задеплоен → `ProcessNotFoundException` (404); `taskId != null` → `startProcessInstanceByKey(key, taskId, {taskId})`; `null` → прежний вызов; прочие ошибки движка не маскировать (500) | `ProcessService.java:67-87`: blank → IAE; count>0 → not found; `taskId.toString()` как businessKey + `Map.of("taskId", ...)`; legacy без параметров; `ProcessEngineException` пробрасывается | ✅ |
| `TaskEventPayload.businessKey` | поле String (nullable) в `data` | `event/TaskEventPayload.java:40-46` — добавлен `String businessKey` | ✅ |
| `TaskEvent.PROCESS_COMPLETED` | значение `process-completed` | `event/TaskEvent.java:48` — `PROCESS_COMPLETED("process-completed")` | ✅ |
| node-слушатель | `businessKey = execution.getVariable("taskId")` | `TaskEventPublishingListener.java:60` | ✅ |
| task-слушатель | `businessKey = delegateTask.getVariable("taskId")` | `TaskEventPublishingTaskListener.java:62` | ✅ |
| `ProcessCompletionListener` | process-level `end` → `PROCESS_COMPLETED`, `taskId`/`taskDefinitionKey` = null, `businessKey` из переменной; прочие события — без публикации | `listener/ProcessCompletionListener.java:39-53`: только `EVENTNAME_END`; payload `null,null,PROCESS_COMPLETED,...,(String) getVariable("taskId")` | ✅ |
| BPMN | process-level `executionListener event="end" delegateExpression="${processCompletionListener}"` | `bpmn/sample-process.bpmn:10` | ✅ |
| `HttpMessageNotReadableException` → 400 | невалидный `taskId` → 400 | `exception/GlobalExceptionHandler.java:79-82` — `@ExceptionHandler(HttpMessageNotReadableException)` → 400 | ✅ |
| Обратная совместимость | вызов без тела / `taskId=null` → прежний вызов, `202` | `ProcessServiceTest.startProcessWithoutTaskIdUsesLegacyCall` (taskId=null → `startProcessInstanceByKey(key)`), `startProcessReturnsProcessInstanceIdWhenDeployed` | ✅ |

**Контракт существующих start / списка / деплоя не сломан:** `listProcesses` и
`deployProcess` в `ProcessService` не изменены; `GET /api/v1/processes` и
`POST /api/v1/processes` (multipart) в контроллере без изменений. Единственный
публичный контракт `startProcess` расширен вторым параметром — все вызовы внутри
проекта (контроллер, тесты) обновлены; внешних межмодульных вызовов нет
(process-model — независимый модуль, раздельная реализация).

### 1.2 process-model (дизайн §3.2, §5, §6.1, §8.2; ADR-004/005)

| Пункт | Ожидание | Факт | Оценка |
|---|---|---|---|
| `spring-boot-starter-kafka` (compile) | только в process-model | `process-model/pom.xml` — `spring-boot-starter-kafka` (без версии, из BOM); `spring-kafka-test` — test (для `@EmbeddedKafka` IT) | ✅ |
| `application.yml` `spring.kafka.*` | bootstrap-servers, group-id, auto-offset-reset, StringDeserializer×2, `enable-auto-commit: false` | `application.yml:14-23` — полностью совпадает; `listener.ack-mode: manual_immediate` | ✅ |
| `process-model.kafka.topic` | `task-events` | `application.yml:30` + `TaskProperties.Kafka.topic = "task-events"` | ✅ |
| `event/CloudEvent`, `event/TaskEventPayload` | зеркало контракта движка (в т.ч. `businessKey`) | `event/CloudEvent.java` (specversion,id,source,type,subject,time,datacontenttype,data), `event/TaskEventPayload.java` (processInstanceId,taskId,taskDefinitionKey,eventType,timestamp,businessKey) | ✅ |
| `TaskEventConsumer` | `@KafkaListener` на топик; парсинг `CloudEvent` (Jackson 3); корреляция по `data.businessKey`; ручной ack; пропуск при пустом businessKey / не-UUID / нет задачи / пустом eventType; fail-fast при parse-ошибке | `kafka/TaskEventConsumer.java:50-91` — `@KafkaListener(topics, groupId)`; `objectMapper.readValue`; `businessKey` null/blank → WARN+ack; `UUID.fromString` catch → WARN+ack; `eventType` пуст → WARN+ack; `TaskNotFoundException` → WARN+ack; успех → INFO+ack; parse-ошибка/ошибка БД — не ack (исключение) | ✅ |
| `TaskEventService.applyProcessEvent` | идемпотентный append; дедупликация по `(taskId, sourceEventId)`; `seq = max+1`; `state = eventStateMapping.getOrDefault(eventType, eventType)`; `@Transactional` | `service/TaskEventService.java:63-87` — проверка задачи (`TaskNotFoundException`); `existsByTaskIdAndSourceEventId` → idempotent (вернуть последний); `nextSeq = max+1`; сохранение с `sourceEventId`; `@Transactional` | ✅ |
| `domain.TaskState.sourceEventId` | поле String nullable; в DTO не выводится | `domain/TaskState.java:59-60` (`@Column(name="source_event_id", length=64)` nullable), геттер; `toDto()` (`:128-131`) — **не** включает `sourceEventId` | ✅ |
| `TaskProperties.task.eventStateMapping` | `Map<String,String>` (default пустая); `kafka.topic` | `TaskProperties.java:44,69` — `eventStateMapping` (LinkedHashMap default), `Kafka.topic = "task-events"` | ✅ |

### 1.3 process-ui/frontend (дизайн §3.3, ADR-006; DEC-004/007)

| Пункт | Ожидание | Факт | Оценка |
|---|---|---|---|
| Иконка «Запуск» только для «СОЗДАНА» | `currentState === 'СОЗДАНА'` → иконка ▶; прочие — только текст | `LaunchControl.tsx:6` (`TASK_STATE_CREATED='СОЗДАНА'`, DEC-007), `:27-37` — `===` → кнопка ▶, иначе `null` | ✅ |
| Модал выбора процесса | открыт по клику; `listProcesses()`; `<select>`; запуск → `startProcess(processKey, taskId)` | `LaunchProcessModal.tsx:28-46` (load), `:57` (startProcess), `App.tsx:133-141` (Modal + LaunchProcessModal при `launchTaskId !== null`) | ✅ |
| Передача id задачи | тело `{ taskId }`, `POST .../start`, `202` | `processesApi.ts:47-59` — `JSON.stringify({ taskId })`; `parseResponse`; `response.ok` (покрывает 202) | ✅ |
| Ошибки в UI; модал не закрывается | `ApiError.message` в error-блоке; нет процессов/пустой выбор — сообщение | `LaunchProcessModal.tsx:51-64` (submit, пустой выбор → error), `:78-79` (нет процессов), `:112` (error div); модал закрывается только по `onLaunched` | ✅ |
| Удаление `StateChangeControl` | инлайн-редактор удалён из строки и из кода | `TaskListView.tsx:40-45` — `<LaunchControl>`; файл `StateChangeControl.tsx` удалён (нет в `src/components`); импортов нет (grep) | ✅ |
| `tasksApi.ts` / `types/task.ts` без регресса | контракт задач сохранён | `changeState` остаётся экспортом в `tasksApi.ts:34`; `tasksApi`/`types` не изменены | ✅ |
| Разделы TASK-006/007 сохранены | создание, пагинация, список процессов, деплой, меню | `App.tsx` — `TaskCreateForm`+`Modal`, `TaskListView` (пагинация `:52-71`), `ProcessListView`/`ProcessCreateModal`/`Sidebar` присутствуют | ✅ |
| Нет новых зависимостей (NFR-02) | `package.json` без новых пакетов | `package.json` — только react/react-dom (deps), без новых UI-библиотек/иконок | ✅ |
| Относительные пути (NFR-03) | без порта/CORS | `processesApi.ts:9` — `/api/v1/processes` (relative) | ✅ |

---

## 2. Соответствие критериям приёмки (способ проверки)

| AC | Способ проверки (design.md §11) | Статус | Примечание |
|---|---|---|---|
| AC-01 | Разбор `LaunchControl`/`TaskListView` | ✅ | `LaunchControl.tsx:27` — иконка только при `=== 'СОЗДАНА'`; прочие — текст |
| AC-02 | Ручной + разбор модала; `listProcesses` | ✅ | `App.tsx:133-141`, `LaunchProcessModal.tsx:28-46,57` |
| AC-03 | IT движка + юнит `ProcessService`; `202` + businessKey/переменная | ✅ (частично — IT в зоне тестировщика) | `ProcessServiceTest.startProcessWithTaskIdUsesBusinessKeyAndVariable` подтверждает businessKey+переменную; end-to-end `202` — зона тестировщика (IT) |
| AC-04 | End-to-end с `@EmbeddedKafka` (IT) | **в зоне тестировщика** | Реализация готова (consumer + `PROCESS_COMPLETED`); сценарий фиксируется тестировщиком в TESTING; unit-покрытие `TaskEventServiceTest`/`TaskEventConsumerTest` зелёное |
| AC-05 | Разбор: нет `StateChangeControl`/инлайн-редактора; список без регресса | ✅ | `TaskListView.tsx:40-45`, файл удалён; создание/пагинация/разделы сохранены |
| AC-06 | `./mvnw -B verify` — **есть плановый провал** | ⚠️ (см. §4) | Единственный провал — `ProcessLifecycleEventsIT` (4→5, зона тестировщика). **Не дефект разработчика — плановый хэндофф (Q-DEV-01).** Обратная совместимость `start` подтверждена (`ProcessServiceTest.startProcessWithoutTaskIdUsesLegacyCall`) |
| AC-07 | Ручной: пустой выбор/нет процессов/ошибка движка → `ApiError.message` в модале, модал не закрывается | ✅ | `LaunchProcessModal.tsx:51-64,78-79,112` |

---

## 3. Нарушения (violations)

**Критичных нарушений не обнаружено.** Реализация соответствует design.md (ревизия 1)
и ADR-001..006 по всем проверенным пунктам. Формальных дефектов (файл+строка),
требующих REWORK, — нет.

### Минорные наблюдения (не блокируют, REWORK не требуется)

1. `process-engine/src/main/java/net/tyt/process/engine/service/ProcessService.java:24`
   — в классовом javadoc осталась ссылка `{@link #startProcess(String)}` на
   **одноаргументный** метод, тогда как фактическая сигнатура —
   `startProcess(String, UUID)`. Устаревшая документация (doc-ref ведёт на
   несуществующий метод). Влияния на компиляцию/контракт нет. Не дефект — кандидат
   на косметическую правку в следующем раунде (при желании).

2. `process-engine` `event/TaskEventPayload.java:33-34` — javadoc перечисляет типы
   событий корректно (включая `PROCESS_COMPLETED`); замечаний нет.

---

## 4. Q-DEV-01 — подтверждение планового хэндоффа (НЕ нарушение)

`ProcessLifecycleEventsIT` (process-engine, зона тестировщика, `*IT.java`) ожидает
ровно **4** события, после добавления `PROCESS_COMPLETED` (ADR-003, DEC-006) их стало
**5** (`STARTED → TASK_CREATED → TASK_COMPLETED → COMPLETED → PROCESS_COMPLETED`) —
соответствует §5.5 design.md. `./mvnw -B verify` падает на этом тесте.

- Это **зона тестировщика** (`*IT.java`) — разработчик не вправе править (AGENTS.md,
  зоны записи). Разработчик корректно **не трогал** `*IT.java`.
- Обновление контракта IT до 5 событий предусмотрено `tasks.md` T-04
  (замечание к T-04) и подтверждено `DEC-006` (Q-ARCH-02 → вариант A).
- **Подтверждаю как плановый хэндофф тестировщику в TESTING**, а НЕ как дефект
  реализации. Открытые `Q-ARCH`-вопросов по этому пункту не требуется; ссылка на
  решение — DEC-006.

Это единственная причина не-зелёного `./mvnw -B verify` (AC-06/NFR-01). Он
закрывается тестировщиком в шаге TESTING; к качеству реализации (backend+UI)
отношения не имеет.

---

## 5. Вердикт

**APPROVED.**

Реализация соответствует согласованному дизайну (ревизия 1) и ADR-001..006, решениям
DEC-001..007. Backend-контракты (задачи, запуск процесса) не регрессированы;
`sourceEventId` не выводится в DTO (NFR-05); изменения локализованы в
process-engine / process-model / process-ui (NFR-05); новых зависимостей нет (NFR-02);
пути относительные (NFR-03). UI-часть реализует AC-01/02/03/05/07, backend — AC-03/04
(механизм) и обратную совместимость AC-06 (кроме планового 4→5 хэндоффа, см. §4).

Передача в TESTING возможна. Рекомендация тестировщику: обновить
`ProcessLifecycleEventsIT` (4→5 событий, проверка `data.businessKey`), выполнить
end-to-end сценарий AC-04 (`@EmbeddedKafka`), подтвердить AC-03 (IT движка) и
AC-06 (`./mvnw -B verify`).

## 6. Открытые вопросы

`Q-ARCH-*` — нет (все три закрыты решениями: DEC-005, DEC-006, DEC-007).
Зафиксированный `Q-DEV-01` — подтверждён как плановый хэндофф, нового вопроса
не порождает.

## 7. Риски

- **Единственный** незакрытый механизм — плановый хэндофф IT 4→5; приверженность —
  DEC-006 (подтверждено пользователем). Деградации качества нет.
- Известные ограничения (не новые): дедупликация на уровне приложения без жёсткого
  DB-уникального индекса `(task_id, sourceEventId)` (ADR-004 §6.1); литерал
  `'СОЗДАНА'` в UI (DEC-007, известное ограничение). Оба — зафиксированы в дизайне,
  не являются нарушениями ревью.

---

# Review: TASK-008 — ARCHITECTURE_REVIEW, round-02 (DELIVERY_REWORK, DEC-008)

- Роль: architect
- Раунд: 02
- Причина цикла: `DELIVERY_REWORK` (замечание пользователя на сдаче, DEC-008)
- Вердикт: **APPROVED**
- Дата: 2026-12-05
- Проверяемая база round-02: `00-intake/decisions.md` DEC-008 (и DEC-005),
  `01-architecture/adr/ADR-006-ui-launch-icon.md`, `02-development/round-02/changes.md`,
  `02-frontend/round-02/changes.md`; роль архитектора — сверка реализации с решением
  DEC-008 и отсутствие регресса AC-01/AC-05.
- Основание замечания: пользователь на сдаче TASK-008 просил убрать хардкод
  `'СОЗДАНА'` из UI и перенести источник признака «запускаемости» в модель
  (DEC-008). Ранее (round-01) литерал был зафиксирован как известное ограничение
  (DEC-007) — DEC-008 пересматривает это решение.

> Примечание к ревизии: ниже зафиксирован только итог round-02. Выводы и вердикт
> round-01 (APPROVED) сохранены выше без изменений.

## 1. Что проверено (round-02)

Сверка с DEC-008: признак `launchable` вычисляется в process-model из
`process-model.task.initial-state` (конфигурируемо, DEC-005) и отдаётся в контракте
DTO задачи; UI показывает иконку «Запуск» по `task.launchable`, литерал `'СОЗДАНА'`
из кода UI удалён.

### 1.1 process-model (DEC-008, backend-часть)

| Пункт | Ожидание | Факт | Оценка |
|---|---|---|---|
| `dto/Task` содержит `launchable: boolean` | record-компонент, сериализуется как `launchable` | `dto/Task.java:40` — последний компонент `boolean launchable` (record → Jackson сериализует как `launchable`) | ✅ |
| `launchable` не входит в POST тело | `fromDto` игнорирует; `launchable` в сущность не переносится (асимметрия как `id`/`createdAt`, §7.2) | `domain/Task.java:106-112` — `fromDto` читает `id/name/urgency/assignee/createdAt`, **не** `dto.launchable()`; покрыто тестом `fromDtoIgnoresLaunchable` | ✅ |
| `domain/Task.toDto` | принимает `launchable` аргументом (внешне вычисляемое) | `domain/Task.java:93-96` — `toDto(boolean launchable)` | ✅ |
| `TaskService.createTask` → `launchable=true` | новая задача в начальном состоянии | `TaskService.java:66` — `return saved.toDto(true)` | ✅ |
| `TaskService.getTask` — по текущему состоянию | `launchable` из текущего (max seq) состояния | `TaskService.java:74` — `task.toDto(isLaunchable(currentStateOf(task).getState()))` | ✅ |
| `TaskService.listTasks` — по текущему состоянию, без N+1 | `launchable` по каждому ряду; без N+1 | `TaskService.java:150-162` — единый `findLatestByTaskIdIn(ids)` (один запрос на страницу), `t.toDto(isLaunchable(st.getState()))`; `st==null` → `IllegalStateException` (инвариант) | ✅ |
| `isLaunchable` | `currentState == initial-state` из конфигурации | `TaskService.java:173-176` — `currentState != null && currentState.equals(properties.getTask().getInitialState())` | ✅ |
| Источник `initial-state` | `process-model.task.initial-state`, конфигурируемо (DEC-005) | `TaskProperties.java:37` — `initialState = "СОЗДАНА"` (default), сеттер/геттер; `getInitialState()` используется в `isLaunchable`/`createTask` | ✅ |
| Unit-тесты на новую логику | create/get/list + DTO | `TaskServiceTest` (`createTaskSavesTaskWithSystemCreatedAtAndInitialRecordSeqOne` → `launchable()==true`, `getTaskReturnsDtoWhenFound` → `launchable()==true`, `listTasksUsesPagingSortAndOneStateLookup` → «В РАБОТЕ»==false / «СОЗДАНА»==true, `listTasksEmptyPageSkipsStateLookup` — без N+1), `TaskDtoTest` (`toDtoCarriesLaunchableAsPassed`, `fromDtoIgnoresLaunchable`), `TaskStateDtoTest` (`detachedTask` с `launchable`), `TaskEventServiceTest` (`task()` с `launchable`) | ✅ |

### 1.2 process-ui/frontend (DEC-008, UI-часть)

| Пункт | Ожидание | Факт | Оценка |
|---|---|---|---|
| `types/task.ts` — `launchable: boolean` | признак в контракте | `types/task.ts:15` — `launchable: boolean` с doc-комментарием (DEC-008/DEC-005) | ✅ |
| `LaunchControl` — иконка по `launchable` | ▶ рендерится при `launchable === true`; литерал/константа удалены | `LaunchControl.tsx:26` — `{launchable ? (<button …>▶</button>) : null}`; константа `TASK_STATE_CREATED` и сравнение `currentState === 'СОЗДАНА'` **удалены** | ✅ |
| Литерал `'СОЗДАНА'` убран из исполняемого кода | нет сравнения с литералом | grep по `src/` — единственное вхождение `'СОЗДАНА'` в **doc-комментарии** `LaunchControl.tsx:8` (пояснение), в исполняемом коде отсутствует | ✅ |
| `TaskListView` передаёт `entry.task.launchable` | проп `launchable` | `TaskListView.tsx:43` — `launchable={entry.task.launchable}` | ✅ |
| `tasksApi.ts` не сломан | контракт задач сохранён | `tasksApi.ts` — пути относительные, `changeState`/`ApiError`/`parseResponse` без изменений | ✅ |
| `StateChangeControl` не вернулся | удалён (round-01) и не reintroduce | файл `StateChangeControl.tsx` отсутствует; grep — нет импортов/вхождений; `changeState` не вызывается ни в одном `.tsx` | ✅ |
| AC-01 | иконка только для запускаемых | условие теперь из модели (`launchable`), а не из литерала | ✅ |
| AC-05 — нет регресса разделов | создание/пагинация/разделы TASK-007 сохранены | `TaskListView` (таблица+пагинация), `App.tsx`, `LaunchProcessModal`, список процессов — без изменений в round-02; `changeState` как API остаётся для обратной совместимости (NFR-05), из UI не используется | ✅ |

## 2. Критерии приёмки / DEC-008 — подтверждение

| AC | Статус | Примечание (round-02) |
|---|---|---|
| AC-01 | ✅ | Источник признака — `task.launchable` из контракта process-model; литерал `'СОЗДАНА'` из кода UI удалён. Иконка показывается строго по `launchable`. |
| AC-05 | ✅ | Ручная смена статуса из UI по-прежнему отсутствует (`StateChangeControl` удалён, `changeState` не вызывается из `.tsx`); разделы/пагинация/создание не регрессированы. |

## 3. Нарушения (violations, round-02)

**Критичных нарушений не обнаружено.** Реализация соответствует DEC-008 (и опирается
на DEC-005) по всем проверенным пунктам — backend (process-model) и UI (process-ui).
Формальных дефектов (файл+строка), требующих REWORK, — нет.

### Минорные наблюдения (не блокируют, REWORK не требуется)

1. `LaunchControl.tsx:8` — `'СОЗДАНА'` остаётся в doc-комментарии (пояснение, а не
   сравнение/рендер). Исполняемый код от литерала избавлен; на поведение не влияет.
   Влияния на AC-01 нет — только косметика.
2. `tasksApi.ts:34` — `changeState` остаётся экспортированным, но больше не
   вызывается ни одним компонентом (мёртвый код API-обёртки). Сохранён намеренно
   (обратная совместимость NFR-05: эндпоинт `PUT /tasks/{id}/state` остаётся в
   backend). Не регресс; кандидат на удаление в будущем при согласовании — вне
   scope DEC-008.
3. Известная контрактная зависимость (отмечена в `self-check.md` фронтенда):
   пока process-model не отдаёт `launchable`, UI при чтении получит `undefined` и
   иконка будет скрыта. Обе части реализованы в этом же цикле (developer+frontend),
   поэтому для сквозного e2e требуется согласованный выпуск `process-model` +
   `process-ui`. Это **не нарушение ревью** — зона тестировщика при AC-03/AC-04/AC-06.

## 4. Вердикт (round-02)

**APPROVED.**

Реализация round-02 корректно закрывает замечание пользователя (DEC-008): признак
`launchable` полностью перенесён в модель (process-model), вычисляется из
`process-model.task.initial-state` (конфигурируемо, DEC-005) и отдаётся в контракте
DTO задачи; UI отображает иконку «Запуск» по `task.launchable`, хардкод-литерал
`'СОЗДАНА'` из исполняемого кода UI удалён; `StateChangeControl` не
вернулся; `tasksApi` и разбивка AC-01/AC-05 не регрессированы. Прошлые выводы
round-01 (APPROVED) сохранены.

Передача в TESTING возможна. Рекомендация тестировщику: в сквозном e2e (AC-03/
AC-04/AC-06) учесть, что `launchable` заполняется только при согласованном выпуске
process-model + process-ui; подтвердить AC-01 (иконка только для запускаемых).

## 5. Открытые вопросы (round-02)

`Q-ARCH-*` — нет. `Q-DEV-02` (зафиксирован разработчиком) — это разделение зон
(передача `launchable` в `LaunchControl` — зона frontend), закрыт фактической
реализацией frontend в round-02. Новых вопросов архитектору не требуется.

## 6. Риски (round-02)

- Контрактная зависимость «process-model ↔ process-ui» при сквозном e2e (см. §3.3):
  управляется согласованным выпуском; в рамках ревью — не нарушение.
- Никаких новых рисков архитектуры DEC-008 не добавляет; дедупликация (ADR-004)
  и обратная совместимость контракта задач (NFR-05) — без изменений от round-01.
