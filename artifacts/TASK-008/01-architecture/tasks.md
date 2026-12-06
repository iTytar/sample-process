# Tasks: TASK-008 — декомпозиция (разработка round-01 + ревизии 2/4/5)

> **Сводка ревизий:** ревизия 1 — T-01..T-12; ревизия 2 (DEC-010, ADR-007) — T-13..T-20;
> ревизия 4 (DEC-012..DEC-015 + DEC-016 + **DEC-019**) — T-21..T-25 + уточнение T-23;
> **ревизия 5 (DEC-020 + DEC-020-a)** — **уточнение T-23 + T-25** (явный маппинг по типу
> события: `STARTED` → `taskStatus`/`! <key>`, `COMPLETED` → «НЕ ОПРЕДЕЛЕНО», `PROCESS_COMPLETED`
> → «ЗАВЕРШЕНО»). Базовые ADR-001..010 (ADR-009 — ревизия 5). Зоны записи — согласно AGENTS.md:
разработчик — `src/main/**`, `src/test/**` (кроме `*IT.java`), `pom.xml`,
`.artifacts/02-development/**`; тестировщик — `*IT.java`, `src/test/resources/it/**`,
`.artifacts/03-testing/**`; frontend — `process-ui/**`, `.artifacts/02-frontend/**`.

> Замечание: TASK-008 может выполняться суб-агентом `developer` (backend) для
> `process-engine`/`process-model` и `frontend` для `process-ui`. Декомпозиция ниже —
> сквозная, с указанием модуля и зоны.
>
> **Ревизия 2 (DEC-010):** задачи ревизии 1 — T-01..T-12 (реализованы и согласованы).
> Ревизия 2 добавляет T-13..T-19 (process-model + process-ui) по ADR-007; **T-01..T-12
> не переписываются** (принятые решения ревизии 1 сохраняются). Ниже: сводка ревизии 1
> (для справки) + детализация новых T-13..T-19.

## Сводка (ревизия 1 — для справки)

| ID | Модуль | Работа | Зависит от |
|---|---|---|---|
| T-01 | process-engine | DTO `StartProcessRequest` + расширение `ProcessController.start` | — |
| T-02 | process-engine | `ProcessService.startProcess(processKey, taskId)` (businessKey+переменная) | T-01 |
| T-03 | process-engine | `businessKey` в `TaskEventPayload` + заполнение в node-/task-слушателях | — |
| T-04 | process-engine | `TaskEvent.PROCESS_COMPLETED` + `ProcessCompletionListener` + BPMN process-end | T-03 |
| T-05 | process-engine | unit-тесты: `ProcessServiceTest`, `StartProcessRequest`-валидация, слушатели, `ProcessCompletionListener` | T-01..T-04 |
| T-06 | process-model | зеркальный контракт `event/CloudEvent`, `event/TaskEventPayload` | — |
| T-07 | process-model | `spring-boot-starter-kafka` + `application.yml` (`spring.kafka.*`, `process-model.kafka.topic`) | — |
| T-08 | process-model | `kafka/TaskEventConsumer` (парсинг, корреляция по businessKey, ручной ack, пропуск при null/нет задачи) | T-06, T-07 |
| T-09 | process-model | `domain.TaskState.sourceEventId` + сервис `applyProcessEvent` (idempotent) + `TaskProperties.eventStateMapping` | — |
| T-10 | process-model | unit-тесты: consumer-парсинг, `applyProcessEvent` (идентификатор/дедупликация/маппинг), `sourceEventId` | T-06..T-09 |
| T-11 | process-ui | `processesApi.startProcess(processKey, taskId)` + `LaunchControl` + `LaunchProcessModal` + `App.tsx`/`TaskListView` (замена `StateChangeControl`) | — |
| T-12 | сборка | корневой `./mvnw -B verify` + `npm run build` (гейт) | T-01..T-11 |
| (IT) | все | контракт IT для тестировщика (`*IT.java`): движок + consumer end-to-end | T-01..T-11 |

## Детализация

### T-01 — DTO и контроллер запуска (process-engine)
- `dto/StartProcessRequest` — record `{ UUID taskId }` (опциональный).
- `ProcessController.start(...)` — `@RequestBody(required=false) StartProcessRequest`:
  передать `request != null ? request.taskId() : null` в `ProcessService`.
- Критерии готовности: контроллер без бизнес-логики; `taskId=null` допустим.
- Тесты (unit, разработчик): `ProcessControllerTest` — `start` без тела → вызов
  `service.startProcess(key, null)`; с телом `{taskId}` → `startProcess(key, taskId)`;
  невалидный `taskId` → 400.

### T-02 — запуск с задачей (process-engine), ADR-001
- `ProcessService.startProcess(String processKey, UUID taskId)`:
  - `processKey` blank → `IllegalArgumentException` (400);
  - не задеплоен → `ProcessNotFoundException` (404);
  - `taskId != null` → `startProcessInstanceByKey(processKey, taskId.toString(),
    Map.of("taskId", taskId.toString()))`; иначе `startProcessInstanceByKey(processKey)`.
- Критерии готовности: обратная совместимость (без `taskId` → прежнее поведение);
  `businessKey` и переменная `taskId` равны id задачи (DEC-002).
- Тесты (unit): `ProcessServiceTest` — mock `RuntimeService`: при `taskId` вызвана
  перегрузка с businessKey+variables; при `null` — без; пустой `processKey` → 400;
  не найден → 404.

### T-03 — `businessKey` в событиях (process-engine), ADR-002
- `event/TaskEventPayload` — добавить `String businessKey` (nullable).
- `TaskEventPublishingListener` (node): `businessKey = (String) execution.getVariable("taskId")`.
- `TaskEventPublishingTaskListener` (task): `businessKey = (String) delegateTask.getVariable("taskId")`.
- Критерии готовности: `data.businessKey` == id задачи для обоих уровней; при запуске без
  задачи — `null`.
- Тесты (unit): `TaskEventPublishingListenerTest`/`TaskEventPublishingTaskListenerTest` —
  payload содержит `businessKey` из процесса/переменной; при отсутствии переменной — `null`
  (паттерн фактов: если `getVariable("taskId")` на `DelegateTask` недоступен — зафиксировать
  в `changes.md` и задать вопрос; замысел — businessKey = id задачи).

### T-04 — событие завершения процесса (process-engine), ADR-003
- `event/TaskEvent` — добавить `PROCESS_COMPLETED("process-completed")`.
- `listener/ProcessCompletionListener` (Spring-бин, `implements ExecutionListener`):
  при `eventName == end` и на уровне `<process>` → publish `PROCESS_COMPLETED` с
  `businessKey` (из переменной `taskId`), `taskId=null`, `taskDefinitionKey=null`.
- `bpmn/sample-process.bpmn` — добавить на `<process>`:
  `camunda:executionListener event="end" delegateExpression="${processCompletionListener}"`.
- Критерии готовности: при завершении процесса публикуется ровно одно `PROCESS_COMPLETED`
  с `businessKey`.
- Тесты (unit): `ProcessCompletionListenerTest` — `end` → publish(PROCESS_COMPLETED), иные
  события → без публикации; payload.businessKey заполнен.
- **Замечание:** контракт IT движка (TASK-003 §12.2, ожидал ровно 4 события) обновляется
  до 5 в сценарии с завершением — это зона тестировщика (подтверждение — Q-ARCH-02).

### T-05 — unit-тесты (process-engine)
- Собрать unit-тесты по T-01..T-04 (без Spring-контекста, Mockito/AssertJ).

### T-06 — зеркальный контракт событий (process-model), ADR-002/004
- `event/CloudEvent`, `event/TaskEventPayload` (records) — зеркало контракта движка
  (в т.ч. `businessKey`).
- Критерии готовности: десериализация structured-CloudEvents из JSON движка.

### T-07 — Kafka в process-model (ADR-004)
- `process-model/pom.xml` — `spring-boot-starter-kafka`.
- `application.yml` — блок `spring.kafka.consumer.*` (StringDeserializer, group-id,
  `auto-offset-reset: earliest`, `enable-auto-commit: false`), `process-model.kafka.topic`.
- Критерии готовности: контекст стартует (бины `ConsumerFactory`/`KafkaListenerContainerFactory`/
  `KafkaTemplate`); тест — `contextLoads` (может без брокера при ленивом контейнере).

### T-08 — потребитель (process-model), ADR-004
- `kafka/TaskEventConsumer` — `@KafkaListener(topics = "${process-model.kafka.topic}",
  groupId = "${spring.kafka.consumer.group-id}")`, сигнатура `(String payload, Acknowledgment ack)`:
  - парсинг JSON → `CloudEvent`; берём `data.businessKey`;
  - `businessKey` пуст → WARN, **ack** (пропуск, не ошибка контракта);
  - задача не найдена → WARN, ack (и/или логика отложенной обработки — аck, событие для
    несуществующей задачи);
  - есть → `taskEventService.applyProcessEvent(taskId, stateText, eventId)`;
  - успех → `ack.acknowledge()`; ошибка → исключение (не ack, передоставка).
- **Вопрос/ограничение:** поведение при задаче не найденной по бизнес-ключу — «ack/пропуск»
  (принято) против «не ack» (ретрай). Рекомендация: ack-пропуск (событие для задачи,
  отсутствующей на момент чтения, не должно вечно ретраиться; при создании задачи позже —
  событие не воспроизведётся, что приемлемо для локального контура). **Q-ARCH-xx не
  требуется — принять рекомендацию, зафиксировать в changes.md.**
- Критерии готовности: коррекция по businessKey; пропуск при `null`; ручной ack.

### T-09 — применение события к задаче (process-model), ADR-004/005
- `domain/TaskState` — поле `sourceEventId` (String, nullable; в DTO не выводится).
- `service/TaskEventService` (или расширение `TaskService`): `applyProcessEvent(UUID taskId,
  String stateText, String eventId)`:
  - `stateText` = `taskProperties.getTask().getEventStateMapping().getOrDefault(eventType, eventType)`;
  - транзакция: задача → 404-логика (потребитель уже проверил; повторная проверка);
    запись с `(task_id, sourceEventId)` уже есть → idempotent (вернуть);
    иначе append `seq = max+1`, `sourceEventId`.
  - `TaskProperties` — добавить `task.eventStateMapping` (Map<String,String>).
- Критерии готовности: idempotent повторная обработка; дедупликация по `sourceEventId`;
  БД-тест в ИТ (AC-04).
- **Замечание:** `sourceEventId` из `dto.TaskState` **не** выводится — контракт задач без
  изменений.

### T-10 — unit-тесты (process-model)
- `TaskEventConsumerTest` — парсинг, корреляция по businessKey, пропуск при `null`.
- `TaskEventServiceTest`/`TaskServiceTest.applyProcessEvent` — идемпотентность
  (повтор события → 1 запись), `seq = max+1`, маппинг по `eventStateMapping`
  (default = eventType), `sourceEventId` сохранён.
- `TaskStateDtoTest` — `toDto()` без `sourceEventId` (контракт без изменений).

### T-11 — UI (process-ui/frontend), ADR-006
- `api/processesApi.ts` — `startProcess(processKey, taskId)`:
  `POST /api/v1/processes/{key}/start`, тело `{ taskId }`, `Content-Type: application/json`;
  `202` → успех (см. `parseResponse` — для `202` тело есть `StartProcessResponse`).
- `components/LaunchControl.tsx` (или инлайн в `TaskListView`) — иконка «Запуск» (▶)
  только при `currentState.state === 'СОЗДАНА'`; `onLaunch(taskId)`.
- `components/LaunchProcessModal.tsx` — выбор процесса (`listProcesses`), кнопка
  «Запустить», ошибки в модале (`ApiError.message`), пустой выбор/нет процессов —
  сообщение; `onLaunched()` после успеха.
- `App.tsx` — `launchTaskId` state; рендер `Modal` + `LaunchProcessModal`; после успеха —
  `refreshCurrent()` (перезапрос текущей страницы).
- `TaskListView.tsx` — заменить `<StateChangeControl>` на `LaunchControl` (иконка при
  «СОЗДАНА», иначе только текст); прокинуть `onLaunch`.
- `StateChangeControl.tsx` — больше не используется в строке (удаляется из списка; файл
  можно удалить, если не используется в других местах).
- Критерии готовности: AC-01..AC-03, AC-05, AC-07 (ручной сценарий + `npm run build`).
- `api/tasksApi.ts`, `types/task.ts` — **без изменений**.

### T-12 — сборка
- `./mvnw -B verify` (корень) — BUILD SUCCESS; `npm run build` в `process-ui/frontend`.
- Критерий готовности: NFR-01/AC-06.

## Ожидаемые интеграционные тесты (зона тестировщика — `*IT.java`, `src/test/resources/it/**`)

- **process-engine IT** (обновление контракта TASK-003 §12.2): `start c taskId` →
  `202`; события для процесса — 5 штук в заданном порядке: `STARTED → TASK_CREATED →
  TASK_COMPLETED → COMPLETED → PROCESS_COMPLETED`; у каждого проверить CloudEvents-контракт
  (`data.businessKey` == id задачи, `taskId` не-null в TASK_*, `null` в node-/
  process-событиях).
- **process-model IT**: сценарий end-to-end с `@EmbeddedKafka` (AC-04): создание задачи →
  запуск процесса с `taskId` → завершение user-task → консюмер обновляет статус задачи
  по событиям (`history`/`state`), финальное состояние при `PROCESS_COMPLETED`;
  идентичность при повторной доставке.
- **gateway IT**: маршрут `/api/v1/processes/**` → engine для `start` (без изменений
  конфигурации — подтверждение отсутствия регресса).

---

# Ревизия 2 (DEC-010, ADR-007): переходное «НЕ ОПРЕДЕЛЕНО», процессInstanceId/processKey на задаче, защита от повторного запуска, колонка «процесс»

> Основание: DEC-010 (замечание пользователя на сдаче round-03) + AC-08/AC-09/AC-10 +
> **доп. замечание пользователя (debug-логирование получения событий — ADR-008)**.
> Область: **process-model** + **process-ui/frontend**. process-engine/gateway — без изменений.
> Ссылка: design.md §3.2, §3.3, §4.2–§4.4, §5.3–§5.6, §6.1, §8.2, §9.1; ADR-007, ADR-008.

## Сводка (ревизия 2)

| ID | Модуль | Работа | Зависит от |
|---|---|---|---|
| T-13 | process-model | `domain.Task`: поля `processInstanceId`/`processKey` (nullable) + геттеры; `toDto`/`fromDto` | — |
| T-14 | process-model | `dto.Task`: поля `processInstanceId`/`processKey`; `dto.TaskProcessLink` (новый) | T-13 |
| T-15 | process-model | `TaskService`: `isLaunchable(state, processInstanceId)` + `associateProcess(id, link)` (409-guard + append «НЕ ОПРЕДЕЛЕНО»); обновить `createTask`/`getTask`/`listTasks`; `TaskProperties.undefinedState` | T-13, T-14 |
| T-16 | process-model | `TaskController`: `POST /api/v1/tasks/{id}/process`; `GlobalExceptionHandler`: `TaskAlreadyInProcessException` → 409 | T-15 |
| T-17 | process-model | `TaskEventService`/`TaskEventConsumer`: переходное «НЕ ОПРЕДЕЛЕНО» (COMPLETED/TASK_COMPLETED); резервная ветка корреляции по `processInstanceId`; резервная запись `processInstanceId` | T-13, T-15 |
| T-18 | process-model | unit-тесты: `associateProcess` (409/404/«НЕ ОПРЕДЕЛЕНО»/launchable→false), `isLaunchable` с processInstanceId, маппинг переходного состояния, резервная корреляция | T-13..T-17 |
| T-19 | process-ui | `types/task.ts` (+processInstanceId/processKey), `tasksApi.associateTaskProcess`, колонка «процесс» в `TaskListView`, `LaunchProcessModal`/`App.tsx` (обратная связь после 202) | T-14 |
| T-20 | process-model | debug-логирование приёма/обработки событий: `TaskEventConsumer` (DEBUG приёма + итог корреляции), `TaskEventService` (DEBUG применения + дедупликации), `application.yml` `logging.level.*` | T-17 |
| (IT) | все | контракт IT для тестировщика (`*IT.java`): обратная связь, 409, переходное «НЕ ОПРЕДЕЛЕНО», колонка «процесс» в DTO | T-13..T-20 |

## Детализация (ревизия 2)

### T-13 — поля процесса на задаче (process-model), ADR-007
- `domain/Task`: добавить `processInstanceId` (String, `@Column(name="process_instance_id", length=64)`, nullable), `processKey` (String, `@Column(name="process_key", length=255)`, nullable) + геттеры.
- `toDto(boolean launchable)` — передавать `processInstanceId`/`processKey` из сущности в DTO; `fromDto` их **не** читает (внешние/системные, как `id`/`createdAt`).
- Критерии готовности: поля nullable; существующие задачи — `null`; контракт валиден.
- Тесты (unit): `TaskEntityTest`/маппинг — `toDto` несёт поля; `fromDto` игнорирует.

### T-14 — DTO задачи + вход эндпоинта (process-model), ADR-007
- `dto/Task` record: добавить последними компоненты `processInstanceId` (String, nullable), `processKey` (String, nullable) — обратная совместимость (NFR-05).
- `dto/TaskProcessLink` (record, новый): `{ @NotBlank @Size(max=255) String processKey, @NotBlank @Size(max=255) String processInstanceId }`.
- Критерии готовности: JSON-ответ содержит поля; `POST /api/v1/tasks` без этих полей → 201 (не регресс).
- Тесты (unit): `TaskDtoTest` — сериализация nullable-полей; `fromDto` игнорирует.

### T-15 — launchable-логика и associateProcess (process-model), ADR-007
- `TaskService.isLaunchable(String state, String processInstanceId)` == `state != null && state.equals(initialState) && processInstanceId == null`.
- `createTask` → `launchable = isLaunchable(initialState, null)` (true). `getTask`/`listTasks` — передавать `task.getProcessInstanceId()` в `isLaunchable`.
- **Новый** `associateProcess(UUID id, TaskProcessLink link)` (`@Transactional`):
  - задача не найдена → `TaskNotFoundException` (404);
  - `task.getProcessInstanceId() != null` → `TaskAlreadyInProcessException` (409) — защита AC-08;
  - иначе: `task.setProcessInstanceId(link.processInstanceId())`, `task.setProcessKey(link.processKey())`; append `TaskState(task, undefinedState, now, seq=max+1)` (AC-09);
  - вернуть `task.toDto(isLaunchable(...))`.
- `TaskProperties` — добавить `task.undefinedState = "НЕ ОПРЕДЕЛЕНО"` (getter/setter).
- Критерии готовности: `launchable=false` после привязки; привязка атомарна; 409 при повторном вызове.
- Тесты (unit): `TaskServiceTest` — `isLaunchable` (null/не-null processInstanceId), `associateProcess` 200/404/409, переход в «НЕ ОПРЕДЕЛЕНО», `launchable→false`; `TaskPropertiesTest` — default `undefinedState`.

### T-16 — эндпоинт обратной связи (process-model), ADR-007
- `TaskController`: `@PostMapping("/{id}/process")` → `associateProcess(id, body)` → `200` `dto.Task`.
- `GlobalExceptionHandler`: `@ExceptionHandler(TaskAlreadyInProcessException.class)` → **409** (единый `ApiError`).
- Критерии готовности: контракт §4.3; ошибки 404/400/409; `@Valid` на теле.
- Тесты (unit): `TaskControllerTest` — 200/404/409; `GlobalExceptionHandlerTest` — 409-формат.

### T-17 — переходное «НЕ ОПРЕДЕЛЕНО» + резервная корреляция (process-model), ADR-007
- `TaskEventService.applyProcessEvent`:
  - `stateText`: для `COMPLETED`/`TASK_COMPLETED` → `taskProperties.getTask().getUndefinedState()`; иначе `eventStateMapping.getOrDefault(eventType, eventType)`;
  - после записи состояния: если `task.getProcessInstanceId() == null`, установить `task.setProcessInstanceId(eventProcessInstanceId)` (резервная синхронизация, AC-08; `processKey` — `null`).
- `TaskEventConsumer`:
  - открыть задачу по `businessKey`; если не найдена/пуст/не-UUID → **резервная ветка**: найти по `data.processInstanceId` через `taskRepository.findByProcessInstanceId(...)`; совпало → применять; не совпало → WARN+ack;
  - передавать `processInstanceId` в `applyProcessEvent`.
- `TaskRepository`: `Optional<Task> findByProcessInstanceId(String processInstanceId)` (или `List`, учесть единственность).
- Критерии готовности: §5.5 маппинг; резервная корреляция; резервная запись `processInstanceId`.
- Тесты (unit): `TaskEventServiceTest` — «НЕ ОПРЕДЕЛЕНО» на COMPLETED/TASK_COMPLETED, реальное состояние на STARTED/TASK_CREATED/PROCESS_COMPLETED, запись `processInstanceId` при null; `TaskEventConsumerTest` — резервная корреляция по processInstanceId.

### T-18 — unit-тесты (process-model, ревизия 2)
- Собрать unit-тесты по T-13..T-17 (Mockito/AssertJ, без Spring-контекста для сервиса/маппинга).

### T-19 — UI: колонка «процесс» + обратная связь (process-ui/frontend), ADR-007
- `types/task.ts`: добавить `processInstanceId: string | null`, `processKey: string | null` в `Task`.
- `api/tasksApi.ts`: `associateTaskProcess(taskId, processKey, processInstanceId)` → `POST /api/v1/tasks/{id}/process`, тело `{ processKey, processInstanceId }`, `200` → `Task`.
- `components/TaskListView.tsx`: **новая** колонка «процесс»: `?? '-'` — показывает `processKey` + `processInstanceId` (например `sampleProcess — <uuid>`), при `null`/`undefined` — `-` (AC-10).
- `components/LaunchProcessModal`: после `startProcess` → передать `processKey` + `processInstanceId` наверх (новый проп/callback).
- `App.tsx`: после успешного `startProcess` вызвать `associateTaskProcess(...)`, затем `refreshCurrent()`.
- `LaunchControl` — без изменений (по `task.launchable`).
- Критерии готовности: AC-08 (блокировка повторного запуска в UI), AC-10 (колонка), `npm run build`.
- **Замечание:** `associateTaskProcess` вызывается **после** `202` от `start` (движок вернул `processInstanceId`); при ошибке привязки — показать в модале (AC-07), не закрывать без успешного `refresh`.

### T-20 — debug-логирование получения и обработки событий (process-model), ADR-008
- `kafka/TaskEventConsumer` (package `net.tyt.process.model.kafka`):
  - **DEBUG при приёме** сырого сообщения: `topic`, `partition`, `offset`, `data.eventType`,
    `data.businessKey`, `data.processInstanceId`, `cloudEvent.id`, `cloudEvent.type`;
  - **DEBUG по итогу корреляции**: `resolvedTaskId` + ветка (`по businessKey` / `по
    processInstanceId`) или причина пропуска (`businessKey null` / `не UUID` / `задача не
    найдена` / `processInstanceId не совпал`).
- `service/TaskEventService.applyProcessEvent` (package `net.tyt.process.model.service`):
  - **DEBUG при применении**: `taskId`, `eventType`, `sourceEventId`, `seq`, `businessKey`,
    `processInstanceId`, `state` → прошлое → новое;
  - **DEBUG при дедупликации** (повтор `sourceEventId`): `sourceEventId уже обработан → skip`.
- `application.yml`: `logging.level.net.tyt.process.model.kafka: INFO` и
  `logging.level.net.tyt.process.model.service: INFO` (по умолчанию DEBUG выключен; включается
  для диагностики).
- Критерии готовности (§9.1):
  - DEBUG-лог пишется при приёме каждого события и при обработке (в т.ч. при пропуске и
    дедупликации) с полями выше; без PII и секретов (NFR-04);
  - при `logging.level.*=INFO` (по умолчанию) debug-логи отсутствуют, поведение не меняется;
  - WARN-логи пропусков (ревизия 1) сохраняются; новое поведение не меняет API/статусы.
- Тесты (unit, разработчик): `TaskEventConsumerTest` — на DEBUG-уровне (или через
  `ListAppender`) проверка наличия лога приёма/корреляции и поля-аргументов (в т.ч. при
  пропуске и резервной ветке); `TaskEventServiceTest` — лог применения (прошлое→новое) и
  дедупликации (`sourceEventId` повтор → skip), без PII.

## Ожидаемые интеграционные тесты (ревизия 2, зона тестировщика — `*IT.java`)

- **process-model IT (AC-08/09/10):**
  - `POST /api/v1/tasks/{id}/process` → 200, `processInstanceId`/`processKey` записаны, `launchable → false`, состояние «НЕ ОПРЕДЕЛЕНО»; повторный `POST` → **409**;
  - `launchable = state==initial && processInstanceId==null` (создание → true; после `associateProcess` → false; после возврата состояния в initial, но при processInstanceId!=null → **false**);
  - потребитель: `COMPLETED`/`TASK_COMPLETED` → запись «НЕ ОПРЕДЕЛЕНО»; `STARTED`/`TASK_CREATED` → реальное состояние; `PROCESS_COMPLETED` → финал (`@EmbeddedKafka` end-to-end) — расширение AC-04/AC-09;
  - резервная корреляция: событие с `businessKey=null`, но корректным `processInstanceId` → статус меняется (AC-04);
  - DTO-контракт: `processKey`/`processInstanceId` присутствуют в JSON-ответе (AC-10).
- **process-engine IT** — без изменений (уже проверяет 5 событий — ревизия 1).
- **gateway IT** — без изменений.

---

# Ревизия 4 (DEC-012..DEC-015 + DEC-019, ADR-009): состояние задачи из `data.taskStatus` + fallback `! <key>` + «ЗАВЕРШЕНО» (терминальное — безусловно по DEC-019), снятие «НЕ ОПРЕДЕЛЕНО», задание `taskStatus` в BPMN, удаление устаревшей конфигурации

> Основание: DEC-012 (замечание пользователя при live-проверке после DEC-011: «состояние
> остаётся НЕ ОПРЕДЕЛЕНО») + **DEC-013/014/015** (финал ревизии 3, закрыты Q-ARCH-04/05)
> + **DEC-016 (Q-TEST-02)** — авто-прогресс демо-процесса (userTask → serviceTask,
> `taskStatus` в `setTaskStatus`; ADR-010)
> + **DEC-019 (ревизия 4)** — терминальное поведение: `PROCESS_COMPLETED` → «ЗАВЕРШЕНО»
> **безусловно по типу события** (не по пустоте `taskStatus`/`taskDefinitionKey`, как в DEC-014)
> + AC-09 (переопределён).
> Область: **process-engine** (публикация `taskStatus` + авто-прогресс демо:
> `sample-process.bpmn` userTask→serviceTask + `setTaskStatus` — DEC-013/016) + **process-model**
> (состояние из `taskStatus`/fallback/«ЗАВЕРШЕНО», снятие `undefinedState`, удаление
> `eventStateMapping` — DEC-014/015; **терминальное «ЗАВЕРШЕНО» безусловно — DEC-019**).
> process-gateway/process-ui — без изменений (по существу). Ссылка: design.md §2, §3.1–§3.3,
> §4.2, §5.5–§5.7, §8.2, §9.1; ADR-009.
>
> Задачи ревизии 1 — T-01..T-12, ревизии 2 — T-13..T-20 (реализованы и согласованы).
> **Ревизия 4 (DEC-019)** — пересмотр терминального поведения: добавляет T-25; **T-23
> уточняется точечно** (сигнатура `stateTextFor(eventType, …)`, ветка `PROCESS_COMPLETED`
> безусловна) — это изменение решения, не переписывание задачи; T-22/T-24 — при необходимости
> (сигнатура/ожидания IT). Прошлые задачи не переписываются.
> **Ревизия 5 (DEC-020 + DEC-020-a)** — явный и простой маппинг по типу события: `COMPLETED`
> → «НЕ ОПРЕДЕЛЕНО» (без вложенного фолбэка `! <key>`), `STARTED` → `taskStatus`/при пустом
> `"! " + taskDefinitionKey`, `PROCESS_COMPLETED` → «ЗАВЕРШЕНО» (без изменений). **T-23 и T-25
> уточняются** (маппинг/критерии/тесты), update ADR-009 — ревизия 5. Прошлые задачи не переписываются.

## Сводка (ревизия 4 — финал)

| ID | Модуль | Работа | Зависит от |
|---|---|---|---|
| T-21 | process-engine | `TaskEventPayload` + поле `taskStatus`; заполнить в node-/task-слушателях и `ProcessCompletionListener` из processVariable `taskStatus` (DEC-012) | — |
| T-22 | process-engine | unit-тесты: `TaskEventPayload` содержит `taskStatus` (непустой при заданной переменной, `null` при отсутствии); обновить существующие `CloudEventTest`/`KafkaTaskEventPublisherTest`/слушатели (сигнатура record) | T-21 |
| T-23 | process-model | `event/TaskEventPayload` + `taskStatus`; `TaskEventService.applyProcessEvent` — состояние из `taskStatus`, иначе `! <taskDefinitionKey>`, **на `PROCESS_COMPLETED` — «ЗАВЕРШЕНО» безусловно по `eventType` (DEC-019)**; `TaskService.associateProcess` — убрать append «НЕ ОПРЕДЕЛЕНО»; `TaskProperties` — **удалить** `undefinedState` и `eventStateMapping` (DEC-015); `TaskEventConsumer` — читать/передавать `taskStatus`+`taskDefinitionKey`+`eventType`, DEBUG-лог с `taskStatus`; unit-тесты | — |
| T-24 | process-engine | **`sample-process.bpmn`**: **заменить ручной `userTask` `sampleTask` на автоматически завершающийся `serviceTask`** (DEC-016); задать processVariable `taskStatus` (`scriptTask` `setTaskStatus`, напр. **«На согласовании»**) **до** публикующего `serviceTask` (DEC-013); **+** новый no-op-делегат `SampleAutoCompleteDelegate`; обновить/добавить IT движка — `data.taskStatus` непуст, цепочка `STARTED → COMPLETED → PROCESS_COMPLETED` | T-21 |
| T-25 | process-model | **Ревизия 4 (DEC-019):** уточнение `stateTextFor`/`applyProcessEvent` — `stateTextFor` **принимает `eventType`** первым аргументом; **ветка `eventType == PROCESS_COMPLETED` → «ЗАВЕРШЕНО» безусловно** (не по пустоте `taskStatus`/`taskDefinitionKey`); фолбэк `! <key>` и `taskStatus` — только для не-терминальных; IT «финал всегда «ЗАВЕРШЕНО»» — обновить | T-23 |
| (IT) | все | контракт IT для тестировщика (`*IT.java`): `data.taskStatus`, состояние из `taskStatus`/fallback/«ЗАВЕРШЕНО», **финал `PROCESS_COMPLETED` → всегда «ЗАВЕРШЕНО»** (DEC-019), отсутствие «НЕ ОПРЕДЕЛЕНО» | T-21..T-25 |

## Детализация (ревизия 4 — финал)

### T-21 — публикация `taskStatus` в событии (process-engine), ADR-009
- `event/TaskEventPayload` — добавить **последним** компонент `String taskStatus` (nullable):
  - `TaskEventPublishingListener` (node): `taskStatus = (String) execution.getVariable("taskStatus")`;
  - `TaskEventPublishingTaskListener` (task): `taskStatus = (String) delegateTask.getVariable("taskStatus")`;
  - `ProcessCompletionListener` (process): `taskStatus = (String) execution.getVariable("taskStatus")`.
- **Обновить** все вызовы `new TaskEventPayload(...)` в `src/main` (3 слушателя) и `src/test`
  (компиляция записи record требует новых аргументов).
- Критерии готовности: `data.taskStatus` == processVariable `taskStatus`; при отсутствии
  переменной — `null`; прочие поля без изменений (NFR-05).
- **Связь с DEC-013:** для демо `taskStatus` задан в `sample-process.bpmn` (T-24) — поэтому
  в демо `data.taskStatus` непуст; при запуске без заданной переменной — `null` (fallback).

### T-22 — unit-тесты (process-engine, ревизия 3)
- Обновить `CloudEventTest`, `KafkaTaskEventPublisherTest`, тесты слушателей под новую
  сигнатуру `TaskEventPayload` (добавить аргумент `taskStatus`).
- `TaskEventPublishingListenerTest`/`TaskEventPublishingTaskListenerTest`: при заданной
  переменной `taskStatus` → `payload.taskStatus()` == значение; при отсутствии — `null`.
- `ProcessCompletionListenerTest`: `payload.taskStatus()` == `execution.getVariable("taskStatus")`.

### T-23 — состояние по типу события (process-model), ADR-009 / **DEC-019** + **DEC-020/DEC-020-a**
- `event/TaskEventPayload` — **+** `String taskStatus` (nullable, зеркало движка).
- `service/TaskEventService` — **`stateTextFor(String eventType, String taskStatus,
  String taskDefinitionKey)`** (сигнатура расширена первым аргументом `eventType`):
  - **ветка по типу события (ревизия 5, DEC-020/DEC-020-a — явный и простой маппинг):**
    ```
    stateText = (eventType == PROCESS_COMPLETED)  ? "ЗАВЕРШЕНО"      // DEC-019/020: всегда
              : (eventType == COMPLETED)          ? "НЕ ОПРЕДЕЛЕНО"  // DEC-020: явное значение по типу события
              : /* STARTED (и TASK_CREATED/TASK_COMPLETED) */
                  (taskStatus != null && !taskStatus.isBlank()) ? taskStatus   // DEC-012
                                            : "! " + taskDefinitionKey  // DEC-020-a: фолбэк по ключу узла
    ```
  - **`PROCESS_COMPLETED` → «ЗАВЕРШЕНО» безусловно** (DEC-019): фолбэк `! <key>` и `taskStatus`
    на терминальном событии **не применяются**;
  - **`COMPLETED` → «НЕ ОПРЕДЕЛЕНО»** (DEC-020): **без** вложенного фолбэка `! <key>`; это
    явное значение по типу события (не залипший/синтетический статус);
  - **`STARTED` → `taskStatus`**; при пустом/`null` — **`"! " + taskDefinitionKey`** (DEC-020-a);
    `taskDefinitionKey` используется **только** в этой ветке;
  - **удаляется** `stateTextFor`-ветка с `undefinedState`; `eventStateMapping` **удалён**
    (DEC-015, не первичный источник);
  - `applyProcessEvent(UUID taskId, String eventType, String eventId, String processInstanceId,
    String taskStatus, String taskDefinitionKey)` — вызывать `stateTextFor(eventType, …)`;
    DEBUG-лог применения — добавить `eventType`/`taskStatus`/`taskDefinitionKey` и итоговое
    состояние.
- `service/TaskService.associateProcess` — **убрать** установку `stateText = undefinedState`
  и `stateRepository.save(...)` (append «НЕ ОПРЕДЕЛЕНО»); остаются установка
  `processInstanceId`/`processKey` + guard 409 (AC-08); возврат `toDto(isLaunchable(...))`.
- `kafka/TaskEventConsumer` — читать `data.taskStatus`/`data.taskDefinitionKey`/`data.eventType`,
  передать в `applyProcessEvent`; DEBUG приёма + `taskStatus`/`taskDefinitionKey`/`eventType`.
- `TaskProperties` — **удалить** `task.undefinedState` **и** `task.eventStateMapping` (DEC-015);
  обновить `application.yml` §8.2 (ключи удалены).
- Критерии готовности: §5.5 маппинг (**явный по типу события, DEC-020/DEC-020-a**:
  `PROCESS_COMPLETED` → всегда «ЗАВЕРШЕНО»; `COMPLETED`/не-терминальные `TASK_*` → «НЕ ОПРЕДЕЛЕНО»;
  `STARTED` → `taskStatus`/при пустом `! <taskDefinitionKey>`); `taskDefinitionKey` используется
  **только** в ветке `STARTED`; **нет** ключей `undefinedState`/`eventStateMapping` в конфигурации;
  `launchable`/корреляция/дедупликация без изменений; AC-08/AC-10 не регрессируют.
- Тесты (unit): `TaskEventServiceTest`:
  - **`PROCESS_COMPLETED` (+непустой `taskStatus` «На согласовании») → «ЗАВЕРШЕНО»** (DEC-019/020 —
    терминальное безусловно, `taskStatus` игнорируется);
  - **`PROCESS_COMPLETED` (+пустые `taskStatus`/`taskDefinitionKey`) → «ЗАВЕРШЕНО»** (регресс
    DEC-014);
  - **`COMPLETED` (+непустой `taskStatus`) → «НЕ ОПРЕДЕЛЕНО»** (DEC-020 — явное значение по типу
    события, `taskStatus` игнорируется, **без** `! <key>`);
  - **`STARTED` (и `TASK_CREATED`/`TASK_COMPLETED`) + непустой `taskStatus` → `taskStatus`**;
    **`STARTED` + пустой `taskStatus` + `taskDefinitionKey` → `! <key>`** (DEC-020-a);
    `STARTED` + пустые оба → `! null` (таксономически недостижимо — на node/task-событиях
    `taskDefinitionKey` всегда непуст);
  - **нет** `undefinedState` (тест `completedAndTaskCompletedMapToUndefinedState`
    переформулировать/заменить);
  - `TaskServiceTest.associateProcess` — **не** создаёт запись «НЕ ОПРЕДЕЛЕНО» (история без
    лишней записи); `TaskPropertiesTest` — нет `undefinedState` и `eventStateMapping`.
- **Примечание (ревизия 5):** демо-цепочка `STARTED → COMPLETED → PROCESS_COMPLETED` даёт состояние
  **«На согласовании» → «НЕ ОПРЕДЕЛЕНО» → «ЗАВЕРШЕНО»** (в ревизии 4 было «На согласовании» →
  «На согласовании» → «ЗАВЕРШЕНО»); изменение — по явному требованию простоты DEC-020.

### T-24 — авто-прогресс демо + задание `taskStatus` в `sample-process.bpmn` (process-engine), ADR-009 / DEC-013 / **DEC-016**
- `bpmn/sample-process.bpmn`:
  - **заменить ручной `userTask` `sampleTask` на автоматически завершающийся `serviceTask`**
    `sampleTask` (DEC-016): реализация — no-op-делегат `delegateExpression="${sampleAutoCompleteDelegate}"`;
    node-уровневые `executionListener start/end` (`${taskEventPublishingListener}`) сохраняются;
    task-уровневые `taskListener create/complete` (`${taskEventPublishingTaskListener}`)
    **удаляются** (только для user/external; для serviceTask `TASK_*` не публикуются — DEC-016);
  - добавить **предшествующий** `scriptTask` `setTaskStatus` (groovy:
    `execution.setVariable('taskStatus','На согласовании')`), выполняемый **до** входа в
    публикующий `serviceTask` `sampleTask` (DEC-013) — чтобы `data.taskStatus` был непустым
    на всех событиях;
  - process-level `executionListener end` (`${processCompletionListener}`) — **без изменений**
    (ADR-003).
- **Новый** `delegate/SampleAutoCompleteDelegate` (`implements JavaDelegate`, `@Component`,
  no-op `execute(...)`) — обеспечивает автоматическое завершение `serviceTask` `sampleTask`.
- Критерии готовности: демо-процесс **сам доходит до `PROCESS_COMPLETED`**; публикуется цепочка
  `STARTED → COMPLETED → PROCESS_COMPLETED` (3 события, **без** `TASK_*`); `data.taskStatus`
  непуст (= «На согласовании») для всех 3 событий; `businessKey`/`taskId`/`taskDefinitionKey` —
  без изменений (ADR-001/002/003); `data.taskDefinitionKey` = `sampleTask` на node-событиях,
  `null` на `PROCESS_COMPLETED`.
- Тесты (unit, разработчик): `SampleAutoCompleteDelegateTest` — делегат завершает узел;
  (при желании) юнит на порядок `setTaskStatus`-скрипта без побочных эффектов. Интеграция
  BPMN-переменной и порядок событий — в IT движка (см. ниже).
- **Примечание:** `taskStatus` задан в демо и сохраняется до конца процесса; по **DEC-019
  (ревизия 4)** финальное состояние демо = **«ЗАВЕРШЕНО»** (на `PROCESS_COMPLETED` `taskStatus`
  игнорируется); «На согласовании» остаётся на `STARTED`/`COMPLETED`. В ревизии 3 (DEC-014)
  финальное состояние было «На согласовании» — пересмотрено DEC-019.
  **Важно:** `TASK_CREATED`/`TASK_COMPLETED` в демо **не публикуются** — это ожидаемо
  (serviceTask не создаёт ресурс Camunda-задачи), цепочка покрывается node-уровнем (FR-04).

### T-25 — явный маппинг по типу события (process-model, ревизия 5, **DEC-020 + DEC-020-a**)
- Уточнение `TaskEventService` поверх T-23: **`stateTextFor(String eventType, String taskStatus,
  String taskDefinitionKey)`** — **явный и простой маппинг по типу события** (DEC-020/DEC-020-a):
  - `eventType == PROCESS_COMPLETED` → **«ЗАВЕРШЕНО»** безусловно (DEC-019; `taskStatus` и
    `taskDefinitionKey` не применяются);
  - `eventType == COMPLETED` (и прочие не-терминальные `TASK_*`) → **«НЕ ОПРЕДЕЛЕНО»** (DEC-020:
    явное значение по типу события, **без** вложенного фолбэка `! <key>`);
  - иначе (`STARTED`) → `taskStatus`; при пустом/`null` → **`"! " + taskDefinitionKey`** (DEC-020-a).
- `applyProcessEvent` — принимать/передавать `eventType` (и `taskStatus`, `taskDefinitionKey`)
  в `stateTextFor`; ветка по типу события.
- Критерии готовности: `PROCESS_COMPLETED` → всегда «ЗАВЕРШЕНО»; `COMPLETED` → всегда
  «НЕ ОПРЕДЕЛЕНО» (независимо от `taskStatus`); `STARTED` → `taskStatus`/`! <key>`;
  `taskDefinitionKey` используется **только** в ветке `STARTED`; код простой, без вложенного
  фолбэка для `COMPLETED`.
- Тесты (unit): `TaskEventServiceTest` — `PROCESS_COMPLETED` + непустой `taskStatus` «На
  согласовании» → **«ЗАВЕРШЕНО»** (DEC-019); `COMPLETED` + непустой `taskStatus` → **«НЕ ОПРЕДЕЛЕНО»**
  (DEC-020, `taskStatus` игнорируется, без `! <key>`); `STARTED` + пустой `taskStatus` +
  `taskDefinitionKey` → **`! <key>`** (DEC-020-a); промежуточные не-терминальные — как T-23.

## Ожидаемые интеграционные тесты (ревизия 4, зона тестировщика — `*IT.java`)

- **process-engine IT** (обновление): демо-процесс публикует ровно **3 события** —
  `STARTED → COMPLETED → PROCESS_COMPLETED` (DEC-016; **не** 5, `TASK_*` отсутствуют); в
  `data` каждого события присутствует `taskStatus`; при заданной processVariable `taskStatus`
  (демо `sample-process.bpmn`, DEC-013) — непустое «На согласовании»; при отсутствии — `null`;
  `sampleTask` доходит до `PROCESS_COMPLETED` без ручного завершения.
- **process-model IT (AC-09 — переопределён DEC-012/014 + DEC-019 + **DEC-020/DEC-020-a**; ревизия 5):**
  - событие `STARTED` с непустым `data.taskStatus` → состояние = `taskStatus` («смысловой» статус);
  - событие `STARTED` с пустым `taskStatus` + `taskDefinitionKey` → состояние `! <key>` (DEC-020-a);
  - событие **`COMPLETED`** (+непустой `taskStatus`) → состояние **«НЕ ОПРЕДЕЛЕНО»** (DEC-020:
    явное значение по типу события, `taskStatus` игнорируется, **без** `! <key>`);
  - **`PROCESS_COMPLETED` → всегда «ЗАВЕРШЕНО»** (DEC-019): и при непустом `taskStatus`
    (демо «На согласовании» → финал «ЗАВЕРШЕНО»), и при пустых `taskStatus`**и**`taskDefinitionKey`;
    **не** «НЕ ОПРЕДЕЛЕНО», **не** «На согласовании», **не** `! null`;
  - `POST /api/v1/tasks/{id}/process` → **не** порождает запись «НЕ ОПРЕДЕЛЕНО» (AC-08/AC-09);
  - конечное состояние демо после `PROCESS_COMPLETED` = **«ЗАВЕРШЕНО»** (DEC-019);
    промежуточные: `STARTED` → «На согласовании», `COMPLETED` → «НЕ ОПРЕДЕЛЕНО» (DEC-020/DEC-020-a);
  - существующие AC-04 (end-to-end `@EmbeddedKafka` — демо доходит до `PROCESS_COMPLETED`,
    DEC-016), AC-08 (409), AC-10 — перепроверить без регресса.
- **process-engine listener IT / process-model consumer IT** — контракт `data` с `taskStatus`
  (обновить `TaskEventConsumerIT` — сигнатура payload/поля); IT цепочки демо — ожидать 3 события.
