# Test Report — round-08 (ревизия 5, DEC-020 + DEC-020-a, ADR-009 rev5)

- TASK: TASK-008
- Шаг: 03-testing, раунд 08
- Роль: tester
- Дата: 2026-12-06
- Статус: **DONE**
- Вердикт: **PASS**

## Контекст

Плановый хэндофф после ревизии 5 дизайна (DEC-020/DEC-020-a, ADR-009 rev5). Ревизия 5
меняет маппинг «событие → состояние» на **явный и простой по типу события**:
`COMPLETED` → **«НЕ ОПРЕДЕЛЕНО»** (без вложенного фолбэка `! <key>`), `STARTED` →
`data.taskStatus` / при пустом `! <taskDefinitionKey>` (только `STARTED`, DEC-020-a),
`PROCESS_COMPLETED` → **«ЗАВЕРШЕНО»** (DEC-019/020, всегда). Изменения локализованы в
`process-model` (разработчик, T-23/T-25); `./mvnw -B verify` падал на 2 интеграционных
тестах тестировщика `TaskEventConsumerIT` (написаны под rev3/rev4).

## Окружение

| Параметр | Значение |
|---|---|
| Platform | linux (git-репозиторий sample-process) |
| Java | 21 (Spring Boot 4.x, `./mvnw` / Maven 3.9.x) |
| Модули | process-gateway, process-ui, process-model, process-engine |
| Конфигурация | root `pom.xml`: surefire (exclude `*IT.java`) + failsafe (include `*IT.java`) — корректны, правка `pom.xml` не потребовалась |

## Запущенные команды

```bash
# 1) Диагностика (до исправления, воспроизведение падений)
./mvnw -B -pl process-model -am verify      # → BUILD FAILURE (2 IT TaskEventConsumerIT)

# 2) Проверка исправления IT в process-model
./mvnw -B -pl process-model -am verify      # → BUILD SUCCESS (54 IT, 0 failures)

# 3) Полная проверка (регресс всех модулей)
./mvnw -B verify                            # → BUILD SUCCESS
```

## Результаты

### 1. Диагностика (до исправления IT) — воспроизведены 2 падения

```
[ERROR] Failures:
[ERROR]   TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState:141->assertHistoryState:464
          expected: "На согласовании"  but was: "НЕ ОПРЕДЕЛЕНО"
[ERROR]   TaskEventConsumerIT.consumerFallsBackToNotDefinitionKeyWhenTaskStatusBlank:186->awaitState:431
          Задача ... не достигла состояния ! sampleTask; фактически: НЕ ОПРЕДЕЛЕНО
[INFO] Tests run: 54, Failures: 2, Errors: 0, Skipped: 0
```

Оба — **прямое следствие** одобренного пользователем изменения маппинга `COMPLETED` по
rev5 (DEC-020) и переноса фолбэка `! <key>` на `STARTED` (DEC-020-a). Это **плановый
хэндофф**, а не дефект кода.

### 2. Исправление IT (rev5) — результат

`TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState` — история теперь
ожидает **«СОЗДАНА» → «На согласовании» (`STARTED`) → «НЕ ОПРЕДЕЛЕНО» (`COMPLETED`) →
«ЗАВЕРШЕНО» (`PROCESS_COMPLETED`)**.
`consumerFallsBackToNotDefinitionKeyWhenTaskStatusBlank` — фолбэк `! <key>` проверяется на
событии **`STARTED`**. Обновлены джавадоки под ревизию 5. Другие IT, main, unit, pom —
**не изменялись**.

### 3. Полная сборка (`./mvnw -B verify`)

Реактор: `process-parent SUCCESS`, `process-ui SUCCESS`, `process-gateway SUCCESS`,
`process-model SUCCESS`, `process-engine SUCCESS` → **BUILD SUCCESS** (~1:30 мин).

#### Интеграционные тесты (failsafe, все модули)

| Модуль / класс | Tests run | Failures | Errors | Skipped |
|---|---|---|---|---|
| process-gateway — `GatewayWebIT` | 2 | 0 | 0 | 0 |
| process-model — `TaskApiIT` | 24 | 0 | 0 | 0 |
| process-model — `TaskListIT` | 13 | 0 | 0 | 0 |
| process-model — `TaskEventConsumerIT` | **8** | 0 | 0 | 0 |
| process-model — `TaskProcessLinkIT` | 8 | 0 | 0 | 0 |
| process-model — `PersistenceIT` | 1 | 0 | 0 | 0 |
| process-engine — `ProcessLifecycleEventsIT` | 1 | 0 | 0 | 0 |
| process-engine — `ProcessStartApiIT` | 3 | 0 | 0 | 0 |
| process-engine — `ProcessStartWithTaskIdIT` | 3 | 0 | 0 | 0 |
| process-engine — `ProcessesApiIT` | 8 | 0 | 0 | 0 |
| **ИТОГО IT** | **71** | **0** | **0** | **0** |

`TaskEventConsumerIT` — 8 тестов, все зелёные (в т.ч. обновлённые под rev5). Регресса
других IT нет. Логи Kafka при завершении embedded-брокера и ожидаемые
`ENGINE-09005`/`ENGINE-09003` (негативные сценарии `garbage.bpmn`, `ProcessesApiIT`) —
не-фатальные предупреждения штатного выключения, на результат не влияют (подтверждены в
round-06/07).

## Матрица покрытия критериев приёмки (AC-01..AC-10)

| AC | Результат | Подтверждение |
|---|---|---|
| AC-01 | ✅ | `TaskApiIT`/`TaskListIT`/`TaskProcessLinkIT` — `launchable` по состоянию и `processInstanceId`; иконка по `launchable` (ревизия/review) |
| AC-02 | ✅ | `ProcessesApiIT` — список определений; модал выбора (ревизия/review) |
| AC-03 | ✅ | `ProcessStartWithTaskIdIT.startWithTaskIdSendsBusinessKeyEqualToTaskIdInAllEvents` — `businessKey == taskId`, `202`, `processInstanceId` |
| AC-04 | ✅ | `TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState` (end-to-end `@EmbeddedKafka`); `ProcessLifecycleEventsIT` — демо само доходит до `PROCESS_COMPLETED` (3 события) |
| AC-05 | ✅ | `TaskApiIT`/`TaskListIT`/`TaskProcessLinkIT` — создание/пагинация/разделы без регресса; инлайн-редактор удалён (ревизия/review) |
| AC-06 | ✅ | `./mvnw -B verify` — **BUILD SUCCESS** (71 IT, 0 failures); `start` без тела → `202` (`ProcessStartWithTaskIdIT.startWithoutBodyReturns202Legacy`) |
| AC-07 | ✅ | `ProcessesApiIT` — start 400/404; ошибки в UI (ревизия/review) |
| AC-08 | ✅ | `TaskProcessLinkIT` — `associateProcess` 200 + поля + `launchable=false`; повторный POST → **409**; `TaskEventConsumerIT.consumerWritesReserveProcessInstanceIdWhenTaskNotAssociated` — `launchable=false` после резервной записи инстанса |
| **AC-09** | ✅ | `TaskEventConsumerIT`: `consumerAppliesProcessEventsUpToCompletedState` (цепочка «На согласовании» → «НЕ ОПРЕДЕЛЕНО» → «ЗАВЕРШЕНО»), `consumerUsesTaskStatusAsStateWhenPresent` (`STARTED`+непустой `taskStatus` → `taskStatus`), `consumerFallsBackToNotDefinitionKeyWhenTaskStatusBlank` (`STARTED`+пустой → `! sampleTask`, DEC-020-a), `consumerUsesCompletedWhenTaskStatusAndKeyBlank` (`PROCESS_COMPLETED` → «ЗАВЕРШЕНО»); `consumerUsesReserveCorrelationByProcessInstanceIdWhenBusinessKeyMissing` (`associateProcess` → без записи «НЕ ОПРЕДЕЛЕНО»; остаётся «СОЗДАНА») |
| AC-10 | ✅ | `TaskProcessLinkIT.taskDtoCarriesNullableProcessFieldsBeforeAndAfter`/`taskListEntriesCarryProcessFields` — `processKey`/`processInstanceId` в контракте (nullable); колонка «-» в UI |

**Покрытие AC: 10/10.** Регресса критериев приёмки по сравнению с round-06/07 нет:
значение `COMPLETED`-состояния обновлено в соответствии с одобренной ревизией 5
(DEC-020), остальные контракты не изменены.

## Что изменено тестировщиком (зона `*IT.java`)

`process-model/src/test/java/net/tyt/process/model/TaskEventConsumerIT.java`:

1. `consumerAppliesProcessEventsUpToCompletedState` — история «СОЗДАНА» → «На согласовании»
   (`STARTED`) → «НЕ ОПРЕДЕЛЕНО» (`COMPLETED`) → «ЗАВЕРШЕНО» (`PROCESS_COMPLETED`) вместо
   трижды «На согласовании» (rev5, DEC-020).
2. `consumerFallsBackToNotDefinitionKeyWhenTaskStatusBlank` — событие `COMPLETED` → **`STARTED`**
   (фолбэк `! <key>` только для `STARTED`, DEC-020-a).
3. Джавадоки класса/методов обновлены под ревизию 5.

Main/unit/pom — **не изменялись**.

## Дефекты

Открытых дефектов (`blocker`/`major`): **нет** — см. `defects.md`.
Оба падения `verify` — плановый хэндофф (устаревший rev3/rev4-контракт IT), устранены
обновлением контракта под rev5. Дефектов кода не выявлено.

## Открытые вопросы

Открытых вопросов: **нет** — см. `questions-to-manager.md`. Q-DEV-02/Q-DEV-03
(разработчик, round-08) подтверждены архитектором как плановый хэндофф/уточнение
тестировщику и закрыты этим раундом. Новых `Q-TEST-*` не возникло.

## Риски

- Не выявлено новых рисков. Изменён только контракт ожидаемых состояний IT под ревизию 5;
  маппинг в коде (`TaskEventService.stateTextFor`) подтверждён архитектором (round-08) и
  покрыт unit-тестами разработчика.
- Известное ограничение (не новое): `processKey` в событии движка отсутствует → резервная
  запись оставляет `processKey=null`; UI показывает только `processInstanceId`.

## Вердикт

**PASS.** Все критерии AC-01..AC-10 (10/10) подтверждены; `./mvnw -B verify` — **BUILD
SUCCESS** (71 IT, 0 failures). IT `TaskEventConsumerIT` обновлены под ревизию 5
(DEC-020/DEC-020-a): цепочка «На согласовании» → «НЕ ОПРЕДЕЛЕНО» → «ЗАВЕРШЕНО», фолбэк
`! <key>` на `STARTED`. Открытых `blocker`/`major` нет.
