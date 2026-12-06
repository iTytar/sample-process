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

---

# Review: TASK-008 — ARCHITECTURE_REVIEW, round-04 (ревизия 2 дизайна, DEC-010/ADR-007/ADR-008)

- Роль: architect
- Раунд: 04
- Причина цикла: пересмотр дизайна (ревизия 2, DEC-010) после APPROVED_BY_USER; проверка
  реализации `process-model` (developer, T-13..T-18, T-20) и `process-ui/frontend`
  (frontend, T-19) против **ревизии 2** `design.md`.
- Вердикт: **APPROVED**
- Дата: 2026-12-05
- Проверяемая база round-04: `design.md` (ревизия 2, §3.2/§3.3/§4.2/§4.3/§5.3/§5.5/§5.6/
  §6.1/§8.2/§9.1/§11), `tasks.md` (T-13..T-20), `adr/ADR-007-...md`, `adr/ADR-008-...md`,
  `00-intake/decisions.md` (DEC-008, DEC-009, DEC-010), `requirements.md` (AC-08..AC-10),
  `02-development/round-04/*`, `02-frontend/round-04/*`.

> Примечание к ревизии: ниже зафиксирован итог round-04. Выводы и вердикты round-01
> (APPROVED) и round-02 (APPROVED) сохранены выше без изменений.

## 1. Что проверено (round-04)

Сверка реализации с ревизией 2 дизайна (ADR-007/ADR-008). Каждый пункт — по фактическому
коду process-model (backend) и process-ui/frontend (UI).

### 1.1 process-model — хранение `processInstanceId`/`processKey` и DTO (ADR-007, T-13/T-14)

| Пункт | Ожидание (ревизия 2) | Факт | Оценка |
|---|---|---|---|
| `domain/Task` — два nullable-поля | `processInstanceId` (String, `process_instance_id`), `processKey` (String, `process_key`), nullable | `domain/Task.java:47` (`@Column(name="process_instance_id", length=64)`), `:55` (`@Column(name="process_key", length=255)`) — оба без `nullable=false` → nullable | ✅ |
| Геттеры/сеттеры | чтение/запись полей | `getProcessInstanceId`/`getProcessKey` `:104-110`, `setProcessInstanceId`/`setProcessKey` `:118-128` | ✅ |
| `toDto(boolean launchable)` несёт поля | в DTO передаются `processKey`/`processInstanceId` из сущности | `domain/Task.java:138-142` — `new Task(..., processKey, processInstanceId)` | ✅ |
| `fromDto` их не читает | системные/внешние — игнорируются | `domain/Task.java:152-158` — читает только id/name/urgency/assignee/createdAt | ✅ |
| `dto/Task` — nullable-поля в конец record | обратная совместимость (NFR-05), порядок как в JSON §4.2 | `dto/Task.java:40-52` — record: `..., Boolean launchable, String processKey, String processInstanceId` | ✅ |
| `dto/TaskProcessLink` (новый) | `{ @NotBlank @Size(max=255) processKey, processInstanceId }` | `dto/TaskProcessLink.java:20-26` — `@NotBlank`+`@Size(max=255)` на обоих | ✅ |

### 1.2 process-model — `launchable` и эндпоинт обратной связи (ADR-007, T-15/T-16)

| Пункт | Ожидание | Факт | Оценка |
|---|---|---|---|
| `isLaunchable(state, processInstanceId)` | `state==initial && processInstanceId==null` | `TaskService.java:183-187` — `currentState != null && currentState.equals(initialState) && processInstanceId == null` | ✅ |
| `createTask` → `launchable=true` | processInstanceId==null → true | `TaskService.java:69-70` — `isLaunchable(initialState, null)` → true | ✅ |
| `getTask`/`listTasks` учитывают processInstanceId | передают `task.getProcessInstanceId()` | `getTask` `:79`, `listTasks` `:167` | ✅ |
| `associateProcess(id, link)` — `@Transactional` | 404 / guard 409 / установка полей + append `undefinedState` | `TaskService.java:205-222` — `@Transactional`; `findById`→404 (`:208`); `getProcessInstanceId()!=null`→409 (`:209-211`); `setProcessInstanceId`/`setProcessKey` `:212-213`; append `TaskState(task, undefinedState, now, nextSeq=max+1)` `:215-219` | ✅ |
| Возврат после привязки | `launchable=false` | `TaskService.java:220-221` — `toDto(isLaunchable(undefinedState, processInstanceId))`; processInstanceId!=null → false | ✅ |
| `POST /api/v1/tasks/{id}/process` | `@Valid TaskProcessLink` → 200 `dto.Task` | `TaskController.java:107-111` | ✅ |
| `TaskAlreadyInProcessException` → 409 | единый `ApiError`, CONFLICT | `GlobalExceptionHandler.java:40-43` — `@ExceptionHandler` → `HttpStatus.CONFLICT` | ✅ |
| `TaskProperties.undefinedState` | default `НЕ ОПРЕДЕЛЕНО` | `TaskProperties.java:55` — `String undefinedState = "НЕ ОПРЕДЕЛЕНО"`, геттер/сеттер `:75-81`; `application.yml:34` | ✅ |

### 1.3 process-model — событийная модель (ADR-007/ADR-008, T-17/T-20)

| Пункт | Ожидание | Факт | Оценка |
|---|---|---|---|
| Маппинг: `COMPLETED`/`TASK_COMPLETED` → «НЕ ОПРЕДЕЛЕНО» | ревизия 2 (AC-09) | `TaskEventService.java:136-142` — `stateTextFor` для `COMPLETED`/`TASK_COMPLETED` → `undefinedState`; иначе `eventStateMapping.getOrDefault(eventType, eventType)` | ✅ |
| `STARTED`/`TASK_CREATED`/`PROCESS_COMPLETED` → состояние | реальное состояние | default/маппинг, не «НЕ ОПРЕДЕЛЕНО» | ✅ |
| Резервная запись `processInstanceId` при `null` | если задача ещё без инстанса — записать (AC-08) | `TaskEventService.java:117-122` — при `getProcessInstanceId()==null && processInstanceId != null && !blank` → `setProcessInstanceId` | ✅ |
| Дедупликация по `sourceEventId` | повтор события → skip (идемпотентно) | `TaskEventService.java:93-100` — `existsByTaskIdAndSourceEventId` → skip | ✅ |
| `TaskRepository.findByProcessInstanceId` | резервная ветка | `TaskRepository.java:22` — `Optional<Task>` | ✅ |
| `TaskEventConsumer` резервная корреляция | основная по businessKey → резервная по processInstanceId; иначе WARN+ack | `TaskEventConsumer.java:130-164` — `resolveTaskId`: businessKey (не пуст → UUID → existsById), иначе processInstanceId → `findByProcessInstanceId`; null → WARN+ack `:100-106` | ✅ |
| DEBUG-логи приёма | topic/partition/offset + поля события (ADR-008), без PII | `TaskEventConsumer.java:79-81` (приём), `:88-91` (распарсено: eventType/businessKey/processInstanceId/cloudEventId/cloudEventType) | ✅ |
| DEBUG-логи итога корреляции | какая ветка / причина пропуска | `TaskEventConsumer.java:136-147,154-163` | ✅ |
| DEBUG-логи применения/дедупликации | прошлое→новое, seq, sourceEventId; skip | `TaskEventService.java:94-95` (дедупликация), `:120-121` (резервная запись), `:124-127` (применение: state 'прошлое'→'новое', seq) | ✅ |
| `application.yml` logging.level | INFO по умолчанию (DEBUG выключен) | `application.yml:39-42` — `net.tyt.process.model.kafka/service: INFO` | ✅ |

### 1.4 process-ui/frontend (ADR-007, T-19)

| Пункт | Ожидание | Факт | Оценка |
|---|---|---|---|
| `types/task.ts` — nullable-поля | `processKey`/`processInstanceId: string \| null` | `types/task.ts:17-21` | ✅ |
| `TaskProcessLink` интерфейс | `{ processKey, processInstanceId }` | `types/task.ts:60-63` | ✅ |
| `tasksApi.associateTaskProcess` | `POST /api/v1/tasks/{id}/process` → 200 `Task`; остальной контракт не сломан (NFR-05) | `tasksApi.ts:39-52`; `listTasks`/`createTask`/`changeState` без изменений `:16-65` | ✅ |
| Колонка «Процесс» | processKey + processInstanceId, `-` при null (AC-10) | `TaskListView.tsx:32` (`<th>Процесс</th>`), `:51` (`<td className="process-cell">`), `renderProcess` `:94-103` (parts.join(' — '), `-` если пусто) | ✅ |
| `App.onLaunched` → `associateTaskProcess` → refresh | обратная связь после `202`, затем `refreshCurrent()` | `App.tsx:70-83` — `await associateTaskProcess(...)`; успех → `closeLaunch()`+`refreshCurrent()`; ошибка → `throw` (модал остаётся) | ✅ |
| `LaunchProcessModal` — передача данных наверх | `onLaunched(taskId, processKey, processInstanceId)`, асинхронная | `LaunchProcessModal.tsx:12-16,67-72,71` — `await onLaunched(taskId, selectedKey, result.processInstanceId)` | ✅ |
| Иконка по `launchable` | без литерала `'СОЗДАНА'` в исполняемом коде | `LaunchControl.tsx:26` — `{launchable ? ...}`; grep по `src` — единственное `'СОЗДАНА'` в **JSDoc** `LaunchControl.tsx:8` | ✅ |

## 2. Критерии приёмки ревизии 2 — способ проверки (design.md §11)

| AC | Способ проверки (ревизия 2) | Статус | Примечание (round-04) |
|---|---|---|---|
| AC-08 | IT/юнит: `POST /tasks/{id}/process` → 200 + поля записаны + `launchable=false`; повторный POST → 409; `launchable = state==initial && processInstanceId==null` | ✅ (unit-механизм) | `TaskService.associateProcess` (409-guard, установка полей, возврат launchable=false); `isLaunchable` учитывает processInstanceId; unit `TaskServiceTest` (200/404/409) зелёные; сквозной 409 — зона тестировщика (IT) |
| AC-09 | IT потребителя: `COMPLETED`/`TASK_COMPLETED` → «НЕ ОПРЕДЕЛЕНО»; `STARTED`/`TASK_CREATED` → реальное; `PROCESS_COMPLETED` → финал; `associateProcess` → «НЕ ОПРЕДЕЛЕНО» | ✅ (unit-механизм) | `stateTextFor` (COMPLETED/TASK_COMPLETED → undefinedState, AC-09); `associateProcess` append `undefinedState`; unit `TaskEventServiceTest.completedAndTaskCompletedMapToUndefinedState`/`startedUsesDefaultMappingNotUndefined` зелёные; сквозной — зона тестировщика |
| AC-10 | Ручной + контракт: `types/task.ts` поля; колонка «Процесс» `renderProcess` (`-` при null); `npm run build` | ✅ | `types/task.ts:17-21`, `TaskListView.tsx:32,94-103`; `npm run build`/`tsc` зелёные (self-check фронтенда); данные из контракта process-model (DTO расширен, IT `TaskApiIT` зелёный) |

`AC-01..AC-07` — без регресса (реализованы ревизией 1, round-01/02 APPROVED); ревизия 2
их не затрагивает процессуально, изменения локализованы (NFR-05).

## 3. Нарушения (violations, round-04)

**Критичных нарушений не обнаружено.** Реализация соответствует `design.md` (ревизия 2),
ADR-007 и ADR-008 по всем проверенным пунктам — backend (process-model) и UI (process-ui).
Формальных дефектов (файл+строка), требующих REWORK, — нет.

### Минорные наблюдения (не блокируют, REWORK не требуется)

1. `TaskEventConsumer.java:76-81` — DEBUG «приёма сырого сообщения» размещён в `finally`
   после попытки парсинга (формально «до парсинга» переносим не исполнен — результат тот же:
   лог пишется при получении любого сообщения, включая непарсируемое). Детальные поля
   (`eventType`/`businessKey`/`processInstanceId`/`cloudEvent.id`/`cloudEvent.type`) логируются
   отдельным DEBUG-логом после парсинга (`:88-91`), что покрывает требования §9.1. Косметика,
   на поведение/диагностику не влияет.
2. `LaunchControl.tsx:8` — `'СОЗДАНА'` остаётся в doc-комментарии (пояснение, а не сравнение/
   рендер). Исполняемый код от литерала избавлен (AC-01/DEC-008). Косметика, как в round-02.
3. `dto/Task` record: поля `processKey`/`processInstanceId` идут после `launchable` (порядок
   в record), JSON-контракт §4.2 соответствует приведённому порядку; задние nullable-поля —
   обратная совместимость (NFR-05). Замечаний нет.

## 4. Q-DEV-01 — плановый хэндофф тестировщику (НЕ нарушение)

`TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState` (`process-model`, зона
тестировщика, `*IT.java`) ожидает **ревизию 1**: `assertHistoryState(history, 3, "TASK_COMPLETED")`
и `(history, 4, "COMPLETED")` (`TaskEventConsumerIT.java:123-124`) — то есть состояние = имя
`eventType`. По **одобренной ревизии 2** (design §5.5, AC-09, ADR-007) `COMPLETED`/`TASK_COMPLETED`
→ переходное **«НЕ ОПРЕДЕЛЕНО»**, а не имя eventType. `verify` падает именно на этом IT
(develop self-check: `expected: "TASK_COMPLETED" but was: "НЕ ОПРЕДЕЛЕНО"`).

- Это **зона тестировщика** (`*IT.java`) — разработчик обоснованно **не правил** `*IT.java`
  (AGENTS.md, зоны записи).
- Разработчик корректно **не менял** контракт процесса/статусов вне дизайна: `process-engine`/
  `process-gateway` без изменений; `TaskApiIT`/`TaskListIT`/`PersistenceIT` зелёные
  (DTO-расширение обратно совместимо — AC-10/NFR-05 подтверждены).
- **Подтверждаю как плановый хэндофф тестировщику в TESTING**, а НЕ как дефект реализации.
  Обновление контракта IT предусмотрено `tasks.md` (ожидаемые IT ревизии 2, §«process-model IT
  (AC-08/09/10)») и `design.md` §11 (AC-09). Открытый `Q-ARCH`-вопрос не требуется.

Это единственная причина не-зелёного `./mvnw -B verify` по process-model; закрывается
тестировщиком в шаге TESTING. К качеству реализации (backend + UI) отношения не имеет.

## 5. Вердикт (round-04)

**APPROVED.**

Реализация round-04 корректно закрывает ревизию 2 (DEC-010, ADR-007, ADR-008):
- backend (process-model): `processInstanceId`/`processKey` (nullable) на задаче и в DTO;
  `launchable = state==initial && processInstanceId==null`; эндпоинт `POST /api/v1/tasks/{id}/process`
  (404/409/append «НЕ ОПРЕДЕЛЕНО», `@Transactional`); переходное «НЕ ОПРЕДЕЛЕНО» для
  `COMPLETED`/`TASK_COMPLETED`; резервная корреляция по `processInstanceId`; дедупликация по
  `sourceEventId`; DEBUG-логи (ADR-008, без PII); `undefinedState` в `TaskProperties`/`application.yml`;
- UI (process-ui): колонка «Процесс» (`-` при null, AC-10); `associateTaskProcess` →
  `POST /tasks/{id}/process` в `App.onLaunched` → `refresh` (AC-08/FR-07); иконка по
  `launchable` (AC-01/DEC-008), литерал `'СОЗДАНА'` только в JSDoc; контракт `tasksApi`
  не сломан (NFR-05).

Передача в TESTING возможна. Рекомендация тестировщику: обновить
`TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState` — индексы истории 3/4
(`COMPLETED`/`TASK_COMPLETED`) теперь «НЕ ОПРЕДЕЛЕНО», финал `PROCESS_COMPLETED` сохраняется;
покрыть сквозные AC-08 (409) / AC-09 / AC-10. `AC-01..AC-07` подтверждаются без регресса
(round-01/02/03 — APPROVED).

## 6. Открытые вопросы (round-04)

`Q-ARCH-*` — нет. Зафиксированный `Q-DEV-01` (IT-контракт ревизии 1 vs 2) — **подтверждён как
плановый хэндофф** (см. §4), нового вопроса архитектору не требует. Дизайн ревизии 2
однозначен (DEC-010 + ADR-007/ADR-008).

## 7. Риски (round-04)

- Передача в TESTING при 1 падении `TaskEventConsumerIT` (устаревший контракт ревизии 1):
  управляется плановой доработкой тестировщиком; к качеству реализации не относится.
- Контрактная зависимость «process-model ↔ process-ui» (поля процесса в DTO): обе части
  реализованы в этом цикле (developer + frontend); при сквозном e2e требуется согласованный
  выпуск — не нарушение (как в round-02).
- Ограничение (не новое): `processKey` в событии движка отсутствует → резервная запись
  идентификатора потребителем оставляет `processKey=null` (ADR-007 §5.5); UI корректно
  показывает только `processInstanceId` (`renderProcess`, `TaskListView.tsx:94-103`).
- Ограничение (design §5.6/§14): первопричина «статус не меняется» (корреляция по businessKey)
  не подтверждена сквозным live-e2e; ревизия 2 спроектирована избыточно (синхронное
  «НЕ ОПРЕДЕЛЕНО» + резервная корреляция + хранение `processInstanceId` + debug-логи).

---

# Review: TASK-008 — ARCHITECTURE_REVIEW, round-06 (ревизия 3 дизайна — финал, DEC-012..DEC-017, ADR-009/ADR-010)

- Роль: architect
- Раунд: 06
- Причина цикла: пересмотр дизайна (ревизия 3, финал по DEC-012..DEC-016) + поддержка
  решения по Q-DEV-01 (DEC-017). Проверка реализации **ревизии 3** `design.md` (разработчик,
  T-21..T-24: process-engine + process-model).
- Вердикт: **APPROVED**
- Дата: 2026-12-06
- Проверяемая база: `design.md` (ревизия 3, §2/§3.1/§3.1.1/§3.2/§4.2/§5.2/§5.5–§5.7/§8.2/§9.1/§11),
  `tasks.md` (T-21..T-24), `adr/ADR-009`, `adr/ADR-010`, `00-intake/decisions.md`
  (DEC-012..DEC-017), `00-intake/requirements.md` (AC-09, AC-04, NFR-01/NFR-02/NFR-05),
  `02-development/round-06/{plan.md,changes.md,self-check.md,step.json}`,
  `02-frontend/round-04/changes.md` (rev3 frontend — изменений нет, контракт состояния — строка).

> Примечание к ревизии: ниже зафиксирован итог round-06. Выводы и вердикты round-01
> (APPROVED), round-02 (APPROVED), round-04 (APPROVED) сохранены выше без изменений.

## 1. Что проверено (round-06)

Сверка реализации с ревизией 3 дизайна (источник состояния — `data.taskStatus`), включая
решение по Q-DEV-01 (DEC-017: `scriptTask` Groovy → `serviceTask`-делегат) и авто-прогресс
демо-процесса (DEC-016). Каждый пункт — по фактическому коду process-engine и process-model.

### 1.1 process-engine (дизайн §3.1/§3.1.1/§4.2; ADR-009, ADR-010; T-21/T-24)

| Пункт | Ожидание (ревизия 3) | Факт | Оценка |
|---|---|---|---|
| `event/TaskEventPayload` — поле `taskStatus` | компонент `String taskStatus` (nullable), **последним** — после `businessKey` | `event/TaskEventPayload.java:45-52` — record `(…, String businessKey, String taskStatus)`; поле 7-е (последнее), nullable | ✅ |
| node-слушатель: `taskStatus` из `getVariable("taskStatus")` | `TaskEventPublishingListener`: `(String) execution.getVariable("taskStatus")` | `TaskEventPublishingListener.java:63` | ✅ |
| task-слушатель: `taskStatus` из `getVariable("taskStatus")` | `TaskEventPublishingTaskListener`: `(String) delegateTask.getVariable("taskStatus")` | `TaskEventPublishingTaskListener.java:63` | ✅ |
| `ProcessCompletionListener`: `taskStatus` | `(String) execution.getVariable("taskStatus")` | `ProcessCompletionListener.java:52` | ✅ |
| BPMN — структура демо-процесса | `startEvent → setTaskStatus(serviceTask, SetTaskStatusDelegate) → sampleTask(serviceTask autocomplete) → endEvent`; node-слушатели start/end на `sampleTask`; task-слушатели удалены; process-level `end` → `PROCESS_COMPLETED` | `bpmn/sample-process.bpmn:12-34`: `startEvent → setTaskStatus (camunda:delegateExpression=${setTaskStatusDelegate}) → sampleTask (${sampleAutoCompleteDelegate}) → endEvent`; node-слушатели start/end на `sampleTask` (`:27-28`); task-слушатели **удалены** (комментарий `:29-30`); process-level `end` → `processCompletionListener` (`:10`) | ✅ |
| `taskStatus` задаётся **до** публикующего узла | `setTaskStatus` выполняется до входа в `sampleTask` → `data.taskStatus` непуст на всех событиях | `sample-process.bpmn:18-19` (`setTaskStatus`), `:23-24` (`sampleTask`) — порядок `flow2` (`:20`) гарантирует установку до публикации | ✅ |
| `setTaskStatus` — Groovy `scriptTask` заменён на `serviceTask`-делегат (DEC-017) | Java-делегат `SetTaskStatusDelegate` (без новой зависимости), ставит `taskStatus='На согласовании'` | `delegate/SetTaskStatusDelegate.java:23-32` — `@Component("setTaskStatusDelegate")`, `execute` → `execution.setVariable("taskStatus", "На согласовании")`; BPMN `:18-19` — `serviceTask` (не `scriptTask`); grep по `process-engine` — **нет** Groovy/`scriptFormat`/зависимости | ✅ |
| `SampleAutoCompleteDelegate` (новый) | no-op `JavaDelegate` (авто-завершение `sampleTask`) | `delegate/SampleAutoCompleteDelegate.java:24-30` — `@Component("sampleAutoCompleteDelegate")`, no-op `execute` | ✅ |
| Цепочка демо `STARTED → COMPLETED → PROCESS_COMPLETED` (DEC-016, ADR-010) | 3 события; `TASK_*` для serviceTask не публикуются | BPMN: node-слушатели только на `sampleTask` (start/end → STARTED/COMPLETED), process-level end → PROCESS_COMPLETED; task-слушателей нет. Согласуется с ADR-010 | ✅ |
| `data.taskStatus` непуст в демо | = «На согласовании» на STARTED/COMPLETED/PROCESS_COMPLETED | `SetTaskStatusDelegate` ставит переменную до публикующего узла; слушатели читают её → непуста | ✅ |
| Unit-тесты process-engine под новую сигнатуру | `CloudEventTest`, `KafkaTaskEventPublisherTest`, слушатели — 7-арг.; проверка `taskStatus` | `CloudEventTest:40,61`, `KafkaTaskEventPublisherTest:57,81`, `TaskEventPublishingListenerTest:60,85`, `TaskEventPublishingTaskListenerTest:62,86`, `ProcessCompletionListenerTest:51,68`, `SetTaskStatusDelegateTest` (новый). `-am test`: process-engine **53**, failures 0 | ✅ |

> **Примечание к DEC-017 (отклонение от литерального образца design §3.1.1).** `design.md`
> §3.1.1 приводит `scriptTask setTaskStatus` с `scriptFormat="groovy"`. Фактическая реализация
> (и `tasks.md` T-24) использует `serviceTask` `setTaskStatus` с Java-делегатом
> `SetTaskStatusDelegate`. Это **санкционированное решение менеджера DEC-017** (ответ на блокер
> Q-DEV-01 — отсутствие Groovy/JSR-223 движка в проекте), формально не требующее новой
> ревизии ADR: ADR-010 (вариант «serviceTask/script, устанавливающий taskStatus», DEC-016)
> допускает serviceTask-подход, а DEC-017 явно уточняет механизм
> («scriptTask → serviceTask-делегат»). Поведение идентично замыслу (variable задаётся до
> публикующего узла); NFR-02 (без новых зависимостей) соблюдён. **Не нарушение.**

### 1.2 process-model (дизайн §3.2/§5.5/§8.2/§9.1; ADR-009; T-23)

| Пункт | Ожидание (ревизия 3) | Факт | Оценка |
|---|---|---|---|
| `event/TaskEventPayload` — поле `taskStatus` | зеркало контракта движка (+ `taskStatus`) | `event/TaskEventPayload.java:27-34` — record `(…, String businessKey, String taskStatus)`; **+** обратно-совместимый 6-арг. конструктор (`:43-47`, `taskStatus=null`) | ✅ |
| `TaskEventService.applyProcessEvent` — источник состояния | `stateText = (taskStatus не пуст) ? taskStatus : (taskDefinitionKey не пуст ? "! " + taskDefinitionKey : «ЗАВЕРШЕНО»)` (DEC-012/014) | `TaskEventService.java:154-162` (`stateTextFor`): `taskStatus` непуст → `taskStatus`; иначе `taskDefinitionKey` непуст → `"! " + taskDefinitionKey`; иначе → **«ЗАВЕРШЕНО»** (DEC-014) | ✅ |
| Удалены ветки `undefinedState`/`eventStateMapping` (DEC-015) | не используются как источник | `TaskEventService.java` `stateTextFor` не ссылается на них; `TaskProperties` — только `initialState`/`kafka.topic` (`TaskProperties.java:40-64`), поля `undefinedState`/`eventStateMapping` **удалены** | ✅ |
| Резервная запись `processInstanceId` при `null` (ADR-007) | сохраняется | `TaskEventService.java:128-133` | ✅ |
| Дедупликация по `sourceEventId` (ADR-004) | сохраняется | `TaskEventService.java:103-110` | ✅ |
| `TaskService.associateProcess` — без append «НЕ ОПРЕДЕЛЕНО» | убрана запись состояния; остаются установка полей + guard 409 | `TaskService.java:208-218` — guard `processInstanceId!=null` → 409 (`:211-213`), установка `processInstanceId`/`processKey` (`:214-215`), **нет** `stateRepository.save(...)` | ✅ |
| `launchable`-логика | `state==initial && processInstanceId==null` — без изменений (AC-08) | `TaskService.isLaunchable:183-187` → не изменено, совпадает | ✅ |
| `kafka/TaskEventConsumer` — чтение/передача `taskStatus`+`taskDefinitionKey` | читать из `data`, передать в `applyProcessEvent` | `TaskEventConsumer.java:90-92` (чтение), `:117-118` (передача 6-арг.) | ✅ |
| DEBUG-лог с `taskStatus`/`taskDefinitionKey` (ADR-008 §9.1, доп. DEC-012) | при приёме и при применении | `TaskEventConsumer.java:94-98` (приём: `taskStatus`, `taskDefinitionKey`); `TaskEventService.java:135-139` (применение: `taskStatus`, `taskDefinitionKey`, прошлое→новое) | ✅ |
| `application.yml` | удалены `event-state-mapping`/`undefined-state`; комментарий (DEC-015) | `application.yml:33-36` — ключи удалены, комментарий-обоснование; `logging.level` (`:41-44`) — INFO по умолчанию | ✅ |
| Unit-тесты process-model | `applyProcessEvent…UsesTaskStatusWhenPresent`/`…FallsBackToNotDefinitionKeyWhenTaskStatusBlank`/`…UsesCompletedWhenBothBlank`; `associateProcessWritesProcessFieldsWithoutStateAppend`; `TaskPropertiesTest` без удалённых ключей | `TaskEventServiceTest.java:75,103,124` (`applyProcessEventUsesTaskStatusWhenPresent`/`…FallsBackToNotDefinitionKeyWhenTaskStatusBlank`/`…UsesCompletedWhenBothBlank`), `:149,169,187,200,219,237` (дедупликация/seq/404/резервная запись). `TaskServiceTest:453` (`associateProcessWritesProcessFieldsWithoutStateAppend`). `TaskPropertiesTest` — нет `eventStateMapping`/`undefinedState`. `-am test`: process-model **69**, failures 0 | ✅ |

### 1.3 process-ui/frontend (ревизия 3)

По ревизии 3 `process-ui` **изменений нет** (состояние — открытая строка `state`; колонка
«Состояние» отображает значение, записанное потребителем из `taskStatus`/fallback). Контракт
DTO задачи не меняется (`state: string`). `02-frontend/round-04/changes.md` — изменения только
ревизии 2 (colонка «процесс», `associateTaskProcess`), ревизия 3 их не затрагивает. **Без
регресса** — подтверждено (контракт состояния — строка, из дизайна).

## 2. Критерии приёмки ревизии 3 — способ проверки (design.md §11)

| AC | Способ проверки (ревизия 3) | Статус | Примечание (round-06) |
|---|---|---|---|
| AC-04 (в части DEC-016) | IT движка: демо само доходит до `PROCESS_COMPLETED`, цепочка `STARTED → COMPLETED → PROCESS_COMPLETED`, статус из `data.taskStatus` | ✅ (unit-механизм) | BPMN → авто-прогресс (serviceTask авто-завершение); `data.taskStatus` непуст на всех событиях; порядок 3 события. Сквозной IT — зона тестировщика (см. §4) |
| AC-09 (переопределён DEC-012/014) | состояние = `taskStatus` | fallback `! <key>` | **«ЗАВЕРШЕНО»** при пустых обоих; **нет** «НЕ ОПРЕДЕЛЕНО»; `associateProcess` не создаёт запись | ✅ (unit-механизм) | `TaskEventService.stateTextFor` (`:154-162`) реализует формулу; `taskStatus`-тесты (`:75,103,124`); `associateProcess` без append («СОЗДАНА» до события). Сквозной IT — зона тестировщика |
| NFR-02 (без новых зависимостей) | Groovy не добавлен; заменён делегатом | ✅ | `pom.xml` — без новых зависимостей; grep Groovy — только комментарии; `-am test` зелёный без правок `pom.xml` |
| NFR-05 (обратная совместимость) | nullable-поле `taskStatus` в `data`; контракт событий/DTO не сломан | ✅ | движок — добавочное nullable-поле (7-е); process-model-`TaskEventPayload` — 6-арг. обратно-совместимый конструктор; прочие поля не изменены |
| AC-08 / AC-10 | `launchable`, `processInstanceId`/`processKey`, колонка «процесс» | ✅ (без регресса) | логика `isLaunchable`/`associateProcess`, DTO и UI (rev2) — не изменены ревизией 3 |

`AC-01..AC-07`, `AC-10` — без регресса (реализованы ревизиями 1/2, APPROVED round-01/02/04);
ревизия 3 их процессуально не затрагивает (изменения локализованы в process-engine +
process-model — NFR-05).

## 3. Нарушения (violations, round-06)

**Критичных нарушений не обнаружено.** Реализация соответствует `design.md` (ревизия 3,
финал), ADR-009, ADR-010 и решениям DEC-012..DEC-017 по всем проверенным пунктам —
backend (process-engine + process-model); UI — без изменений (rev3). Формальных дефектов
(файл+строка), требующих REWORK, — нет.

### Минорные наблюдения (не блокируют, REWORK не требуется)

1. `process-model/.../controller/TaskController.java:103` и `dto/TaskProcessLink.java:14` —
   javadoc по-прежнему описывает эндпоинт `POST /tasks/{id}/process` как «пишет …
   запись состояния «НЕ ОПРЕДЕЛЕНО» (AC-09)», тогда как по ревизии 3 (DEC-012/015) запись
   состояния **не** добавляется (состояние до первого события = «СОЗДАНА»). Устаревшая
   документация; на поведение не влияет, логика корректна. Кандидат на косметическую
   правку javadoc.
2. `process-model/.../service/TaskEventService.java:56,59-67` — поле `taskProperties`
   остаётся в конструкторе/полях, хотя после удаления `eventStateMapping`/`undefinedState`
   (DEC-015) в `TaskEventService` больше не используется (источник состояния — параметры
   `taskStatus`/`taskDefinitionKey`). Отмечено разработчиком в `self-check.md`/`changes.md`
   («можно удалить при следующей ревизии»). Мёртвое поле — не нарушение, кандидат на чистку.
3. `changes.md`/`self-check.md` называют unit-тесты маппинга `usesTaskStatusWhenPresent` и
   др., тогда как фактические имена — `applyProcessEventUsesTaskStatusWhenPresent` и т.п.
   (`TaskEventServiceTest.java:75,103,124`). Косметика, на покрытие не влияет.
4. `SetTaskStatusDelegateTest.java:34-37` — тест `taskStatusValueMatchesConstant` проверяет
   лишь, что тестовая константа равна литералу «На согласовании»; реальное значение делегата
   косвенно покрывается `executeSetsTaskStatusVariable` (`:30` — verify `setVariable` с тем же
   литералом). Надёжность достаточная, но тест частично самореференсят; косметика.

## 4. Q-DEV-01 → DEC-017 — подтверждение соответствия (НЕ нарушение)

Блокер разработчика **Q-DEV-01** (в `process-engine` отсутствует Groovy/JSR-223 движок —
`scriptTask setTaskStatus` с `scriptFormat="groovy"` не выполнялся, сборка падала на
`Can't find scripting engine for 'groovy'`) **закрыт решением менеджера DEC-017**
(вариант B): `setTaskStatus` реализован **serviceTask-делегатом** `SetTaskStatusDelegate`
(Java, `@Component`), задающим processVariable `taskStatus='На согласовании'`; новая
зависимость не требуется (NFR-02); `SampleAutoCompleteDelegate` остаётся.

**Подтверждаю:** реализация соответствует DEC-017 — (а) `SetTaskStatusDelegate` использует
Java-делегат вместо Groovy-скрипта; (б) BPMN — `serviceTask` `setTaskStatus` с
`camunda:delegateExpression="${setTaskStatusDelegate}"` (префикс `camunda:` соблюдён —
найдено на сборке `ENGINE-09005`); (в) Groovy-зависимость/`scriptFormat` в проекте **отсутствует**
(grep — только комментарии); (г) `pom.xml` **не изменялся**. Отклонение от литерального
образца design §3.1.1 — санкционированное, не требующее новой ADR-ревизии (см. §1.1 Примечание).

## 5. Падения `./mvnw -B verify` — плановый хэндофф тестировщику (НЕ нарушение)

`./mvnw -B -pl process-engine,process-model -am verify` **не зелёный**: единичные падения —
**только** `*IT.java` (зона тестировщика):
- **process-model** `TaskEventConsumerIT` (6 тестов): состояние `! sampleTask` (fallback) вместо
  `STARTED`/`PROCESS_COMPLETED` — в IT payload публикуется через 6-арг. конструктор по-старому
  (`taskStatus=null` → fallback по DEC-012); `consumerUsesReserveCorrelation…`/`TaskProcessLinkIT`
  — «НЕ ОПРЕДЕЛЕНО» вместо «СОЗДАНА» (DEC-015).
- **process-engine** `ProcessLifecycleEventsIT.startAndCompletePublishesFiveHybridEventsInOrder`,
  `ProcessStartWithTaskIdIT`: «ожидается одна активная user-task» — демо теперь полностью
  автоматический (serviceTask), активного user-task **нет** (DEC-016).

Это **зона тестировщика** (`*IT.java`, `src/test/resources/it/**`): разработчик корректно
**не правил** IT (AGENTS.md, зоны записи). Причины — **по ревизии 3 + DEC-016/017**:
(1) число событий демо 5 → 3 (`STARTED → COMPLETED → PROCESS_COMPLETED`, `TASK_*` для
serviceTask не публикуются); (2) **нет активного user-task** у демо; (3) **источник состояния**
изменился (`taskStatus`/fallback/«ЗАВЕРШЕНО» вместо имени `eventType`/«НЕ ОПРЕДЕЛЕНО»).

**Подтверждаю как плановый хэндофф тестировщику в TESTING**, а НЕ как дефект реализации.
Это НЕ нарушение архитектуры ревизии 3: изменения контракта IT — прямое следствие
одобренного пользователем решения (DEC-012..DEC-017). Открытый `Q-ARCH`-вопрос не требуется;
ссылка на решения — DEC-012/013/014/015/016/017 и ADR-009/010. Groovy-блокер снят — падений
`Can't find scripting engine for 'groovy'` больше нет.

## 6. Вердикт (round-06)

**APPROVED.**

Реализация round-06 корректно закрывает ревизию 3 дизайна:
- **process-engine:** `TaskEventPayload` + `taskStatus` (nullable, после `businessKey`);
  заполнение из `getVariable("taskStatus")` в node-/task-/process-слушателях;
  демо-BPMN `startEvent → setTaskStatus (serviceTask-делегат, DEC-017) → sampleTask
  (serviceTask-авто-завершение, DEC-016) → endEvent`; node-слушатели start/end на `sampleTask`;
  task-слушатели удалены; process-level `end` → `PROCESS_COMPLETED` (ADR-003); цепочка
  `STARTED → COMPLETED → PROCESS_COMPLETED`. Новой зависимости нет (NFR-02), Groovy снят (DEC-017).
- **process-model:** состояние из `data.taskStatus` / fallback `"! " + taskDefinitionKey` /
  «ЗАВЕРШЕНО» (DEC-014); снятие постоянного «НЕ ОПРЕДЕЛЕНО» и удаление
  `undefinedState`/`eventStateMapping` (DEC-015); `associateProcess` без append состояния
  (до события — «СОЗДАНА»); корреляция/дедупликация/`launchable` — без изменений (AC-08);
  DEBUG-лог + `taskStatus`/`taskDefinitionKey` (ADR-008); `application.yml` — ключи удалены.
- **process-ui:** без изменений (контракт состояния — строка), ревизия 3 не регрессирует UI.

AC-09 (переопределён DEC-012/014) и NFR-02 (без новых зависимостей) подтверждены.
Передача в TESTING возможна. **Рекомендация тестировщику:** обновить контракт `*IT.java` —
(1) цепочка демо 5 → 3 события (`STARTED → COMPLETED → PROCESS_COMPLETED`); (2) ожидать
`data.taskStatus` («На согласовании») и состояние из `taskStatus`/fallback/«ЗАВЕРШЕНО»
вместо имени `eventType`/«НЕ ОПРЕДЕЛЕНО»; (3) убрать ожидание активного user-task у демо
(только serviceTask); (4) `associateProcess` → состояние до первого события «СОЗДАНА»
(без записи «НЕ ОПРЕДЕЛЕНО»). Сквозные AC-04/AC-06/AC-09 — в TESTING. `AC-01..AC-08`, `AC-10`
подтверждаются без регресса (round-01/02/04 — APPROVED).

## 7. Открытые вопросы (round-06)

`Q-ARCH-*` — нет. Все вопросы ревизии 3 закрыты решениями менеджера/пользователя:
Q-ARCH-04 → DEC-013/DEC-014; Q-ARCH-05 → DEC-015; Q-TEST-02 → DEC-016; Q-DEV-01 → DEC-017
(подтверждён в §4). Новых вопросов архитектору не требуется.

## 8. Риски (round-06)

- Передача в TESTING при падениях IT (`*IT.java` — только зона тестировщика): управляется
  плановой доработкой тестировщика (см. §5); к качеству реализации (backend) не относится.
- Ограничение (не новое, из дизайна): `processKey` в событии движка отсутствует → резервная
  запись потребителем оставляет `processKey=null`; UI корректно показывает только
  `processInstanceId` (`renderProcess`).
- Осознанное следствие DEC-013/014: в демо `taskStatus` сохраняется до конца процесса →
  финальное состояние «На согласовании» (а не «ЗАВЕРШЕНО»). Соответствует букве решений;
  «ЗАВЕРШЕНО» — терминальная метка-предохранитель для пустых `taskStatus`/`taskDefinitionKey`.
- Минорные замечания §3 (устаревший javadoc, мёртвое поле `taskProperties` в
  `TaskEventService`, неточные имена тестов в `changes.md`, самореферентный тест делегата) —
  косметика, на поведение/гарантии не влияют; кандидаты на чистку в следующих раундах.

---

# Review: TASK-008 — ARCHITECTURE_REVIEW, round-08 (ревизия 5 дизайна, DEC-020 + DEC-020-a, ADR-009 rev5)

- Роль: architect
- Раунд: 08
- Причина цикла: пересмотр дизайна (ревизия 5, DEC-020/DEC-020-a — явный маппинг
  состояния по типу события) после APPROVED_BY_USER. Проверка реализации **ревизии 5**
  `design.md` (разработчик, T-23 уточнена + T-25: process-model).
- Вердикт: **APPROVED**
- Дата: 2026-12-06
- Проверяемая база: `design.md` (ревизия 5, §2/§3.2/§5.5/§5.6/§5.7/§8.2/§11/§12/§14),
  `tasks.md` (T-23, T-25), `adr/ADR-009-task-status-source.md` (ревизия 5),
  `00-intake/decisions.md` (DEC-012..DEC-016 + DEC-019 + **DEC-020 + DEC-020-a**),
  `00-intake/requirements.md` (AC-04, AC-09), `01-architecture/approval.md`
  (ревизия 5 — APPROVED_BY_USER), `02-development/round-08/{plan.md,changes.md,self-check.md,step.json}`,
  код `process-model/src/main/java/net/tyt/process/model/{service/TaskEventService.java,
  kafka/TaskEventConsumer.java}` и unit-тесты
  `process-model/src/test/java/net/tyt/process/model/{service/TaskEventServiceTest.java,
  kafka/TaskEventConsumerTest.java}`.

> Примечание к ревизии: ниже зафиксирован итог round-08. Выводы и вердикты round-01
> (APPROVED), round-02 (APPROVED), round-04 (APPROVED), round-06 (APPROVED) сохранены
> выше без изменений.

## 1. Что проверено (round-08)

Сверка реализации ревизии 5 дизайна — **явный и простой маппинг состояния задачи по типу
события** (DEC-020 + DEC-020-a). Ревизия 5 затрагивает **только** process-model
(`TaskEventService`/`TaskEventConsumer` + unit-тесты); `process-engine`, `process-ui`,
`process-gateway` — без изменений.

### 1.1 process-model — `stateTextFor` / `applyProcessEvent` (ADR-009 rev5, T-23/T-25)

| Пункт | Ожидание (ревизия 5, design §3.2/§5.5; ADR-009 rev5) | Факт | Оценка |
|---|---|---|---|
| Сигнатура `stateTextFor(eventType, taskStatus, taskDefinitionKey)` | `eventType` — первым аргументом; 3 аргумента | `TaskEventService.java:158-159` — `private String stateTextFor(String eventType, String taskStatus, String taskDefinitionKey)` | ✅ |
| `PROCESS_COMPLETED` → «ЗАВЕРШЕНО» | **всегда**, независимо от `taskStatus`/`taskDefinitionKey`; фолбэк `! <key>` не применяется (DEC-019/020) | `:160-162` — `if ("PROCESS_COMPLETED".equals(eventType)) return "ЗАВЕРШЕНО";` | ✅ |
| `COMPLETED` → «НЕ ОПРЕДЕЛЕНО» | **всегда**, явное значение по типу события, **без** вложенного фолбэка `! <key>` (DEC-020) | `:163-165` — `if ("COMPLETED".equals(eventType)) return "НЕ ОПРЕДЕЛЕНО";` | ✅ |
| `STARTED`/`TASK_*` → `taskStatus` | источник — `data.taskStatus` (DEC-012); при непустом — он сам | `:166-168` — `if (taskStatus != null && !taskStatus.isBlank()) return taskStatus;` | ✅ |
| `STARTED`/`TASK_*`, пустой `taskStatus` → `"! " + taskDefinitionKey` | фолбэк **только** в ветке `STARTED` (DEC-020-a) | `:169` — `return "! " + taskDefinitionKey;` | ✅ |
| `taskDefinitionKey` используется **только** в ветке `STARTED` | не применяется для `COMPLETED`/`PROCESS_COMPLETED` | `taskDefinitionKey` участвует только в финальном `return "! " + taskDefinitionKey;`, достижимом исключительно когда `eventType` ≠ `PROCESS_COMPLETED` и ≠ `COMPLETED` и `taskStatus` пуст | ✅ |
| `COMPLETED` **не** использует `! <key>` | вердикт DEC-020 — без вложенного фолбэка | ветка `COMPLETED` возвращает «НЕ ОПРЕДЕЛЕНО» напрямую, без обращения к `taskDefinitionKey` | ✅ |
| Сигнатура `applyProcessEvent(taskId, eventType, eventId, processInstanceId, taskStatus, taskDefinitionKey)` | передаёт `eventType` + `taskStatus` + `taskDefinitionKey` | `TaskEventService.java:92-94` — `applyProcessEvent(UUID taskId, String eventType, String eventId, String processInstanceId, String taskStatus, String taskDefinitionKey)`; вызывает `stateTextFor(eventType, taskStatus, taskDefinitionKey)` (`:115`) | ✅ |
| Код простой/понятный, без вложенного фолбэка | явное требование простоты DEC-020 | `stateTextFor` — линейная цепочка из 2 `if` по `eventType` + `taskStatus`-условие + fallback; без вложенной тернарной каскадной вложенности | ✅ |
| Нет новых зависимостей | NFR-02 | импорты — `java.time.Clock`, `java.util.Optional`, `java.util.UUID`, репозитории, `org.slf4j`, `org.springframework.*`; новых внешних зависимостей **нет** | ✅ |
| Удалена неиспользуемая инъекция `taskProperties` | (минорное замечание round-06: мёртвое поле) | конструктор `:60-66` — только `TaskRepository`, `TaskStateRepository`, `Clock`; поле `taskProperties` **удалено** | ✅ |
| `TaskEventConsumer` передаёт `eventType`/`taskStatus`/`taskDefinitionKey` | чтение из `data`, передача в `applyProcessEvent` | `TaskEventConsumer.java:84,90-92` (чтение), `:116-118` — `applyProcessEvent(taskId, eventType, eventId, processInstanceId, taskStatus, taskDefinitionKey)` | ✅ |

### 1.2 process-model — прочие пункты ревизии 5 (без регресса от rev3/rev4)

| Пункт | Ожидание | Факт | Оценка |
|---|---|---|---|
| Удалены `undefinedState`/`eventStateMapping` (DEC-015) | не используются; `TaskProperties` только `initialState`/`kafka.topic` | `stateTextFor`/`applyProcessEvent` на них не ссылаются; `TaskProperties` — rev3/rev4 удалены (подтверждено round-06, изменений нет) | ✅ |
| Дедупликация по `sourceEventId` (ADR-004) | сохраняется | `TaskEventService.java:102-109` | ✅ |
| Резервная запись `processInstanceId` (ADR-007, AC-08) | сохраняется | `:128-133` | ✅ |
| `taskStatus`/`taskDefinitionKey`/`eventType` в DEBUG-логе (ADR-008 §9.1) | сохраняется (rev3) | `:135-139` — DEBUG применения с `eventType`/`taskStatus`/`taskDefinitionKey`/прошлое→новое | ✅ |
| `launchable`/корреляция/`associateProcess` | без изменений (rev2/3) | не затронуты rev5; `associateProcess` без append «НЕ ОПРЕДЕЛЕНО» (rev3) | ✅ |

### 1.3 unit-тесты (T-23/T-25, ревизия 5)

| Пункт | Ожидание | Факт | Оценка |
|---|---|---|---|
| `STARTED` + непустой `taskStatus` → `taskStatus` | `applyProcessEventUsesTaskStatusWhenPresent` | `TaskEventServiceTest.java:74-99` — `"STARTED"` + «На согласовании» → saved.state == «На согласовании» | ✅ |
| `STARTED` + пустой `taskStatus` + `taskDefinitionKey` → `! <key>` (DEC-020-a) | тест фолбэка на `STARTED` | `:102-120` — `applyProcessEventFallsBackToTaskDefinitionKeyOnStartedWhenTaskStatusBlank` («STARTED», «  », `sampleTask`) → `"! sampleTask"` | ✅ |
| `COMPLETED` (+непустой `taskStatus`) → «НЕ ОПРЕДЕЛЕНО» (без `! <key>`) | тест на явное значение по типу события | `:123-142` — `applyProcessEventMapsCompletedToUndefinedDespiteTaskStatus` → «НЕ ОПРЕДЕЛЕНО» | ✅ |
| `PROCESS_COMPLETED` (+непустой `taskStatus`) → «ЗАВЕРШЕНО» (DEC-019/020) | тест терминального | `:145-164` — `applyProcessEventMapsProcessCompletedToDoneDespiteTaskStatus` → «ЗАВЕРШЕНО» | ✅ |
| `PROCESS_COMPLETED` (+пустые оба) → «ЗАВЕРШЕНО» (не `! null`, не предыдущее) | тест | `:167-187` — `applyProcessEventUsesDoneWhenProcessCompletedAndBothBlank` (null, null) → «ЗАВЕРШЕНО» | ✅ |
| Конструктор сервиса без `TaskProperties` | соответствует новой сигнатуре | `TaskEventServiceTest.java:57-58` — `new TaskEventService(taskRepository, stateRepository, Clock.fixed(...))` | ✅ |
| `TaskEventConsumerTest` — корректная передача параметров | порядок `(eventType, …, taskStatus, taskDefinitionKey)` | `:115-118,124-125,136-137,145-146` — `applyProcessEvent(..., "STARTED", eventId, "pi1", TASK_STATUS, TASK_KEY)` | ✅ |

## 2. Критерии приёмки ревизии 5 — способ проверки (design.md §11)

| AC | Способ проверки (ревизия 5) | Статус | Примечание (round-08) |
|---|---|---|---|
| AC-09 (переопределён DEC-012/014 + DEC-019 + DEC-020/DEC-020-a) | IT/юнит потребителя: `STARTED`+непустой `taskStatus` → `taskStatus`; `STARTED`+пустой → `! <key>`; `COMPLETED` → «НЕ ОПРЕДЕЛЕНО» (без `! <key>`); `PROCESS_COMPLETED` → всегда «ЗАВЕРШЕНО»; `associateProcess` не создаёт запись «НЕ ОПРЕДЕЛЕНО» | ✅ (unit-механизм) | `stateTextFor` (`:158-170`) и покрывающие тесты §1.3 реализуют формулу ревизии 5; `associateProcess` без записи состояния (rev3, без изменений). Сквозной IT — зона тестировщика (см. §4) |
| AC-04 | IT потребителя (`@EmbeddedKafka`, end-to-end): демо доходит до `PROCESS_COMPLETED`, цепочка `STARTED → COMPLETED → PROCESS_COMPLETED`; `STARTED` → `taskStatus`/`! <key>`, `COMPLETED` → «НЕ ОПРЕДЕЛЕНО», финал «ЗАВЕРШЕНО» | ✅ (unit-механизм; сквозной — зона тестировщика) | `process-engine`/BPMN без изменений (rev3/rev4, round-06 APPROVED); маппинг в `stateTextFor` подтверждён; сквозной end-to-end — TESTING |
| NFR-02 (без новых зависимостей) | без новой зависимости | ✅ | импорты/конструктор без внешних новых зависимостей; `pom.xml` не изменялся |
| NFR-05 (обратная совместимость) | контракт событий/DTO не сломан | ✅ | изменена только **логика маппинга** process-model (T-23/T-25); контракт события (`taskStatus`, nullable) и DTO без изменений |
| AC-08 / AC-10 (без регресса) | `launchable`, `processInstanceId`/`processKey`, колонка «процесс» | ✅ (без регресса) | rev2/rev3, не затронуты rev5 |

`AC-01..AC-08`, `AC-10` — без регресса (реализованы ревизиями 1/2/3, APPROVED
round-01/02/04/06); ревизия 5 процессуально их не затрагивает (изменения локализованы
в process-model — NFR-05).

## 3. Нарушения (violations, round-08)

**Критичных нарушений не обнаружено.** Реализация соответствует `design.md` (ревизия 5),
ADR-009 (rev5), решениям DEC-020/DEC-020-a (и DEC-019) по всем проверенным пунктам —
process-model (backend); `process-engine`/`process-ui`/`process-gateway` — без изменений.
Формальных дефектов (файл+строка), требующих REWORK, — нет.

### Минорные наблюдения (не блокируют, REWORK не требуется)

1. `TaskEventService.stateTextFor` объявлен `private` (хелпер), тогда как в `design.md`
   §3.2/§5.5 и `approval.md` формула описана как `stateTextFor(...)` — без требования
   публичности. Влияния нет; логика полностью покрыта через `applyProcessEvent` (тесты
   §1.3 вызывают именно публичный `applyProcessEvent`). Косметика.
2. `applyProcessEventMapsCompletedToUndefinedDespiteTaskStatus` использует
   `TASK_KEY` (не пустой) в аргументах — но в ветке `COMPLETED` `taskDefinitionKey`
   игнорируется. Тест корректно проверяет, что `COMPLETED` даёт «НЕ ОПРЕДЕЛЕНО» «даже при
   непустом taskStatus»; наличие непустого `taskDefinitionKey` дополнительно подтверждает
   его **неиспользование** (что и требуется по DEC-020). Надёжность достаточная.
3. Прошлое минорное замечание round-06 (мёртвое поле `taskProperties` в `TaskEventService`)
   **устранено** — инъекция удалена в round-08 (§1.1). Положительный итог.

## 4. Падения `./mvnw -B -pl process-model -am verify` — плановый хэндофф тестировщику (НЕ нарушение)

`./mvnw -B -pl process-model -am verify` **не зелёный**: unit-фаза **BUILD SUCCESS**
(`Tests run: 71, Failures: 0, Errors: 0`), падают **только** 2 интеграционных теста
тестировщика `*IT.java` (`TaskEventConsumerIT`), написанные под rev3/rev4:

- `consumerAppliesProcessEventsUpToCompletedState` (`TaskEventConsumerIT.java:141`):
  `expected: "На согласовании" but was: "НЕ ОПРЕДЕЛЕНО"` — по rev3/4 тест ожидал `taskStatus`
  («На согласовании») для **всех** 3 событий; по rev5 (DEC-020) `COMPLETED` (индекс 2) →
  **«НЕ ОПРЕДЕЛЕНО»**;
- `consumerFallsBackToNotDefinitionKeyWhenTaskStatusBlank` (`:186`): тест на событии
  **`COMPLETED`** с `taskStatus=null` ожидал `"! sampleTask"` (старый фолбэк на `COMPLETED`);
  по rev5 (DEC-020-a) фолбэк `! <key>` применяется **только** к `STARTED`, для `COMPLETED` →
  **«НЕ ОПРЕДЕЛЕНО»**.

Это **зона тестировщика** (`process-model/src/test/java/.../TaskEventConsumerIT.java` —
`*IT.java`): разработчик корректно **не правил** IT (AGENTS.md, зоны записи). Причины —
**прямое следствие** одобренного пользователем изменения маппинга `COMPLETED` по rev5
(DEC-020) и переноса фолбэка `! <key>` на `STARTED` (DEC-020-a). Ожидание обновления
контракта `*IT.java` предусмотрено `design.md` §11 (AC-09, AC-04 — «ревизия 5») и
`tasks.md` (T-23/T-25, «Ожидаемые интеграционные тесты», ревизия 4/5).

**Подтверждаю как плановый хэндофф тестировщику в TESTING**, а НЕ как дефект реализации.
Это НЕ нарушение архитектуры ревизии 5: изменение контракта IT — следствие
DEC-020/DEC-020-a (плюс сохранённый финал «ЗАВЕРШЕНО» по DEC-019). Открытый `Q-ARCH`-вопрос
не требуется; ссылки на решения — DEC-019/DEC-020/DEC-020-a и ADR-009 (rev5).

## 5. Q-DEV-02 / Q-DEV-03 — согласование (subagent developer → manager; подтверждение архитектора)

Оба вопроса зафиксированы разработчиком в `02-development/round-08/questions-to-manager.md`.
**Подтверждаю их корректность и согласованность с ревизией 5 дизайна** — они не являются
архитектурными вопросами (`Q-ARCH-*` не требуется), а представляют собой плановый хэндофф
и уточнение для тестировщика:

- **Q-DEV-02** — падение `-am verify` на 2 IT `TaskEventConsumerIT` (rev3/rev4). Согласен:
  это плановый хэндофф тестировщику (см. §4), а НЕ дефект. Рекомендация разработчика
  **вариант A** (тестировщик обновляет `*IT.java` под rev5) — верная; подтверждаю.
- **Q-DEV-03** — для проверки фолбэка `! <key>` тест `consumerFallsBackToNotDefinitionKeyWhenTaskStatusBlank`
  должен перейти с `COMPLETED` на **`STARTED`** (по DEC-020-a фолбэк применяется только к
  `STARTED`). Согласен: рекомендация **вариант A** — корректна и полностью соответствует
  ревизии 5 дизайна. Иначе (вариант B — оставить `COMPLETED`) тест перестал бы проверять
  фолбэк «по назначению» и проверял бы только «НЕ ОПРЕДЕЛЕНО».

Архитектурных решений по этим вопросам не требуется; дизайн ревизии 5 (ADR-009) уже
однозначен и фиксирует ожидаемое поведение.

## 6. Вердикт (round-08)

**APPROVED.**

Реализация round-08 корректно закрывает ревизию 5 дизайна (DEC-020 + DEC-020-a, ADR-009
rev5):
- **process-model (T-23/T-25):** `stateTextFor(eventType, taskStatus, taskDefinitionKey)` —
  **явный и простой маппинг по типу события**: `PROCESS_COMPLETED` → всегда **«ЗАВЕРШЕНО»**
  (DEC-019/020), `COMPLETED` → всегда **«НЕ ОПРЕДЕЛЕНО»** (DEC-020, **без** вложенного
  фолбэка `! <key>`), `STARTED`/`TASK_*` → `taskStatus` / при пустом **`"! " +
  taskDefinitionKey`** (DEC-020-a). `taskDefinitionKey` используется **только** в ветке
  `STARTED`; `COMPLETED` **не** использует `! <key>`. `applyProcessEvent` принимает и
  передаёт `eventType`+`taskStatus`+`taskDefinitionKey`. Удалена неиспользуемая инъекция
  `taskProperties` (закрыто минорное замечание round-06). Код простой, без новых
  зависимостей (NFR-02); `process-engine`/`process-ui`/`process-gateway` — без изменений
  (NFR-05). Correляция/дедупликация/`launchable`/`associateProcess` — без регресса.

AC-09 (явный маппинг по типу события, DEC-020/DEC-020-a) и NFR-02 подтверждены unit-механизмом.
Передача в TESTING возможна. **Рекомендация тестировщику** (см. §4/§5): обновить контракт
`TaskEventConsumerIT` под rev5 — (1) цепочка демо «На согласовании» (`STARTED`) →
«НЕ ОПРЕДЕЛЕНО» (`COMPLETED`) → «ЗАВЕРШЕНО» (`PROCESS_COMPLETED`) вместо трижды
«На согласовании»; (2) тест фолбэка `! <key>` перевести на событие **`STARTED`** (по
DEC-020-a), для `COMPLETED` ожидать «НЕ ОПРЕДЕЛЕНО»; (3) подтвердить финал
`PROCESS_COMPLETED` → «ЗАВЕРШЕНО» (DEC-019/020). Сквозные AC-04/AC-06/AC-09 — в TESTING.
`AC-01..AC-08`, `AC-10` подтверждаются без регресса (round-01/02/04/06 — APPROVED).

## 7. Открытые вопросы (round-08)

`Q-ARCH-*` — нет. Вопросы ревизии 5 закрыты решением пользователя DEC-020/DEC-020-a
(зафиксировано в `design.md` §15 и `approval.md`). `Q-DEV-02`/`Q-DEV-03` (разработчик) —
подтверждены как плановый хэндофф/уточнение тестировщику (§5), новых архитектурных
вопросов не порождают.

## 8. Риски (round-08)

- Передача в TESTING при падениях 2 IT `TaskEventConsumerIT` (*IT.java — зона тестировщика,
  rev3/rev4): управляется плановой доработкой тестировщика (§4); к качеству реализации
  (backend process-model) не относится. Приверженность — DEC-020/DEC-020-a (подтверждено
  пользователем).
- **Какие IT зоны тестировщика требуют обновления** (для менеджера/тестировщика):
  - **`TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState`** — ожидать
    цепочку «На согласовании» → «НЕ ОПРЕДЕЛЕНО» → «ЗАВЕРШЕНО» (по индексам истории журнала
    `STARTED`/`COMPLETED`/`PROCESS_COMPLETED`), а не трижды «На согласовании».
  - **`TaskEventConsumerIT.consumerFallsBackToNotDefinitionKeyWhenTaskStatusBlank`** —
    для проверки фолбэка `! <key>` использовать событие **`STARTED`** (а не `COMPLETED`),
    т.к. по DEC-020-a фолбэк применяется только к `STARTED`.
- Ограничение (не новое, из дизайна): `processKey` в событии движка отсутствует → резервная
  запись потребителем оставляет `processKey=null`; UI корректно показывает только
  `processInstanceId` (`renderProcess`). Без изменений от rev2/3.
- Осознанное следствие DEC-020: в демо на `COMPLETED` состояние = **«НЕ ОПРЕДЕЛЕНО»**
  (не «На согласовании»), на `PROCESS_COMPLETED` — **«ЗАВЕРШЕНО»**. Соответствует явному
  решению пользователя о простоте; зафиксировано в §5.5/§5.7. Критичности нет.
