# Tasks: TASK-008 — декомпозиция (разработка round-01)

Реализация по design.md (ревизия 1) и ADR-001..006. Зоны записи — согласно AGENTS.md:
разработчик — `src/main/**`, `src/test/**` (кроме `*IT.java`), `pom.xml`,
`.artifacts/02-development/**`; тестировщик — `*IT.java`, `src/test/resources/it/**`,
`.artifacts/03-testing/**`; frontend — `process-ui/**`, `.artifacts/02-frontend/**`.

> Замечание: TASK-008 может выполняться суб-агентом `developer` (backend) для
> `process-engine`/`process-model` и `frontend` для `process-ui`. Декомпозиция ниже —
> сквозная, с указанием модуля и зоны.

## Сводка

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
