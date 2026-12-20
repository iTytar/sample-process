# Test report: TASK-010, TESTING, раунд-06 (удаление `taskStatus`, T-26)

- Роль: tester
- Дата: 2026-12-06
- Команда: `./mvnw -B verify` (из корня репозитория)
- Окружение: локальная Linux-среда, Java 21, Maven Wrapper; embedded Kafka
  (`@EmbeddedKafka`, встроенный брокер `task-events`) + in-memory H2 / файловый H2
  (`@TempDir`) — внешних сервисов/контейнеров не требуется.
- Результат: **BUILD SUCCESS**.

## Результат сборки (полный `./mvnw -B verify`)

Резолвер реактора (`process-parent` → `process-ui` → `process-gateway` → `process-model`
→ `process-engine`) — **BUILD SUCCESS** (Total time ~2:53).

| Модуль | Surefire (unit) | Failsafe (`*IT`) |
|---|---|---|
| process-model | 80, 0 fail/err/skip | 60, 0 fail/err/skip |
| process-engine | 95, 0 fail/err/skip | 31, 0 fail/err/skip |
| process-gateway | 1, 0 fail/err/skip | 2, 0 fail/err/skip |

> IT-числа по модулям: process-engine 31, process-model 60, process-gateway 2.
> `testCompile` по `process-model` больше **не падает** — блокер (удалённый 8-арг
> конструктор) снят.

### Отдельно подтверждённые IT (изменённые в раунде-06)

| IT-класс | Тестов | Fail/Err | Комментарий |
|---|---|---|---|
| `process-model/.../TaskEventConsumerIT` | 14 | 0/0 | включает новый read-compat тест |
| `process-engine/.../ProcessLifecycleEventsIT` | 1 | 0/0 | 3 события демо, `taskStatus` отсутствует |
| `process-engine/.../ProcessStartWithTaskIdIT` | 3 | 0/0 | businessKey == taskId, `taskStatus` отсутствует |
| `process-engine/.../TaskNameInCloudEventIT` | 2 | 0/0 | node-level `taskName`, `PROCESS_COMPLETED`/`TASK_*` == null |
| `process-engine/.../GlobalNodeEventPublishingIT` | 2 | 0/0 | `sampleTask` ровно один раз; `taskStatus` отсутствует |

## Матрица покрытия критериев

| AC / решение | Статус | Как подтверждено |
|---|---|---|
| AC-01 | ✅ PASS | `TaskNameInCloudEventIT`, `ProcessLifecycleEventsIT` — `data.taskName` на node-уровне == имя узла |
| AC-02 | ✅ PASS | `TaskNameInCloudEventIT`, `GlobalNodeEventPublishingIT`, `ProcessLifecycleEventsIT` — `PROCESS_COMPLETED`/`TASK_*` → `taskName == null` |
| AC-03 | ✅ PASS | `TaskEventConsumerIT.consumerUsesTaskNameAsStateForNodeLevelStarted`, `consumerAppliesProcessEventsUpToCompletedState` |
| AC-04 / NFR-01 | ✅ PASS | `./mvnw -B verify` → BUILD SUCCESS |
| AC-05 (обрат. совместимость) | ✅ PASS | `TaskEventConsumerIT.consumerOldEventWithoutTaskNameFallsBackToDefinitionKey`, `consumerReadCompatibleWithLegacyTaskStatusField` |
| DEC-015 (удаление `taskStatus`) | ✅ PASS | IT движка: `data.has("taskStatus") == false`; демо-цепочка 3 события; grep: `SetTaskStatusDelegate`/`setTaskStatus` удалены |
| DEC-016 (read-compat, внешних нет) | ✅ PASS | `consumerReadCompatibleWithLegacyTaskStatusField` — старое событие с `taskStatus` читается |
| ADR-014 формула состояния | ✅ PASS | `TaskEventConsumerIT` (5 профильных тестов) |
| NFR-05 (зоны записи) | ✅ PASS | `git diff --name-only` — изменения раунда-06 только в `*IT.java` + `artifacts/03-testing/round-06`; `process-gateway`, `process-ui`, `pom.xml` — не тронуты |

## Read-compat (старое событие с `data.taskStatus`)

Подтверждена тестом `TaskEventConsumerIT.consumerReadCompatibleWithLegacyTaskStatusField`:
сырое structured-CloudEvents с дополнительным (лишним) полем `data.taskStatus`
десериализуется корректно — Jackson игнорирует неизвестный ключ, событие применяется,
`:state` определяется `taskName`/fallback, а не `taskStatus`. Т.е. удаление поля из
рекорда `TaskEventPayload` **не ломает чтение старых событий**.

## Зоны записи (NFR-05)

Изменения раунда-06 (в рамках T-26):
- `process-engine/src/test/java/net/tyt/process/engine/it/ProcessLifecycleEventsIT.java`
- `process-engine/src/test/java/net/tyt/process/engine/it/ProcessStartWithTaskIdIT.java`
- `process-engine/src/test/java/net/tyt/process/engine/it/TaskNameInCloudEventIT.java`
- `process-engine/src/test/java/net/tyt/process/engine/it/GlobalNodeEventPublishingIT.java`
- `process-model/src/test/java/net/tyt/process/model/TaskEventConsumerIT.java`
- `artifacts/TASK-010/03-testing/round-06/**`

`process-gateway`, `process-ui`, `pom.xml`, `src/main/**`, unit-тесты разработчика
(`*Test.java`) — **не изменены** тестировщиком.

> Примечание: `git diff` показывает изменения `process-ui/**` и ряда `src/main/**`,
> но это накопленные изменения **предыдущих раундов** (рабочее дерево не коммищено
> между раундами); в раунде-06 они не модифицировались (см. `02-development/round-06/
> changes.md` — зоны разработчика T-17..T-25).

## Вердикт

**PASS.**

Все `AC-...` подтверждены; открытых дефектов `blocker`/`major` нет; `minor` — нет.
Межролевой блокер (testCompile по `process-model`) **снят** (T-26).
