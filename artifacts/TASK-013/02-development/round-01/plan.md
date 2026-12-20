# Plan: TASK-013 — DEVELOPMENT (backend), round-01

- Шаг: 02-development, round-01
- Роль: developer
- Основание: `01-architecture/design.md` (рев. 3, §5/§6/§7/§8/§14/§15), `01-architecture/tasks.md`
  (T-01..T-04), ADR-001 (рев. 2), ADR-002 (рев. 2), ADR-003 (рев. 2), ADR-005 (рев. 2),
  ADR-006 (рев. 2, по DEC-006; ADR-004 — SUPERSEDED), `decisions.md` (DEC-001..007).
- Зоны записи: `process-model/src/main/**`, `process-model/src/test/**` (кроме `*IT.java`),
  `artifacts/TASK-013/02-development/**`. `pom.xml` (0 новых зависимостей), `process-engine/**`,
  `process-gateway/**`, `process-ui/**`, `src/test/resources/it/**` — не трогаю.

## Закрываемые задачи

- **T-01 [mdl]** — JPA-сущность `ProcessStep` (таблица `process_step`, UNIQUE(pi, step_id))
  + `ProcessStepRepository`.
- **T-02 [mdl]** — `ProcessStepService` (recordStarted/recordCompleted/clearProcess/removeStep/
  firstActiveStep) + новая state-машина `TaskEventService` на `ProcessStep{id, name}`
  (ADR-006 §3) + системные id-константы и подгруппа `engine` в `TaskProperties`.
- **T-03 [mdl]** — `ProcessEngineClient` (REST `POST /api/v1/processes/{pi}/steps/complete`,
  контракт TASK-012) + `EngineOutcome` (различение 204/404-instance/404-step/4xx-5xx/недоступен)
  + конфигурация `process-model.engine.*` в `application.yml`.
- **T-04 [mdl]** — эндпоинт `POST /api/v1/tasks/{id}/complete-step` (без тела) +
  `CompleteStepService` (self-healing по 404 движка, design §8) + DTO
  (`ProcessStep`, `TaskState.state`, `Task.acknoledged` — переименование `launchable` по DEC-006)
  + 4 новых исключения + обработчики в `GlobalExceptionHandler`.

Задачи T-05 (devops/compose), T-06 (frontend), T-07/T-08 (интеграционные `*IT.java`,
зона тестировщика) — **в этом раунде не реализуются**.

## Порядок

1. T-01: `domain/ProcessStep.java`, `repository/ProcessStepRepository.java`.
2. T-02: `service/ProcessStepService.java`; переписать `domain/TaskState.java`
   (+`state_id`), `service/TaskEventService.java` (новая state-машина + трекер),
   `TaskProperties` (системные id-константы, `Engine`).
3. T-03: `client/ProcessEngineClient.java` + `client/EngineOutcome.java`;
   `application.yml` (+блок `engine`).
4. T-04: `dto/ProcessStep.java`, `dto/TaskState.java`, `dto/Task.java`
   (`acknoledged`), `domain/Task.toDto(boolean)`, `service/TaskService.java`
   (`isAcknoledged` по `stateId`), `service/CompleteStepService.java`, 4 исключения,
   `GlobalExceptionHandler` (+4 обработчика), `TaskController` (+`completeStep`).
5. Unit-тесты: новые `ProcessStepServiceTest`, `ProcessEngineClientTest`,
   `CompleteStepServiceTest`; обновить `TaskEventServiceTest`, `TaskServiceTest`,
   `TaskControllerTest`, `GlobalExceptionHandlerTest`, `TaskDtoTest`, `TaskStateDtoTest`,
   `TaskEventConsumerTest`.
6. `./mvnw -B -pl process-model -am test` — зелёная (полный `verify` с IT не запускается:
   IT — зона тестировщика T-07/T-08).

## Ключевые проектные решения (по дизайн-документам, без отклонений)

- Маппинг 404 движка (R10): маркер «инстанс процесса не найден» → INSTANCE_NOT_FOUND;
  любой другой/нераспознанный 404 → STEP_NOT_FOUND (безопасное самоисцеление).
- Self-heal 409-сценарии переиспользуют `TaskHasNoActiveStepException` со вторым
  публичным конструктором (String message) — сохраняются ровно 4 exception-класса
  и 4 обработчика (design §7.3/§8).
- `EngineOutcome` — record `(Kind, Integer httpStatus)`: http-код нужен для сообщения
  502 «Движок процессов вернул ошибку (код N)» (documented deviation, changes.md).
- REST-канал: `RestClient` (spring-web, уже в BOM) + `SimpleClientHttpRequestFactory`,
  таймауты 5s/10s из `TaskProperties.Engine` (DEC-019 — без отдельного config-пакета),
  ObjectMapper — автоконфигурируемый `tools.jackson.databind.ObjectMapper` (Jackson 3).

## Затрагиваемые файлы

### process-model (src/main)
- `domain/ProcessStep.java` — новый (T-01)
- `repository/ProcessStepRepository.java` — новый (T-01)
- `service/ProcessStepService.java` — новый (T-02)
- `service/TaskEventService.java` — переписать (T-02)
- `domain/TaskState.java` — переписать (+`state_id`, T-02)
- `TaskProperties.java` — +системные id-константы, +`Engine` (T-02/T-03)
- `client/ProcessEngineClient.java`, `client/EngineOutcome.java` — новые (T-03)
- `src/main/resources/application.yml` — +`process-model.engine.*` (T-03)
- `dto/ProcessStep.java` — новый (T-04)
- `dto/TaskState.java`, `dto/Task.java` — новое тело/`acknoledged` (T-04, DEC-006)
- `domain/Task.java` — `toDto(boolean acknoledged)` (T-04)
- `service/TaskService.java` — переписать (`isAcknoledged`, `createTask`, `changeState`) (T-04)
- `service/CompleteStepService.java` — новый (T-04)
- `exception/{TaskNotInProcessException, TaskHasNoActiveStepException, EngineResponseException, EngineUnavailableException}.java` — новые (T-04)
- `exception/GlobalExceptionHandler.java` — +4 обработчика (T-04)
- `controller/TaskController.java` — +`completeStep` (T-04)

### process-model (src/test, unit)
- `service/ProcessStepServiceTest.java` — новый (T-02)
- `service/TaskEventServiceTest.java` — переписать (T-02)
- `client/ProcessEngineClientTest.java` — новый (T-03)
- `service/CompleteStepServiceTest.java` — новый (T-04)
- `service/TaskServiceTest.java` — переписать (T-04)
- `controller/TaskControllerTest.java` — обновить (T-04)
- `exception/GlobalExceptionHandlerTest.java` — +4 кейса (T-04)
- `domain/TaskDtoTest.java` — `acknoledged` (T-04)
- `domain/TaskStateDtoTest.java` — `ProcessStep`-маппинг (T-04)
- `kafka/TaskEventConsumerTest.java` — форма state (T-04)

`TaskEventConsumerIT.java` и остальные `*IT.java` — не изменяются (зона тестировщика).
