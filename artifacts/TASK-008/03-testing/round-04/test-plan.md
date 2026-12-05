# План тестирования: TASK-008 — 03-testing, round-04 (ревизия 2)

- Роль: tester
- Раунд: 04
- Причина цикла: `TESTING` — проверка ревизии 2 (DEC-010 / ADR-007 / ADR-008)
  после `ARCHITECTURE_REVIEW round-04 (APPROVED)`; база — `design.md` (ревизия 2).
- Область: `process-model` (ревизия 2: `processInstanceId`/`processKey` на задаче,
  эндпоинт `POST /api/v1/tasks/{id}/process`, переходное «НЕ ОПРЕДЕЛЕНО», резервная
  корреляция, резервная запись инстанса, debug-логи) + `process-ui/frontend`
  (колонка «процесс», `associateTaskProcess`). `process-engine`/`process-gateway` —
  без изменений (проверяются на отсутствие регресса).

## Матрица покрытия критериев приёмки

| AC | Тип | Тест/проверка | Что проверяем |
|---|---|---|---|
| AC-01 | unit + frontend build | `TaskApiIT.createTaskReturnsLaunchableTrueForInitialState`, `TaskListIT.listEntriesCarryLaunchableByCurrentState`; `LaunchControl.tsx` (`launchable`), `npm run build` | Иконка «Запуск» только при `task.launchable==true`; `launchable` корректен (СОЗДАНА→true, иное→false); литерал `'СОЗДАНА'` в исполняемом коде отсутствует |
| AC-02 | unit (UI-контракт) + frontend build | `LaunchProcessModal` + `listProcesses()` — контракт, без изменений; `npm run build` | Модал выбора процесса из загруженных в Camunda; сборка зелёная |
| AC-03 | integration (engine) | `ProcessStartWithTaskIdIT` (3/3), `ProcessLifecycleEventsIT` (5 событий), `ProcessStartApiIT` | `POST /api/v1/processes/{key}/start` c `taskId` → 202 + businessKey == id задачи + переменная `taskId`; обратная совместимость (без `taskId` → 202) |
| AC-04 | integration (model, `@EmbeddedKafka`) | `TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState`, `consumerUsesReserveCorrelationByProcessInstanceIdWhenBusinessKeyMissing`, `consumerWritesReserveProcessInstanceIdWhenTaskNotAssociated` | Статус задачи из события движка; финал из `PROCESS_COMPLETED`; корреляция по `businessKey` и резервная по `processInstanceId`; резервная запись инстанса; дедупликация |
| AC-05 | unit (UI-контракт) + integration + frontend build | `TaskApiIT` (создание, пагинация), `TaskListIT` (разделы), `npm run build`; grep `StateChangeControl` | Ручная смена статуса в UI отсутствует; создание/пагинация/разделы не регрессированы; список без регресса |
| AC-06 | integration (reactor) | `./mvnw -B verify` (корень) → **BUILD SUCCESS**; существующие IT без регресса; `start` без тела → 202 | Сборка зелёная; существующие IT (model/engine/gateway) не регрессируют; контракт запуска обратно совместим |
| AC-07 | unit (UI-контракт) + frontend build | `LaunchProcessModal` (пустой выбор/`ApiError.message`, модал не закрывается); `npm run build` | Ошибки запуска/обработки отображаются пользователю; модал не закрывается без успеха |
| AC-08 | integration (model) | `TaskProcessLinkIT.associateProcessWritesProcessFieldsAndMakesTaskNonLaunchable`, `associateProcessTwiceReturns409`, `associateProcessForUnknownTaskReturns404`, `associateProcessWithBlankFieldsReturns400`, `launchableRemainsFalseWhenStateReturnsToInitialWithProcessBound`; `TaskEventConsumerIT.consumerWritesReserveProcessInstanceIdWhenTaskNotAssociated` | `POST /tasks/{id}/process` → 200: поля записаны, `launchable=false`, состояние «НЕ ОПРЕДЕЛЕНО»; повторный → **409**; `launchable = state==initial && processInstanceId==null` (после привязки — false даже при возврате в СОЗДАНА); 404/400 |
| AC-09 | integration (model) | `TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState` (индексы 3/4 = «НЕ ОПРЕДЕЛЕНО», 1/2 = реальное, 5 = финал); `TaskProcessLinkIT.associateProcessWritesProcessFieldsAndMakesTaskNonLaunchable` (привязка → «НЕ ОПРЕДЕЛЕНО») | `COMPLETED`/`TASK_COMPLETED` → «НЕ ОПРЕДЕЛЕНО»; `STARTED`/`TASK_CREATED` → реальное состояние; `PROCESS_COMPLETED` → финал; `associateProcess` → переход в «НЕ ОПРЕДЕЛЕНО» (история/state) |
| AC-10 | integration (model) + frontend build | `TaskProcessLinkIT.taskDtoCarriesNullableProcessFieldsBeforeAndAfter`, `taskListEntriesCarryProcessFields`; `TaskEventConsumerIT` (`getTask`); `TaskListView.renderProcess` + `npm run build` | В `GET /api/v1/tasks` и в списке поля `processInstanceId`/`processKey` присутствуют (nullable: `null` до запуска, заполнены после); UI колонка «процесс» (`-` при null); процесс `AssociateTaskProcess` в UI после `202` |

> AC-01..AC-07 — подтверждаются **без регресса** (реализованы ревизией 1, round-01/02/03
> APPROVED/PASS). Ревизия 2 их процессуально не затрагивает (изменения локализованы,
> NFR-05). AC-08..AC-10 — новые критерии ревизии 2 (DEC-010), проверяются интеграционно.

## Сценарии и объём

- Обновлён контракт ревизии 1 → 2 в `TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState`
  (плановый хэндофф, см. Q-DEV-01 round-04/design §11 AC-09).
- Новые IT: `TaskProcessLinkIT` (8 тестов — AC-08/AC-10/AC-09-привязка),
  `TaskEventConsumerIT` (2 новых — резервная корреляция, резервная запись инстанса).
- Отсутствие регресса AC-01..AC-07 — через полный `./mvnw -B verify` (все модули).
- Инфраструктура: `@EmbeddedKafka` (topic `task-events`, partitions=1) — как в process-engine;
  файловый H2 во временном каталоге (`@DynamicPropertySource`) — не in-memory, не `./data/h2/`.
