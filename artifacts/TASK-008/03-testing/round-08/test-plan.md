# Test Plan — round-08 (ревизия 5 дизайна: явный маппинг состояния по типу события, DEC-020/DEC-020-a)

- TASK: TASK-008
- Шаг: 03-testing, раунд 08
- Роль: tester
- Дата: 2026-12-06
- Причина цикла: плановый хэндофф после ревизии 5 (DEC-020 + DEC-020-a, ADR-009 rev5).
  `./mvnw -B verify` падал на 2 IT `TaskEventConsumerIT` (rev3/rev4-контракт, зона тестировщика).

## Контекст ревизии 5 (DEC-020 + DEC-020-a)

Явный маппинг «событие → состояние задачи» по типу события:

| `eventType` | `data.taskStatus` | `state` задачи |
|---|---|---|
| `STARTED` (и `TASK_CREATED`/`TASK_COMPLETED`, если публикуются) | не пуст | `taskStatus` (напр. «На согласовании») |
| `STARTED` | пуст/`null` + `taskDefinitionKey` | `"! " + taskDefinitionKey` (DEC-020-a) |
| `COMPLETED` | любой (непуст/пуст/`null`) | **«НЕ ОПРЕДЕЛЕНО»** (DEC-020, без `! <key>`) |
| `PROCESS_COMPLETED` | любой | **«ЗАВЕРШЕНО»** (DEC-019/020, всегда) |

Демо-цепочка `STARTED → COMPLETED → PROCESS_COMPLETED` (ADR-010): **«На согласовании» → «НЕ ОПРЕДЕЛЕНО» → «ЗАВЕРШЕНО»**.
`associateProcess` — не создаёт запись состояния (без «НЕ ОПРЕДЕЛЕНО»).

## Матрица «AC → тест → тип»

| AC | Тест | Тип | Проверяем |
|---|---|---|---|
| AC-01 | `TaskApiIT`/`TaskListIT`/`TaskProcessLinkIT` (launchable по состоянию и `processInstanceId`); UI — ревизия дизайна/review | integration | иконка «Запуск» только для `launchable` (СОЗДАНА и `processInstanceId==null`) |
| AC-02 | `ProcessesApiIT` (список определений); модал — ревизия/review | integration | клик → модал выбора процесса (загруженные Camunda) |
| AC-03 | `ProcessStartWithTaskIdIT.startWithTaskIdSendsBusinessKeyEqualToTaskIdInAllEvents` | integration | `businessKey == taskId` + `202` + `processInstanceId`; передача задачи в процесс |
| AC-04 | **`TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState`** (end-to-end `@EmbeddedKafka`); `ProcessLifecycleEventsIT` (демо доходит до `PROCESS_COMPLETED`) | integration end-to-end | демо-цепочка `STARTED → COMPLETED → PROCESS_COMPLETED`; состояние по событиям |
| AC-05 | `TaskApiIT`/`TaskListIT`/`TaskProcessLinkIT` (создание/пагинация/разделы); UI — ревизия/review | integration | ручная смена удалена; список без регресса |
| AC-06 | **`./mvnw -B verify`** (корень) BUILD SUCCESS; `ProcessStartWithTaskIdIT.startWithoutBodyReturns202Legacy` | build + integration | сборка зелёная; обратная совместимость `start` |
| AC-07 | `ProcessesApiIT` (start 400/404); UI — ревизия/review | integration | ошибки запуска отображаются пользователю |
| AC-08 | `TaskProcessLinkIT` (повторный POST → 409); `TaskEventConsumerIT.consumerWritesReserveProcessInstanceIdWhenTaskNotAssociated` | integration | `launchable = state==initial && processInstanceId==null`; повторный запуск блокируется |
| **AC-09** | **`TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState` / `consumerUsesTaskStatusAsStateWhenPresent` / `consumerFallsBackToNotDefinitionKeyWhenTaskStatusBlank` / `consumerUsesCompletedWhenTaskStatusAndKeyBlank`; `consumerUsesReserveCorrelationByProcessInstanceIdWhenBusinessKeyMissing`** | integration end-to-end | **явный маппинг по типу события**: `STARTED` (+непустой → `taskStatus`; пустой → `! <key>`, DEC-020-a), `COMPLETED` → «НЕ ОПРЕДЕЛЕНО», `PROCESS_COMPLETED` → «ЗАВЕРШЕНО»; `associateProcess` без «НЕ ОПРЕДЕЛЕНО» |
| AC-10 | `TaskProcessLinkIT.taskDtoCarriesNullableProcessFieldsBeforeAndAfter`/`taskListEntriesCarryProcessFields`; колонка «процесс» — ревизия | integration | `processKey`/`processInstanceId` в контракте; колонка «-» при null |

## Обновление IT под ревизию 5 (зона `*IT.java`)

`process-model/src/test/java/net/tyt/process/model/TaskEventConsumerIT.java`:

1. `consumerAppliesProcessEventsUpToCompletedState` — история теперь ожидает цепочку
   **«СОЗДАНА» → «На согласовании» (`STARTED`) → «НЕ ОПРЕДЕЛЕНО» (`COMPLETED`) → «ЗАВЕРШЕНО» (`PROCESS_COMPLETED`)**
   (раньше — трижды «На согласовании»). Ожидание применения записей — по `seq == 4L` (`awaitSeq`).
2. `consumerFallsBackToNotDefinitionKeyWhenTaskStatusBlank` — фолбэк `! <key>` проверяется на
   событии **`STARTED`** (а не `COMPLETED`); для `COMPLETED` по DEC-020 — «НЕ ОПРЕДЕЛЕНО».
3. Обновлён класс/метод-джавадок под ревизию 5.

## Критерии готовности

- `./mvnw -B verify` (корень) — **BUILD SUCCESS** (unit + integration всех модулей).
- AC-01..AC-10 подтверждены (10/10), нет открытых `blocker`/`major`.
- Только `*IT.java` и `artifacts/TASK-008/03-testing/**`; main/unit/pom — не изменялись.
