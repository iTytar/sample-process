# История TASK-008

## 2026-12-03T14:30:00Z — INTAKE (начат)
- Роль: manager. Статус: IN_PROGRESS.
- Файлы: 00-intake/requirements.md (черновик).
- Вопросы Q-MGR-01..04 направлены пользователю; запущена финализация.

## 2026-12-05T09:00:00Z — INTAKE (завершён)
- Роль: manager. Статус: DONE, вердикт: READY_FOR_ARCHITECTURE.
- Файлы: 00-intake/requirements.md, questions.md, decisions.md, step.json.
- Вопросы: Q-MGR-01 → DEC-001 (статус из события движка), Q-MGR-02 → DEC-002 (businessKey + переменная), Q-MGR-03 → DEC-003 (событие → статус, Kafka consumer), Q-MGR-04 → DEC-004 (только иконка запуска для СОЗДАНА; ручная смена удаляется).
- Комментарий: событийная интеграция task↔process; корреляция по businessKey; Kafka обязателен для end-to-end (embedded @Kafka в тестах). AC-01..07 измеримы; обратная совместимость запуска процесса сохранена.

## 2026-12-05T09:10:00Z — 01-architecture
- Роль: architect. Статус: DONE, вердикт: READY_FOR_DEVELOPMENT.
- Файлы: design.md, adr/ADR-001..006, tasks.md (T-01..T-12), questions-to-manager.md, step.json.
- Q-ARCH-01..03 → DEC-005/006/007 (default eventType; PROCESS_COMPLETED добавлен; литерал СОЗДАНА в UI).

## 2026-12-05T09:30:00Z — ARCHITECTURE_APPROVAL
- Роль: manager. Итерация 1/3, вердикт: APPROVED_BY_USER.
- Файл: 01-architecture/approval.md.
- Пользователь согласовал дизайн без замечаний. Переход к DEVELOPMENT.

## 2026-12-05T10:30:00Z — 02-development (round-01, backend)
- Роль: developer. Статус: DONE, вердикт: READY_FOR_REVIEW.
- process-engine (ADR-001/002/003): StartProcessRequest, ProcessController.start +@RequestBody(required=false), ProcessService.startProcess(String,UUID) businessKey+переменная taskId (обратная совместимость), TaskEventPayload.businessKey, TaskEvent.PROCESS_COMPLETED, businessKey в node-/task-слушателях, новый ProcessCompletionListener, bpmn/sample-process.bpmn, HttpMessageNotReadableException→400.
- process-model (ADR-004/005): spring-boot-starter-kafka +spring-kafka-test, application.yml (spring.kafka.consumer.*, ack manual_immediate, topic), TaskProperties.eventStateMapping/kafka, зеркальные CloudEvent+TaskEventPayload, TaskState.sourceEventId (nullable, в DTO не выводится), TaskStateRepository.existsByTaskIdAndSourceEventId, TaskEventService.applyProcessEvent (маппинг default=eventType, дедупликация, seq=max+1), Kafka TaskEventConsumer.
- Команды: `-pl process-engine,process-model -am test` — BUILD SUCCESS (unit engine 51, model 44); `-am verify` — model SUCCESS, engine FAILURE только из-за ProcessLifecycleEventsIT (4→5 событий, зона тестировщика — хэндофф по tasks.md T-04).
- Q-DEV-01: плановый хэндофф ProcessLifecycleEventsIT тестировщику (не дефект). taskId/processVariable в Camunda 7.24 подтверждён на VariableScope.
- Замеч.: 5 событий STARTED→TASK_CREATED→TASK_COMPLETED→COMPLETED→PROCESS_COMPLETED.

## 2026-12-05T10:20:00Z — 02-frontend (round-01)
- Роль: frontend. Статус: DONE, вердикт: READY_FOR_REVIEW.
- Файлы: api/processesApi.ts (+startProcess), нов. components/{LaunchControl,LaunchProcessModal}.tsx, TaskListView (StateChangeControl→LaunchControl), App.tsx (модал запуска+refresh), styles.css; StateChangeControl.tsx удалён (FR-05/DEC-004).
- Контракт tasksApi/types/task не изменён (NFR-05). npx tsc --noEmit 0 ошибок; npm run build — SUCCESS (41 модуль).
- Замеч.: литерал 'СОЗДАНА' (DEC-007) — известное ограничение; changeState остаётся неиспользуемым экспортом (контракт сохранён).

## 2026-12-05T11:00:00Z — ARCHITECTURE_REVIEW (round-01)
- Роль: architect. Статус: DONE, вердикт: APPROVED.
- Файл: 01-architecture/review.md. Violations: нет критичных; минор — устаревшая javadoc-ссылка в ProcessService.
- Q-DEV-01 подтверждён как плановый хэндофф тестировщику (IT 4→5, DEC-006), не дефект. Передача в TESTING.

## 2026-12-05T11:30:00Z — 03-testing (round-01)
- Роль: tester. Статус: DONE, вердикт: PASS (7/7 AC).
- Файлы: 03-testing/round-01/{test-plan,test-report,defects,questions-to-manager,step}.
- ProcessLifecycleEventsIT обновлён (4→5, плановый хэндофф DEC-006): STARTED→TASK_CREATED→TASK_COMPLETED→COMPLETED→PROCESS_COMPLETED; data.businessKey==null без задачи.
- Новые IT: ProcessStartWithTaskIdIT (3: старт с taskId→202+businessKey=id задачи; без тела→202; невалидный taskId→400), TaskEventConsumerIT (3, @EmbeddedKafka AC-04 end-to-end: статус из события, корреляция по businessKey, дедупликация по sourceEventId, sourceEventId не в DTO).
- Команды: `./mvnw -B verify` — BUILD SUCCESS (process-ui, gateway, model, engine).
- Дефекты: нет. Наблюдение: шумная KafkaStorageException при teardown @EmbeddedKafka (не падение). Q-TEST-01 (не блокирует): live-e2e через gateway — вариант A (smoke в DELIVERY). Окружение очищено.

## 2026-12-05T11:40:00Z — DELIVERY (round-01) — замечание пользователя
- Роль: manager. Вердикт: замечание пользователя на сдаче → DELIVERY_REWORK (cycle round-02).
- Замечание: убрать хардкод `'СОЗДАНА'` из UI, перенести в модель.
- DEC-008: в DTO задачи добавить `launchable: boolean` (вычисляется из `process-model.task.initial-state`); UI показывает иконку по `task.launchable`.

## 2026-12-05T12:00:00Z — 02-development (round-02, DELIVERY_REWORK DEC-008)
- Роль: developer+frontend. Статус: DONE, вердикт: READY_FOR_REVIEW.
- process-model: dto.Task.launchable (boolean), service/TaskService — isLaunchable(currentState)=currentState==initial-state, createTask→true; маппинг инкрементирован (record 6 args); unit обновлены. `./mvnw -B -pl process-model -am test` — BUILD SUCCESS (46).
- process-ui: types/task.launchable, LaunchControl — показ иконки по `launchable` (удалён литерал 'СОЗДАНА'/TASK_STATE_CREATED), TaskListView передаёт entry.task.launchable. tsc 0 ошибок, npm run build — SUCCESS.
- Q-DEV-02 снят (frontend завершился позже — поле фактически передаётся). Согласованность подтверждена.

## 2026-12-05T12:20:00Z — ARCHITECTURE_REVIEW (round-02, DEC-008)
- Роль: architect. Статус: DONE, вердикт: APPROVED.
- Файл: 01-architecture/review.md (секция round-02, выводы round-01 сохранены).
- Проверено: dto.Task.launchable, fromDto не переносит (асимметрия), createTask→true, getTask/listTasks по тек. состоянию, isLaunchable=currentState==initialState, listTasks без N+1; UI LaunchControl по launchable, литерал удалён, TaskListView передаёт launchable, tasksApi цел.
- Violations: нет критичных; минор — 'СОЗДАНА' в doc-комментарии, неиспользуемый changeState. Q-DEV-02 закрыт. Передача на TESTING.

## 2026-12-05T12:40:00Z — 03-testing (round-02) — FAIL (DEF-001)
- Роль: tester. Статус: DONE, вердикт: FAIL (открыт blocker DEF-001).
- Файлы: 03-testing/round-02/{test-plan,test-report,defects,questions-to-manager,step}; добавил TaskApiIT 3 теста на launchable + TaskListIT (listEntriesCarryLaunchableByCurrentState).
- DEF-001 (blocker): `POST /api/v1/tasks` без поля launchable → 400 `Cannot map 'null' into type 'boolean'`. Причина: record DTO Task — примитивный boolean launchable; Jackson 3 при отсутствии поля падает на null→boolean (FAIL_ON_NULL_FOR_PRIMITIVES). Регресс контракта (NFR-05), создание задач (AC-05), verify (AC-06).
- Команды: ./mvnw -B verify — BUILD FAILURE (process-model FAILURE: unit 46/46, IT 25 failures из-за DEF-001; engine SKIPPED). Рекомендация → boxed Boolean (направлено DEC-009). Цикл FAIL → DEVELOPMENT (round-03).

## 2026-12-05T13:10:00Z — 02-development (round-03, DEF-001)
- Роль: developer. Статус: DONE, вердикт: READY_FOR_REVIEW.
- dto/Task.java: boolean launchable → **Boolean launchable** (boxed, DEC-009); потребители проверены (toDto автобоксит, fromDto не переносит); Jackson-настройки/pom не менялись.
- Unit: dtoAcceptsNullLaunchable (TaskDtoTest). Команды: `-pl process-model -am test` — BUILD SUCCESS (unit 47/47); `-am verify` — BUILD SUCCESS (unit 47/47 + IT 41/41).
- IT тестировщика не правил — все зелёные. DEF-001 устранён. Передача на TESTING (round-03).

## 2026-12-05T13:40:00Z — 03-testing (round-03) — PASS
- Роль: tester. Статус: DONE, вердикт: PASS (7/7 AC).
- Файлы: 03-testing/round-03/{test-plan,test-report,defects,questions-to-manager,step}.
- Команды: `./mvnw -B verify` — BUILD SUCCESS (ui SUCCESS, gateway SUCCESS unit 1+IT 2, model SUCCESS unit 47+IT 41, engine SUCCESS unit 51+IT 15).
- DEF-001 verified/closed (boxed Boolean, DEC-009): createTaskReturns201WithLocationAndSystemFields → 201 (было 400); 0 вхождений 'Cannot map null into boolean' и 'expected 201 but was 400'.
- AC-03/04 без регресса: ProcessStartWithTaskIdIT 3/3, ProcessLifecycleEventsIT 1/1, TaskEventConsumerIT 3/3. Новых blocker/major нет. Q-TEST-01 перенесён (не блокирует). Окружение очищено (предсуществующие root-процессы 8051/8054 — вне зоны).

## 2026-12-05T14:00:00Z — DELIVERY (round-03-3) — замечание пользователя #2 → DEC-010
- Роль: manager. Вердикт: замечание пользователя → DELIVERY_REWORK (cycle round-04).
- Замечания: (1) после запуска процесса состояние задачи не меняется — нужно исправить по событиям + добавить переходное состояние «НЕ ОПРЕДЕЛЕНО» (после «Старт» и между событиями); (2) исключить повторный запуск процесса по задаче; (3) добавить колонку «процесс» (processInstanceId + processKey, при null — '-') в UI.
- DEC-010. AC-08/09/10 добавлены. max_rounds увеличен до 4. Направлено архитектору на ревизию дизайна (revision 2).

## 2026-12-05T14:40:00Z — 01-architecture (ревизия 2) + APPROVAL
- Роль: architect + manager. Статус: DONE, вердикт: READY_FOR_DEVELOPMENT → APPROVED_BY_USER.
- Дизайн ревизия 2: переходное состояние «НЕ ОПРЕДЕЛЕНО» (после «Старт» + между событиями), хранение processInstanceId/processKey на задаче, launchable = state==initial && processInstanceId==null, эндпоинт POST /api/v1/tasks/{id}/process, резервная корреляция по processInstanceId, UI колонка «процесс». Причина «статус не меняется» — латентность + хрупкая корреляция по businessKey + нечитаемый статус (params §5.6).
- ADR-007 (task-process-instance-undefined-state), ADR-008 (debug-логирование событий; DEBUG по умолч. INFO через logging.level).
- tasks.md дополнен T-13..T-20. Вопросы: нет. Пользователь согласовал ревизию 2 (итерация 2/3). Переход к DEVELOPMENT.

## 2026-12-05T15:10:00Z — 02-development (round-04, ревизия 2, backend)
- Роль: developer. Статус: DONE, вердикт: READY_FOR_REVIEW.
- process-model: domain/Task +processInstanceId/processKey (nullable), dto/Task +поля, dto/TaskProcessLink, exception/TaskAlreadyInProcessException (409), GlobalExceptionHandler +409, TaskProperties +undefinedState default «НЕ ОПРЕДЕЛЕНО», TaskRepository +findByProcessInstanceId, TaskService isLaunchable(state,processInstanceId)+associateProcess (404/409/append), TaskEventService applyProcessEvent(+processInstanceId; COMPLETED/TASK_COMPLETED→«НЕ ОПРЕДЕЛЕНО»; резервная запись processInstanceId; DEBUG-лог), TaskEventConsumer (ConsumerRecord; резервная корреляция по processInstanceId; DEBUG-лог), TaskController +POST /api/v1/tasks/{id}/process, application.yml +undefined-state +logging.level.
- Unit: 75 tests, 0 fail. `-pl process-model -am verify` — BUILD FAILURE ровно 1: TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState (ожид. TASK_COMPLETED, факт «НЕ ОПРЕДЕЛЕНО» — ревизия 2). Q-DEV-01: *IT (зона тестировщика) требует обновления под ревизию 2 (плановый хэндофф, tasks.md/design §11). Остальные IT зелёные.

## 2026-12-05T15:00:00Z — 02-frontend (round-04, ревизия 2)
- Роль: frontend. Статус: DONE, вердикт: READY_FOR_REVIEW.
- types/task.ts +processKey/processInstanceId (nullable)+TaskProcessLink; tasksApi +associateTaskProcess (POST /tasks/{id}/process); TaskListView +колонка «Процесс» (renderProcess, при отсутствии — '-'); LaunchProcessModal захватывает processInstanceId, onLaunched(taskId,processKey,processInstanceId); App.onLaunched вызывает associateTaskProcess потом refresh; styles.css +.process-cell. LaunchControl/processesApi без изменений (иконка по launchable).
- npm ci OK; tsc 0 ошибок; npm run build — SUCCESS (41 модуль). Хардкод 'СОЗДАНА' только в JSDoc.

## 2026-12-05T15:30:00Z — ARCHITECTURE_REVIEW (round-04)
- Роль: architect. Статус: DONE, вердикт: APPROVED.
- Файл: 01-architecture/review.md (секция round-04; выводы round-01/02 сохранены).
- Подтверждено: processInstanceId/processKey nullable, associateProcess 404/409/append «НЕ ОПРЕДЕЛЕНО» @Transactional, launchable=state==initial&&pid==null, applyProcessEvent COMPLETED/TASK_COMPLETED→«НЕ ОПРЕДЕЛЕНО», резервная корреляция по pid, DEBUG-логи без PII; UI колонка «Процесс»+associateTaskProcess+иконка по launchable.
- Violations: нет критичных; минор — DEBUG в finally, 'СОЗДАНА' в JSDoc. Q-DEV-01 — плановый хэндофф тестировщику (TaskEventConsumerIT ревизии 1→2). Передача в TESTING.

## 2026-12-05T16:00:00Z — 03-testing (round-04) — PASS
- Роль: tester. Статус: DONE, вердикт: PASS (10/10 AC).
- Файлы: 03-testing/round-04/{test-plan,test-report,defects,questions-to-manager,step}.
- Обновлён TaskEventConsumerIT (rev1→2): COMPLETED/TASK_COMPLETED → «НЕ ОПРЕДЕЛЕНО», финал PROCESS_COMPLETED; +резервная запись processInstanceId (Q-DEV-01 закрыт тестировщиком).
- Новые IT: TaskProcessLinkIT (8: POST /tasks/{id}/process→200, повторный→409, 404, 400, launchable=false при pid, nullable-поля AC-10), TaskEventConsumerIT (3→5: резервная корреляция при businessKey null; резервная запись инстанса).
- Команды: `./mvnw -B verify` — BUILD SUCCESS (ui SUCCESS, gateway unit 1+IT 2, model unit 75+IT 51, engine unit 51+IT 15).
- AC-01..07 без регресса. Новых blocker/major нет. Q-TEST-01 перенесён (не блокирует). Окружение чистое.

## 2026-12-06T09:00:00Z — DEV_OPS (round-04, DEC-011)
- Роль: devops. Статус: DONE, вердикт: READY.
- docker-compose.yml: сервис process-model — добавлен env KAFKA_BOOTSTRAP_SERVERS=${KAFKA_BOOTSTRAP_SERVERS:-kafka:29092} + depends_on kafka: service_healthy (по аналогии с process-engine). Остальное не изменено.
- Проверки: yaml.safe_load OK, docker compose config --quiet OK (набор сервисов тот же). Root-причина: дефолт application.yml localhost:9092 внутри контейнера.
- Причина обращения: process-model не подключался к Kafka в compose → статус в live-стенде не обновлялся (сообщение пользователя при запуске). Закрыто.
- Bash-ошибка «(» — команда пользователя в оболочке (неэкранированные скобки), не дефект стека.

## 2026-12-06T09:40:00Z — 01-architecture (ревизия 3, DEC-012..015)
- Роль: architect. Статус: DONE, вердикт: READY_FOR_DEVELOPMENT (rev3 финал).
- design.md rev3: источник состояния data.taskStatus (processVariable); fallback «! + taskDefinitionKey»; PROCESS_COMPLETED → «ЗАВЕРШЕНО» (DEC-014); удаление undefined-state/event-state-mapping (DEC-015); задание taskStatus в sample-process.bpmn (DEC-013). TaskEventPayload + слушатели + ProcessCompletionListener.
- ADR-009 (task-status-source, суперседирует ADR-005/частично ADR-007). tasks.md T-21..T-24. Вопросы Q-ARCH-04/05 закрыты.
- Решения пользователя: taskStatus в демо-BPMN («На согласовании»); PROCESS_COMPLETED → «ЗАВЕРШЕНО»; удалить устаревшие ключи.
- Замеч.: финальный демо-статус = «На согласовании» (taskStatus сохраняется до конца), «ЗАВЕРШЕНО» — терминальный предохранитель.
- Переход к DEVELOPMENT (round-06).

## 2026-12-06T09:30:00Z — 03-testing (round-05, live-e2e диагностика)
- Роль: tester. Статус: DONE, вердикт: PASS (дефекта в цепочке событий НЕТ).
- Поднять весь стек (kafka+model+engine+gateway) через docker-compose; все healthy. Запуск процесса с taskId.
- Фактически пришло 2 события: STARTED, TASK_CREATED. TASK_COMPLETED/COMPLETED/PROCESS_COMPLETED не публиковались.
- Причина: sampleTask (userTask) — ручная задача, никто не завершает в live; движок стоит. Полная цепочка из 5 событий подтверждена ProcessLifecycleEventsIT (PASS). Корреляция/без дублей ок.
- Q-TEST-01 закрыт (live-e2e проведён). Q-TEST-02 (рекомендация: авто-прогресс демо/службы — serviceTask или REST завершения). Q-TEST-03: код = ревизия 2, дизайн = ревизия 3 (taskStatus/fallback/«ЗАВЕРШЕНО» не реализованы) — требует нового раунда разработки (rev3).
- Статус задачи после старта = TASK_CREATED; до финала не доходит из-за невыполненного ручного userTask (не дефект).
- Очистка: docker compose down (контейнеры/сеть удалены); .data/ — предсущ., не тронут.
- Замеч.: пользователю нужно видеть прогресс статуса → Q-TEST-02 требует решения.

## 2026-12-06T13:00:00Z — 02-development (round-06, ревизия 3, backend)
- Роль: developer. Статус: DONE, вердикт: READY_FOR_REVIEW.
- process-engine (T-21/24): TaskEventPayload +taskStatus (nullable) из getVariable("taskStatus") в node/task/process слушателях; delegate/SampleAutoCompleteDelegate; bpmn: startEvent → setTaskStatus (serviceTask) → sampleTask (serviceTask autocomplete) → endEvent (нач. scriptTask → SetTaskStatusDelegate, DEC-017, без groovy); task-слушатели удалены; node-слушатели start/end.
- process-model (T-22/23): TaskEventService stateText = taskStatus | "! "+taskDefinitionKey | «ЗАВЕРШЕНО» (DEC-014); удалены undefinedState/eventStateMapping (DEC-015); associateProcess больше не append «НЕ ОПРЕДЕЛЕНО»; DEBUG-лог +taskStatus/definitionKey; TaskEventConsumer читает taskStatus+definitionKey; application.yml без event-state-mapping/undefined-state.
- Unit: -pl process-engine,process-model -am test — BUILD SUCCESS (model 69, engine 53). verify — падают только IT тестировщика (устаревшие ожидания: 5→3 события, активный user-task, «НЕ ОПРЕДЕЛЕНО» → «СОЗДАНА»). Groovy-блокер снят (DEC-017).
- Команда: no groovy; pom не менялся. Замеч.: TaskProperties in TaskEventService фактически не используется — можно удалить (не нарушение).
- Фронтенд для ревизии 3 — изменений нет (контракт состояния — строка).

## 2026-12-06T14:00:00Z — ARCHITECTURE_REVIEW (round-06, rev3)
- Роль: architect. Статус: DONE, вердикт: APPROVED.
- Файл: 01-architecture/review.md (секция round-06; прошлые секции сохранены).
- Подтверждено: data.taskStatus, BPMN setTaskStatus->sampleTask (делегаты, DEC-017), цепочка STARTED→COMPLETED→PROCESS_COMPLETED, stateText taskStatus|!<key>|«ЗАВЕРШЕНО», снятие «НЕ ОПРЕДЕЛЕНО», корреляция/дедуп/launchable в сохранности, DEBUG-лог.
- Violations: нет критичных; минор — устаревший javadoc (TaskController, TaskProcessLink), неиспользуемое taskProperties в TaskEventService. Падения IT — плановый хэндофф тестировщику (5→3 события, user-task, источник состояния). Передача в TESTING.

## 2026-12-06T15:30:00Z — 03-testing (round-06) — PASS
- Роль: tester. Статус: DONE, вердикт: PASS (10/10 AC).
- Файлы: 03-testing/round-06/{test-plan,test-report,defects,questions-to-manager,step}.
- Обновлены IT (rev3): ProcessLifecycleEventsIT 5→3 (STARTED→COMPLETED→PROCESS_COMPLETED, taskStatus=«На согласовании», нет активного user-task), ProcessStartWithTaskIdIT (5→3, businessKey=taskId, taskStatus), TaskEventConsumerIT (6→8: источник taskStatus/fallback/«ЗАВЕРШЕНО»; AC-09), TaskProcessLinkIT (associateProcess не создаёт запись состояния; «СОЗДАНА»).
- Команды: `./mvnw -B verify` — BUILD SUCCESS (71 IT, 0 fail; gateway 2, model 54, engine 15).
- AC-01..10 закрыты; без регресса (start с taskId, дедуп, launchable/409, колонка процесса). DEF-NONE, блокеров нет. Q-TEST-02 (DEC-016)/Q-TEST-03 (rev3) закрыты. Окружение чистое.

## 2026-12-06T16:40:00Z — 02-development (round-07, DEC-018 диагностика)
- Роль: developer. Статус: BLOCKED (по зоне dev — код/pom зелёные; блокирует флейки-IT тестировщика).
- Диагноз: `mvn clean install` нестабилен из-за гонки в TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState: 3 демо-события с одинаковым taskStatus, awaitState возвращался на первом, seq читался 2/3 вместо 4. Код не виноват; Jib/frontend-плагин/порядок модулей — не причина (clean install -DskipITs → SUCCESS).
- Изменений кода/pom — 0. Рекомендация: тестировщику — wait by seq.

## 2026-12-06T17:00:00Z — 03-testing (round-07) — PASS (флейки fixed)
- Роль: tester. Статус: DONE, вердикт: PASS.
- TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState: awaitState → awaitSeq(taskId,4L) + помощник awaitSeq(UUID,long) (ожидание всех 4 записей). 
- Команды: TaskEventConsumerIT 5× BUILD SUCCESS (8/8); `./mvnw -B clean install` 2× BUILD SUCCESS (~4:11); `./mvnw -B verify` BUILD SUCCESS — регресса нет. AC 10/10.
- DEF-001 (major, флейка теста) fixed/подтверждён стабильно. Открытых blocker/major нет. Окружение чистое.
- Замеч.: обновление manifest/history — зона менеджера.

## 2026-12-06T18:00:00Z — 01-architecture (rev5, DEC-020/020-a)
- Роль: architect. Статус: DONE, вердикт: READY_FOR_DEVELOPMENT.
- Ревизия 5: явный маппинг — STARTED→taskStatus (при пустом→`! <key>`, DEC-020-a); COMPLETED→«НЕ ОПРЕДЕЛЕНО»; PROCESS_COMPLETED→«ЗАВЕРШЕНО» (DEC-019/020). design.md §3.2/§5.5/§5.6/§11/§14; ADR-009 rev5; tasks T-23/T-25; step.json rev5. Q-ARCH-* нет.
- Согласовано пользователем (rev5). approval.md APPROVED_BY_USER.

## 2026-12-06T18:30:00Z — 02-development (round-08, rev5)
- Роль: developer. Статус: DONE, вердикт: READY_FOR_REVIEW.
- TaskEventService.stateTextFor(eventType, taskStatus, taskDefinitionKey): PROCESS_COMPLETED→«ЗАВЕРШЕНО»; COMPLETED→«НЕ ОПРЕДЕЛЕНО»; STARTED→taskStatus/`! <key>`. Удалена неиспользуемая инъекция taskProperties. Consumer уже передавал eventType/taskStatus/taskDefinitionKey.
- Unit `-pl process-model -am test` BUILD SUCCESS (71 тест). verify — падают 2 IT тестировщика (rev3/4).
- Q-DEV-02 (IT тестировщика требуют обновления), Q-DEV-03 (фолбэк `! <key>` тестировать на STARTED, не COMPLETED).

## 2026-12-06T19:00:00Z — ARCHITECTURE_REVIEW (round-08, rev5)
- Роль: architect. Статус: DONE, вердикт: APPROVED.
- Файл: 01-architecture/review.md (секция round-08; прошлые секции сохранены).
- Подтверждено: stateTextFor(eventType, taskStatus, taskDefinitionKey) — PROCESS_COMPLETED→«ЗАВЕРШЕНО», COMPLETED→«НЕ ОПРЕДЕЛЕНО», STARTED→taskStatus/`! <key>`; taskDefinitionKey только в ветке STARTED; просто, без новых зависимостей; AC-09/AC-04 подтверждены unit. Удалена неиспользуемая инъекция taskProperties.
- Violations: нет критичных. Падения verify — только 2 IT тестировщика (rev3/4), плановый хэндофф. Q-DEV-02/03 согласованы. Передача в TESTING.

## 2026-12-06T20:00:00Z — 03-testing (round-08) — PASS
- Роль: tester. Статус: DONE, вердикт: PASS (10/10 AC).
- Файлы: 03-testing/round-08/{test-plan,test-report,defects,questions-to-manager,step}.
- Обновлены IT (rev5): TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState — история «СОЗДАНА»→«На согласовании»(STARTED)→«НЕ ОПРЕДЕЛЕНО»(COMPLETED)→«ЗАВЕРШЕНО»(PROCESS_COMPLETED), awaitSeq(4); consumerFallsBackToNotDefinitionKeyWhenTaskStatusBlank — фолбэк `! <key>` на STARTED (не COMPLETED).
- Команды: `./mvnw -B verify` BUILD SUCCESS (71 IT, 0 fail; ~1:30). AC-01..10 закрыты; без регресса. DEF-NONE (blocker/major нет). Q-DEV-02/03 закрыты. Окружение чистое.

## 2026-12-06T20:30:00Z — DELIVERY (round-08) → ACCEPTANCE
- Роль: manager. Сдача ревизии 5; пользователь принял задачу.
- AC 10/10; review APPROVED (rev5); test PASS; verify BUILD SUCCESS (71 IT).
- DEC-021: ACCEPTED_BY_USER. 05-acceptance/checklist.md, decision.md.
- Итог: задача TASK-008 закрыта — статус DONE (ревизия 5).
