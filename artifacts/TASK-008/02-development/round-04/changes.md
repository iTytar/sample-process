# Changes: TASK-008 — 02-development, round-04 (backend, ревизия 2, DEC-010/ADR-007/ADR-008)

Реализация ревизии 2 дизайна (APPROVED_BY_USER) в **process-model** (backend): хранение
`processInstanceId`/`processKey` на задаче, переходное состояние «НЕ ОПРЕДЕЛЕНО», защита от
повторного запуска (`launchable = state==initial && processInstanceId==null`), эндпоинт
обратной связи `POST /api/v1/tasks/{id}/process` (409 при повторной попытке), резервная
корреляция по `processInstanceId`, debug-логирование приёма/обработки событий (ADR-008).

## process-model — main (зона разработчика)

| Файл | Изменение | Зачем | Задача/пункт |
|---|---|---|---|
| `src/main/java/.../domain/Task.java` | +nullable-поля `processInstanceId` (`@Column(name="process_instance_id", length=64)`) и `processKey` (`@Column(name="process_key", length=255)`), геттеры, сеттеры; `toDto(boolean launchable)` теперь передаёт `processKey`/`processInstanceId` в DTO | Хранение идентификатора запущенного процесса + ключа определения: объективный признак «везде ли запущен процесс», основа защиты от повторного запуска и резервной корреляции (AC-08/AC-10) | T-13 (ADR-007) |
| `src/main/java/.../dto/Task.java` | record: +компоненты `String processKey` (nullable), `String processInstanceId` (nullable) — в конец (после `Boolean launchable`) | Контракт задач расширяется добавочными nullable-полями (обратная совместимость, NFR-05/AC-10); системные/внешние — на входе `POST /tasks` игнорируются | T-14 (ADR-007) |
| `src/main/java/.../dto/TaskProcessLink.java` | **новый** record `{ @NotBlank @Size(max=255) String processKey, @NotBlank @Size(max=255) String processInstanceId }` — вход эндпоинта обратной связи | Аналог `StartProcessRequest` движка: связывает задачу с уже запущенным инстансом | T-14 (ADR-007 §4.3) |
| `src/main/java/.../exception/TaskAlreadyInProcessException.java` | **новый** RuntimeException (`Задача уже в процессе: {id}`) | Защита от повторного запуска (AC-08): повторная привязка → сигнал → 409 | T-15/T-16 (ADR-007) |
| `src/main/java/.../exception/GlobalExceptionHandler.java` | +`@ExceptionHandler(TaskAlreadyInProcessException)` → **409** CONFLICT (единый `ApiError`) | Маппинг 409 в единый формат ошибок (design.md §7.3, AC-08) | T-16 (ADR-007) |
| `src/main/java/.../TaskProperties.java` | +`task.undefinedState` (default `"НЕ ОПРЕДЕЛЕНО"`) + геттер/сеттер; уточнён javadoc | Конфигурируемое переходное состояние (AC-09, DEC-005/DEC-010) | T-15 (ADR-007 §5.5/§8.2) |
| `src/main/java/.../repository/TaskRepository.java` | +`Optional<Task> findByProcessInstanceId(String)` | Резервная ветка корреляции события с задачей по сохранённому инстансу (ADR-007 §5.3, AC-04) | T-17 (ADR-007) |
| `src/main/java/.../service/TaskService.java` | `isLaunchable(String state, String processInstanceId)` == `state!=null && state.equals(initialState) && processInstanceId==null`; обновлены вызовы в `createTask`/`getTask`/`listTasks`; **новый** `associateProcess(UUID, TaskProcessLink)` (`@Transactional`: 404 / guard `processInstanceId!=null` → 409 / установка полей + append `undefinedState`, seq=max+1; возврат `toDto(launchable=false)`); создание работает через `isLaunchable(initialState, null)` | `launchable` теперь учитывает и `processInstanceId` (AC-08); обратная связь привязывает задачу к процессу и мгновенно переводит в «НЕ ОПРЕДЕЛЕНО» (AC-09), атомарно (AC-08) | T-15 (ADR-007 §4.3) |
| `src/main/java/.../service/TaskEventService.java` | `applyProcessEvent(taskId, eventType, eventId, processInstanceId)`: `stateTextFor` — `COMPLETED`/`TASK_COMPLETED` → `undefinedState`, иначе `eventStateMapping.getOrDefault`; резервная запись `task.processInstanceId`, если он ещё `null`; DEBUG-логи применения («прошлое→новое», seq, sourceEventId) и дедупликации (повтор sourceEventId → skip) | Переходное «НЕ ОПРЕДЕЛЕНО» между шагами (AC-09, §5.5); резервная защита AC-08 от «висящего» незапущенного процесса (§5.5); диагностика (ADR-008 §9.1) | T-17, T-20 (ADR-007/008) |
| `src/main/java/.../kafka/TaskEventConsumer.java` | сигнатура `onEvent(ConsumerRecord<String,String>, Acknowledgment)` (topic/partition/offset); `resolveTaskId`: основная ветка по `businessKey` (UUID + `existsById`), резервная по `data.processInstanceId` (`findByProcessInstanceId`); при неразрешении — WARN + ack; DEBUG-логи приёма (до/после парсинга) и итога корреляции; DI `TaskRepository` | Вторая (резервная) ветка корреляции снижает зависимость от хрупкого `businessKey` (§5.6 п.2, AC-04); DEBUG-диагностика (ADR-008 §9.1) | T-17, T-20 (ADR-007/008) |
| `src/main/java/.../controller/TaskController.java` | **новый** `POST /api/v1/tasks/{id}/process` (`@Valid` `TaskProcessLink`) → `associateProcess` → **200** `dto.Task` | Эндпоинт обратной связи (ADR-007 §4.3), вызывается UI сразу после `202` от `start` | T-16 (ADR-007) |
| `src/main/resources/application.yml` | +`process-model.task.undefined-state: НЕ ОПРЕДЕЛЕНО`; +блок `logging.level.net.tyt.process.model.kafka/service: INFO` | Конфигурация переходного состояния (AC-09, §8.2); DEBUG по требованию (ADR-008 — по умолчанию INFO) | T-15/T-20 (ADR-007/008 §8.2) |

## process-model — unit-тесты (зона разработчика)

| Файл | Изменение |
|---|---|
| `test/.../domain/TaskDtoTest.java` | +`toDtoCarriesProcessFields`, `toDtoKeepsProcessFieldsNullWhenNotAssociated`, `fromDtoIgnoresProcessFields`; обновлены конструкторы 6→8 арг. |
| `test/.../domain/TaskStateDtoTest.java` | конструктор DTO `Task` 6→8 арг. |
| `test/.../service/TaskServiceTest.java` | +`associateProcess*` (200/404/409/конфигурируемый undefinedState), +`getTask*/listTasks` с `processInstanceId` (launchable false/true); обновлены конструкторы и helper-методы |
| `test/.../service/TaskEventServiceTest.java` | +`completedAndTaskCompletedMapToUndefinedState`, `undefinedStateIsConfigurable`, `startedUsesDefaultMappingNotUndefined`, `*ProcessInstanceId*` (запись при null / не перезаписывает / не пишет blank); обновлены вызовы `applyProcessEvent` 3→4 арг. |
| `test/.../kafka/TaskEventConsumerTest.java` | сигнатура на `ConsumerRecord`; +`fallsBackToProcessInstanceIdWhen*` (blank/не-UUID), +`skipsAndAcksWhenTaskNotResolvedByEitherBranch`; +`logsDebugOnReceiveAndCorrelationWhenDebugEnabled`, +`debugLogsAreAbsentByDefaultInfoLevel` (ADR-008) |
| `test/.../controller/TaskControllerTest.java` | **новый** — делегирование `associateProcess`, проброс 404/409 (T-16) |
| `test/.../exception/GlobalExceptionHandlerTest.java` | **новый** — `TaskAlreadyInProcessException` → 409 (единый `ApiError`), `TaskNotFoundException` → 404 |
| `test/.../TaskPropertiesTest.java` | **новый** — default `undefinedState`/`initialState`/`eventStateMapping`, конфигурируемость |

## Не изменялось (зоны вне разработчика)

- `*IT.java` (TaskApiIT/TaskListIT/PersistenceIT/TaskEventConsumerIT) и `src/test/resources/it/**`
  — **не трогал** (зона тестировщика). См. `self-check.md`: падение
  `TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState` — **ожидаемое
  изменение контракта по ревизии 2 (AC-09)** и требует обновления теста тестировщиком
  (COMPLETED/TASK_COMPLETED → «НЕ ОПРЕДЕЛЕНО», а не имя eventType). Остальные IT зелёные —
  DTO-расширение обратно совместимо (AC-10, NFR-05).
- `01-architecture/**`, `03-testing/**` — без изменений.
- `process-ui/**` — без изменений (T-19 — зона frontend; не в этом раунде).
- `process-engine/**`, `process-gateway/**` — без изменений (ревизия 2 их не требует, §2).
- `pom.xml` — без изменений (новых зависимостей нет; debug-логи — только `log.debug`).
