# Test Report — round-06 (ревизия 3, DEC-012..DEC-017, ADR-009/010)

- TASK: TASK-008
- Шаг: 03-testing, раунд 06
- Роль: tester
- Дата: 2026-12-06
- Статус: **DONE**
- Вердикт: **PASS**

## Окружение

| Параметр | Значение |
|---|---|
| Platform | linux (git-репозиторий sample-process) |
| Java | 21 (Spring Boot 4.2.0, `mvnw` / Maven 3.9.x) |
| Модули | process-gateway, process-ui, process-model, process-engine |
| Конфигурация | root `pom.xml`: surefire (exclude `*IT.java`) + failsafe (include `*IT.java`) — корректны |
| Профили тестов | IT `@ActiveProfiles("test")` (in-memory H2); `@EmbeddedKafka` для движка/потребителя |

Surefire и failsafe настроены на корневом `pom.xml` (surefire исключает `*IT.java`,
failsafe включает `*IT.java` и исполняет `integration-test` + `verify`). Недоступность
failsafe не обнаружена — правка `pom.xml` не требовалась.

## Запущенные команды

```bash
./mvnw -B verify        # корень: unit + integration (failsafe) всех модулей
```

Результат: **BUILD SUCCESS** (Total time ~02:16 min). Все модули — `SUCCESS`.

## Результаты интеграционных тестов (failsafe)

| Модуль / класс | Tests run | Failures | Errors | Skipped |
|---|---|---|---|---|
| process-gateway — `GatewayWebIT` | 2 | 0 | 0 | 0 |
| process-model — `TaskApiIT` | 24 | 0 | 0 | 0 |
| process-model — `TaskListIT` | 13 | 0 | 0 | 0 |
| process-model — `TaskEventConsumerIT` | **8** | 0 | 0 | 0 |
| process-model — `TaskProcessLinkIT` | 8 | 0 | 0 | 0 |
| process-model — `PersistenceIT` | 1 | 0 | 0 | 0 |
| process-engine — `ProcessLifecycleEventsIT` | **1** | 0 | 0 | 0 |
| process-engine — `ProcessStartApiIT` | 3 | 0 | 0 | 0 |
| process-engine — `ProcessStartWithTaskIdIT` | **3** | 0 | 0 | 0 |
| process-engine — `ProcessesApiIT` | 8 | 0 | 0 | 0 |
| **ИТОГО IT** | **71** | **0** | **0** | **0** |

> `TaskEventConsumerIT` 6→**8** тестов (добавлены 3 теста AC-09: `consumerUsesTaskStatusAsStateWhenPresent`,
> `consumerFallsBackToNotDefinitionKeyWhenTaskStatusBlank`, `consumerUsesCompletedWhenTaskStatusAndKeyBlank`;
> `consumerAppliesProcessEventsUpToCompletedState` переведён на 3-событийную демо-цепочку).
> `ProcessLifecycleEventsIT` и `ProcessStartWithTaskIdIT` — переведены на **3 события** демо.
> Логи Kafka при завершении брокера (`NoSuchFileException` на `__cluster_metadata` snapshot) —
> не-фатальные предупреждения штатного выключения embedded-брокера; на результат кода не влияют.

## Матрица покрытия критериев приёмки

| AC | Результат | Проверка (подтверждение) |
|---|---|---|
| AC-01 | ✅ | `launchable` из контракта process-model; иконка по `launchable` (ревизия design/review); IT: `TaskApiIT`/`TaskListIT`/`TaskProcessLinkIT` (launchable по состоянию и `processInstanceId`) |
| AC-02 | ✅ | `ProcessesApiIT` — список определений; модал выбора (ревизия дизайна) |
| AC-03 | ✅ | `ProcessStartWithTaskIdIT.startWithTaskIdSendsBusinessKeyEqualToTaskIdInAllEvents` — `businessKey == taskId` во всех 3 событиях + 202 + pi |
| AC-04 | ✅ | `TaskEventConsumerIT` (end-to-end `@EmbeddedKafka`, статус из события); `ProcessLifecycleEventsIT` — демо само доходит до `PROCESS_COMPLETED` (3 события) |
| AC-05 | ✅ | `TaskApiIT`/`TaskListIT`/`TaskProcessLinkIT` — создание/пагинация/разделы без регресса; инлайн-редактор удалён (ревизия дизайна/review) |
| AC-06 | ✅ | `./mvnw -B verify` — **BUILD SUCCESS**; IT не регрессируют; `start` без тела → 202 (`ProcessStartWithTaskIdIT.startWithoutBodyReturns202Legacy`, `ProcessesApiIT.startProcessNotRegressed`, `ProcessStartApiIT`) |
| AC-07 | ✅ | `ProcessesApiIT` — start 400/404; ошибки в UI (ревизия дизайна/review) |
| AC-08 | ✅ | `TaskProcessLinkIT` — `associateProcess` 200 + поля + `launchable=false`, повторный POST → **409**; `TaskEventConsumerIT.consumerWritesReserveProcessInstanceIdWhenTaskNotAssociated` — `launchable=false` после резервной записи инстанса |
| AC-09 | ✅ | `TaskEventConsumerIT.consumerUsesTaskStatusAsStateWhenPresent` / `consumerFallsBackToNotDefinitionKeyWhenTaskStatusBlank` / `consumerUsesCompletedWhenTaskStatusAndKeyBlank`; **нет** «НЕ ОПРЕДЕЛЕНО»; `TaskProcessLinkIT` — после привязки состояние остаётся «СОЗДАНА» (без записи состояния) |
| AC-10 | ✅ | `TaskProcessLinkIT.taskDtoCarriesNullableProcessFieldsBeforeAndAfter` / `taskListEntriesCarryProcessFields` — `processKey`/`processInstanceId` в контракте (nullable), заполнены после привязки; «-» в UI |

**Покрытие: AC-01..AC-10 = 10/10.**

## Обновление IT под ревизию 3 (что изменено тестировщиком)

1. **process-engine `ProcessLifecycleEventsIT`** — цепочка **5→3** события
   (`STARTED → COMPLETED → PROCESS_COMPLETED`); удалено ручное завершение user-task;
   добавлена явная проверка **отсутствия активного user-task** (демо полностью
   автоматический — DEC-016); для каждого события проверен **`data.taskStatus` == «На
   согласовании»** (DEC-013). Удалены методы `assertTaskCreatedEvent`/`assertTaskCompletedEvent`.
2. **process-engine `ProcessStartWithTaskIdIT`** — цепочка **5→3** события; удалено
   завершение user-task; проверка отсутствия активного user-task; `data.taskStatus` ==
   «На согласовании»; `businessKey == taskId` во всех событиях; `PROCESS_COMPLETED` несёт
   `businessKey`. `startWithoutBodyReturns202Legacy`/`startWithInvalidTaskIdBodyReturns400`
   — без изменений (обратная совместимость).
3. **process-model `TaskEventConsumerIT`** — **источник состояния** переведён на
   `data.taskStatus` (7-арг. `TaskEventPayload`): демо-цепочка `STARTED → COMPLETED →
   PROCESS_COMPLETED` даёт состояние «На согласовании» (6→4 записи истории); резервная
   корреляция после `associateProcess` — состояние **«СОЗДАНА»** (без «НЕ ОПРЕДЕЛЕНО»);
   добавлены 3 теста **AC-09** (taskStatus / fallback `! <key>` / «ЗАВЕРШЕНО» при пустых
   обоих). Дедупликация/корреляция/резервная запись инстанса — сохранены и перепроверены.
4. **process-model `TaskProcessLinkIT`** — `associateProcess` **не создаёт** запись
   состояния: состояние после привязки = «СОЗДАНА» (seq=1), история = 1 запись
   (вместо «НЕ ОПРЕДЕЛЕНО», seq=2). 409/404/валидация/AC-10 — без изменений.

## Регресс — проверка

- **Запуск с taskId** — `ProcessStartWithTaskIdIT` (businessKey == id, 202) — ✅, без регресса.
- **Дедупликация** — `TaskEventConsumerIT.consumerDeduplicatesByIdempotentEventId` — ✅.
- **launchable / защита от повторного запуска** — `TaskProcessLinkIT` (409, `launchable=false`),
  `TaskEventConsumerIT` (резервная запись инстанса → `launchable=false`) — ✅.
- **Колонка «процесс» (AC-10)** — `TaskProcessLinkIT` DTO-контракт — ✅.
- **Обратная совместимость `start`/списка/деплоя** — `ProcessStartApiIT`, `ProcessesApiIT` — ✅.

## Дефекты

Открытых дефектов (`blocker`/`major`): **нет** — см. `defects.md`.

## Открытые вопросы

Открытых вопросов: **нет** (Q-TEST-02/03 из round-05 закрыты: Q-TEST-02 → DEC-016 (авто-прогресс
демо); Q-TEST-03 → ревизия 3 реализована в `02-development/round-06`, подтверждена
`architect`/round-06 и этим раундом). См. `questions-to-manager.md`.

## Вердикт

**PASS.** Все критерии AC-01..AC-10 (10/10) подтверждены интеграционными тестами и
проектной документацией; `./mvnw -B verify` — **BUILD SUCCESS** (71 IT, 0 failures).
Открытых `blocker`/`major` нет. Минорные наблюдения (устаревший javadoc в `TaskController`/
`TaskProcessLink`, мёртвое поле `taskProperties` в `TaskEventService`, неточные имена тестов
в `changes.md`, самореферентный `SetTaskStatusDelegateTest`) — зафиксированы архитектором
(round-06, §3.4) как косметика, не влияют на гарантии и не блокируют PASS.
