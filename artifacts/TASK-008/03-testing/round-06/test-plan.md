# Test Plan — round-06 (ревизия 3, DEC-012..DEC-017, ADR-009/010)

- TASK: TASK-008
- Шаг: 03-testing, раунд 06
- Роль: tester
- Дата: 2026-12-06
- Основание: `00-intake/decisions.md` (DEC-012..017), `01-architecture/design.md` (ревизия 3, финал),
  `01-architecture/ADR-009`, `ADR-010`, `01-architecture/tasks.md` (T-21..T-24),
  `01-architecture/review.md` (round-06 — APPROVED, плановый хэндофф `*IT.java`),
  `02-development/round-06/changes.md`, `self-check.md` (падения `verify` только на IT тестировщика).

## Цель раунда

Привести `*IT.java` под **ревизию 3** (источник состояния — `data.taskStatus` / fallback
`! <key>` / «ЗАВЕРШЕНО»; демо-процесс — авто-прогресс, `STARTED → COMPLETED →
PROCESS_COMPLETED`, 3 события; нет активного user-task; снято «НЕ ОПРЕДЕЛЕНО»;
`associateProcess` без записи состояния) и добиться зелёной сборки `./mvnw -B verify`.

## Матрица покрытия

| AC | Тест | Тип | Что проверяем |
|---|---|---|---|
| AC-01 | `TaskApiIT.launchableReflectsCurrentStateAmongCreateGetAndStateChange`; `TaskListIT.listEntriesCarryLaunchableByCurrentState`; `TaskProcessLinkIT.launchableRemainsFalseWhenStateReturnsToInitialWithProcessBound` | integration | иконка «Запуск» по признаку `launchable` (источник в контракте process-model); `launchable` корректен по состоянию и по `processInstanceId` |
| AC-02 | `ProcessesApiIT.listProcessesReturns200WithSampleDefinitionFields`, `deployValidBpmnReturns201AndAppearsInList` | integration | список загруженных процессов (модал выбора) из `GET /api/v1/processes`; не-регресс |
| AC-03 | `ProcessStartWithTaskIdIT.startWithTaskIdSendsBusinessKeyEqualToTaskIdInAllEvents` | integration | `POST .../start {taskId}` → 202 + pi; `data.businessKey` == id задачи во всех 3 событиях; `PROCESS_COMPLETED` несёт businessKey |
| AC-04 | `TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState`; `ProcessLifecycleEventsIT.startAndCompletePublishesThreeEventsInOrder` | integration | статус из события движка (end-to-end `@EmbeddedKafka`); демо-процесс сам доходит до `PROCESS_COMPLETED` (3 события: STARTED→COMPLETED→PROCESS_COMPLETED); состояние из `data.taskStatus` |
| AC-05 | `TaskApiIT` (создание/история/состояние), `TaskListIT` (пагинация/разделы), `TaskProcessLinkIT` | integration | список/создание/пагинация без регресса; ручная смена статуса в UI удалена (ревизия дизайна/review) |
| AC-06 | `./mvnw -B verify` (корень) | e2e (сборка) | BUILD SUCCESS; существующие IT (process-model/engine/gateway) не регрессируют; `ProcessStartApiIT`/`ProcessesApiIT.startProcessNotRegressed`/`ProcessStartWithTaskIdIT.startWithoutBodyReturns202Legacy` — обратная совместимость `start` |
| AC-07 | review/design + `ProcessesApiIT` (start 400/404) | static+integration | ошибки запуска → 400/404 (`ApiError`); UI отображает (ревизия дизайна) |
| AC-08 | `TaskProcessLinkIT.associateProcessWritesProcessFieldsAndMakesTaskNonLaunchable`, `associateProcessTwiceReturns409`; `TaskEventConsumerIT.consumerWritesReserveProcessInstanceIdWhenTaskNotAssociated` | integration | `POST /tasks/{id}/process` → 200 + поля записаны + `launchable=false`; повторный POST → 409; `launchable = state==initial && processInstanceId==null` |
| AC-09 | `TaskEventConsumerIT.consumerUsesTaskStatusAsStateWhenPresent`, `consumerFallsBackToNotDefinitionKeyWhenTaskStatusBlank`, `consumerUsesCompletedWhenTaskStatusAndKeyBlank`, `consumerAppliesProcessEventsUpToCompletedState`; `TaskProcessLinkIT.associateProcessWritesProcessFieldsAndMakesTaskNonLaunchable` | integration | состояние = `data.taskStatus`; fallback `! <key>`; при пустых обоих (`PROCESS_COMPLETED`) → «ЗАВЕРШЕНО»; **нет** «НЕ ОПРЕДЕЛЕНО»; `associateProcess` не создаёт запись состояния («СОЗДАНА» до события) |
| AC-10 | `TaskProcessLinkIT.taskDtoCarriesNullableProcessFieldsBeforeAndAfter`, `taskListEntriesCarryProcessFields` | integration | колонка «процесс»: `processKey`/`processInstanceId` (nullable) в контракте задачи; `null` до запуска, заполнены после привязки; «-» в UI при отсутствии |

## План правок `*IT.java` (зона тестировщика)

| Файл | Правка |
|---|---|
| `process-engine/.../ProcessLifecycleEventsIT` | цепочка 5→**3** события (STARTED→COMPLETED→PROCESS_COMPLETED); убрать завершение user-task; явно проверить **отсутствие** активного user-task (DEC-016); добавить проверку `data.taskStatus` == «На согласовании» на всех событиях |
| `process-engine/.../ProcessStartWithTaskIdIT` | цепочка 5→**3** события; убрать завершение user-task; проверить отсутствие активного user-task; `data.taskStatus` == «На согласовании»; businessKey *== taskId* во всех событиях |
| `process-model/.../TaskEventConsumerIT` | источник состояния: publish с `taskStatus`; история по новой формуле; **3** новых теста AC-09 (taskStatus / fallback `! <key>` / «ЗАВЕРШЕНО»); резервная корреляция — после `associateProcess` состояние остаётся «СОЗДАНА» (без «НЕ ОПРЕДЕЛЕНО») |
| `process-model/.../TaskProcessLinkIT` | `associateProcess` **не** создаёт запись состояния: состояние после привязки = «СОЗДАНА» (seq=1), история = 1 запись |

Остальные IT (`ProcessStartApiIT`, `ProcessesApiIT`, `TaskApiIT`, `TaskListIT`, `PersistenceIT`,
`GatewayWebIT`) — **без изменений** (контракт не затронут ревизией 3).
