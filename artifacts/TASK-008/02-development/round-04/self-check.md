# Self-check: TASK-008 — 02-development, round-04 (backend, ревизия 2)

## Команды и результат

### Базлайн (до изменений)
- `./mvnw -B -pl process-model -am test` → **BUILD SUCCESS** (Tests run: 47, Failures 0).

### После изменений
- `./mvnw -B -pl process-model -am test` → **BUILD SUCCESS**
  - **Tests run: 75, Failures: 0, Errors: 0, Skipped: 0**
  - составы: `TaskControllerTest` 3, `TaskPropertiesTest` 4, `TaskEventConsumerTest` 11,
    `GlobalExceptionHandlerTest` 2, `TaskServiceTest` 25, `TaskEventServiceTest` 11,
    `TaskDtoTest` 12, `TaskStateDtoTest` 7.
- `./mvnw -B -pl process-model -am verify` → **BUILD FAILURE** (только 1 IT тестировщика —
  единичный, ожидаемый; см. ниже). Unit — зелёные.

### Разбор падения в `verify`

```
TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState:123->assertHistoryState:264
expected: "TASK_COMPLETED"
 but was: "НЕ ОПРЕДЕЛЕНО"
```

- **Файл:** `process-model/src/test/java/.../TaskEventConsumerIT.java` (зона тестировщика —
  `*IT.java`, я его **не изменял**).
- **Причина:** этот IT ожидал старое поведение **ревизии 1** (комментарий в IT: «маппинг по
  умолчанию: state = eventType»), для индексов истории 3 (`TASK_COMPLETED`) и 4 (`COMPLETED`)
  — ожидает сами имена eventType. По **одобренной ревизии 2** (design §5.5, AC-09,
  ADR-007) `COMPLETED`/`TASK_COMPLETED` → **переходное «НЕ ОПРЕДЕЛЕНО»**, а не имя
  eventType. IT-контракт устарел и требует **обновления тестировщиком**.
- **Не является дефектом реализации:** реализация соответствует дизайну ревизии 2
  (мои unit-тесты `completedAndTaskCompletedMapToUndefinedState` и `startedUsesDefaultMappingNotUndefined`
  это подтверждают: `COMPLETED`/`TASK_COMPLETED` → «НЕ ОПРЕДЕЛЕНО», `STARTED` → «STARTED»).
- **Отмечено для менеджера/тестировщика:** IT `TaskEventConsumerIT` (и возможно другие
  `*IT`, связанные с контрактом состояний) требует пересмотра по AC-09/§11: после `COMPLETED`
  история будет содержать «НЕ ОПРЕДЕЛЕНО», после `PROCESS_COMPLETED` — финал.
  Задача (skills): `test-report.md`/`defects.md` — зона тестировщика; `01-architecture/design.md`
  §11 (AC-09) это явно предусматривает.

### Полный результат `verify` по модулю process-model
- Unit: 75/75 зелёные.
- IT: `TaskApiIT`, `TaskListIT`, `PersistenceIT` — зелёные (DTO-расширение
  `processKey`/`processInstanceId` **обратно совместимо** — AC-10/NFR-05 подтверждены).
  `TaskEventConsumerIT` — 1 падение (контракт ревизии 2, см. выше).

## Покрытие (оценка)

- `associateProcess`: 200 (поля записаны, «НЕ ОПРЕДЕЛЕНО», launchable=false), 404, 409
  (защита от повторного запуска, поля не перезаписываются), конфигурируемый
  `undefinedState` — покрыты unit.
- `launchable = state==initial && processInstanceId==null`: создание → true; getTask/
  listTasks: `processInstanceId==null`+`СОЗДАНА` → true; `processInstanceId!=null` → false
  (даже при `СОЗДАНА`) — покрыты unit.
- Маппинг «событие→состояние»: `COMPLETED`/`TASK_COMPLETED` → «НЕ ОПРЕДЕЛЕНО»;
  `STARTED`/`TASK_CREATED`/`PROCESS_COMPLETED` → маппинг (default = eventType); конфигурируемый
  `undefinedState` — покрыты unit.
- Резервная корреляция по `processInstanceId` (blank/не-UUID businessKey), пропуск при
  неразрешении; резервная запись `processInstanceId` (при null / не перезаписывает / не
  пишет blank) — покрыты unit.
- Дедупликация по `sourceEventId` (skip, idempotent) — unit (`applyProcessEventDeduplicatesBySourceEventId`)
  + IT (`consumerDeduplicatesByIdempotentEventId` — зелёный, не изменял).
- DEBUG-логи приёма/корреляции/применения/дедупликации — unit (`logsDebugOnReceiveAndCorrelationWhenDebugEnabled`,
  `debugLogsAreAbsentByDefaultInfoLevel`), без PII.
- Эндпоинт `POST /api/v1/tasks/{id}/process` — контроллер (делегирование, проброс 404/409)
  + `GlobalExceptionHandler` 409/404 (формат `ApiError`).

## Известные ограничения

- **Не подтверждён сквозной live-e2e** первоисточник «статус не меняется» (§5.6 п.2 — 
  корреляция по businessKey); ревизия 2 спроектирована **избыточно** (синхронное
  «НЕ ОПРЕДЕЛЕНО» + резервная корреляция + хранение `processInstanceId`) — это зафиксировано
  в design §5.6/§14 как задача тестирования.
- **`processKey` в событии движка отсутствует** → в резервном (потребительском) сценарии
  записи `processInstanceId` ключ определения остаётся `null` (ADR-007/§5.5): UI покажет `-`
  по `processKey` только через синхронный `associateProcess` (T-19 / frontend).
- `ddl-auto=update` добавление nullable-колонок `process_instance_id`/`process_key` —
  поддерживается для H2 (текущая среда); для иной СУБД — миграция вне scope.
- `process-ui/**` (T-19: колонка «процесс», вызов `associateTaskProcess`) — **вне данного
  раунда** (зона frontend).

## Запуск (для менеджера, справочно)

Backend-единицы/IT — через `./mvnw -B -pl process-model -am test|verify`. UI — `npm run build`
в `process-ui/frontend`.
