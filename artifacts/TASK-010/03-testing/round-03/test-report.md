# Test report: TASK-010 — TESTING, round-03

- Задача: **TASK-010**
- Шаг: 03-testing, **round-03** (интеграционное тестирование глобальной публикации
  node-level событий — developer round-03, DEC-009/010/011, ADR-013)
- Роль: tester
- Дата: 2026-12-06
- Вердикт: **PASS**

## Окружение

- Java 21+ (сборка на Java 25.0.3, проектный `java.version` — 21), Maven Wrapper
  (`./mvnw`), Spring Boot 4.0.4 / Spring 7.0.6, Camunda 7 (standalone-ядро).
- ОС: Linux.
- Тестовые фреймворки: JUnit 5, AssertJ, Spring Boot Test, `@EmbeddedKafka`
  (Kafka 4.1.2), H2 (in-memory / file).
- Инфраструктура: встроенный Kafka-брокер (`@EmbeddedKafka`), H2 в памяти.
  Testcontainers не требуется (дизайн использует `@EmbeddedKafka`).

## Прогнанные команды

```bash
./mvnw -B verify
```

- Результат: **BUILD SUCCESS** (Reactor: `process-parent`, `process-ui`,
  `process-gateway`, `process-model`, `process-engine` — все SUCCESS).

Дополнительно (целевая проверка T-16 в процессе отладки):

```bash
./mvnw -B -pl process-engine verify -Dit.test='GlobalNodeEventPublishingIT' -Dfailsafe.failIfNoSpecifiedTests=false
```

- Результат: **BUILD SUCCESS** (GlobalNodeEventPublishingIT: 2 теста, 0 Fail, 0 Err).

## Сводка тестов (unit + IT по модулям, из surefire/failsafe-отчётов)

| Модуль | Unit (surefire) | IT (failsafe) | Fail | Err | Skip |
|---|---|---|---|---|---|
| process-engine | 90 | 30 | 0 | 0 | 0 |
| process-model | 81 | 58 | 0 | 0 | 0 |
| process-gateway | 1 | 2 | 0 | 0 | 0 |

> process-ui — фронтенд-модуль (сборка npm); в Reactor SUCCESS, JUnit-тестов не имеет.

Полная сборка `./mvnw -B verify` — без ошибок и без падений; закрывает **AC-01..AC-05**
и **NFR-01**.

## Подтверждение T-16 — глобальная публикация node-level событий

Новый IT `GlobalNodeEventPublishingIT` (process-engine, **2 теста, 0 Fail/Err**) +
ресурс `it/global-node-events-process.bpmn`:

- **Все task-узлы публикуют.** Процесс `itGlobalNodeEventsProcess`
  (`serviceTask autoStepA`, `userTask userStep3`, `serviceTask autoStepB` — ни один
  не имеет ручного node-listener'а): для каждого узла приходит **ровно один**
  `STARTED` и **ровно один** `COMPLETED`. Глобальный parse-listener (ADR-013)
  автопроставил node-listener на все узлы. ✅
- **userTask с `name` → `data.taskName == name`, `taskDefinitionKey` заполнен.**
  `userStep3` ("Шаг 3"): `STARTED.data.taskName == "Шаг 3"`,
  `taskDefinitionKey == "userStep3"`; `COMPLETED` — аналогично. ✅
- **serviceTask без ручного listener → событие всё равно приходит.**
  `autoStepA` ("Auto step A") и `autoStepB` ("Auto step B") публикуют
  `STARTED`/`COMPLETED` с `taskName == name узла` — глобальный parse-listener,
  ручного `camunda:executionListener` нет. ✅
- **Нет двойной публикации на `sampleTask`.** Для демо `sampleProcess`:
  `sampleTask` публикует `STARTED` и `COMPLETED` **ровно по одному разу** (после
  вычистки ручных node-listener'ов — T-15). Также `setTaskStatus` — ровно по одному.
  ✅
- **Сквозное применение в process-model (вариант B, DEC-006):**
  `TaskEventConsumerIT` (process-model, **12 тестов, 0 Fail/Err**):
  - `STARTED` + `taskName` → `TaskState.state == taskName` (AC-03);
  - `COMPLETED` + `taskName` → «НЕ ОПРЕДЕЛЕНО» (DEC-006/вариант B, AC-05);
  - `PROCESS_COMPLETED` → «ЗАВЕРШЕНО»;
  - старое событие без `taskName` → `taskStatus` (обратная совместимость, AC-05). ✅

## Замечание о демо-контракте (3 → 5 событий) — корректировка тестов, не дефект

Глобальная публикация (DEC-010/DEC-011) изменяет демо-контракт: `setTaskStatus`
(тоже `serviceTask`) теперь публикует node-события, поэтому демо `sampleProcess`
эмитит **5** событий вместо прежних **3**. Это ожидаемое поведение по дизайну
(design.md §3.7 прямо фиксирует «node-события теперь публикуются и для
`setTaskStatus`... которые раньше их не генерировали») и согласовано решением
DEC-013 (architecture approval). Три ранее написанных IT фиксировали старое число 3
и в рабочем дереве давали **регресс сборки**; в этом раунде они **обновлены
тестировщиком** под новый корректный контракт (в зоне `*IT.java`):

- `ProcessLifecycleEventsIT` → 5 событий;
- `ProcessStartWithTaskIdIT` → 5 событий;
- `TaskNameInCloudEventIT#nodeLevelEventsCarryTaskNameAndProcessCompletedIsNull` → 5 событий.

Также учтено: `STARTED(setTaskStatus)` несёт `taskStatus == null` (переменная
задаётся делегатом уже после входа узла) — это корректный след глобальной
публикации, отражён в assertions.

## Матрица покрытия критериев приёмки

| Критерий | Подтверждён | Как |
|---|---|---|
| AC-01 | ✅ | unit (dev, не-регресс); заполнение/fallback `taskName` |
| AC-02 | ✅ | `TaskNameInCloudEventIT` (T-07) + `GlobalNodeEventPublishingIT` (T-16): node → `taskName == имя узла`, `TASK_*`/`PROCESS_COMPLETED` → null |
| AC-03 | ✅ | `TaskEventConsumerIT#consumerUsesTaskNameAsStateForNodeLevelStarted` (T-08): `state == taskName` |
| AC-04 | ✅ | `./mvnw -B verify` → BUILD SUCCESS, без регресса |
| AC-05 | ✅ | `TaskEventConsumerIT` (COMPLETED → «НЕ ОПРЕДЕЛЕНО», blank/старое событие → fallback); обратная совместимость контракта Kafka |
| **DEC-010/DEC-011** (глобальная публикация всех task-узлов) | ✅ | `GlobalNodeEventPublishingIT` (T-16): все узлы публикуют, `userTask taskName`, нет двойной публикации `sampleTask` |

## Сверка с декомпозицией задач

| Задача | Статус |
|---|---|
| T-16 [eng] IT глобальной публикации для моделлер-добавленных узлов | ✅ реализован и зелёный (2 теста: все узлы + отсутствие дублей на `sampleTask`) |
| T-07 [eng] IT `taskName` в `data` | ✅ подтверждён (обновлён под 5-событийный контракт) |
| T-08 [mdl] IT сквозного применения имени шага (вариант B) | ✅ подтверждён (12 тестов, 0 Fail/Err) |
| T-15 (BPMN без ручных node-listener'ов, нет дублей) | ✅ подтверждён на IT-уровне (`sampleTask` ровно один раз) |

## Зоны NFR-05

Изменения, внесённые в **данном раунде тестирования**, ограничены зоной
тестировщика (`*IT.java` + `src/test/resources/it/**` + `artifacts/TASK-010/**`):

- `process-engine/src/test/java/net/tyt/process/engine/it/GlobalNodeEventPublishingIT.java` (новый)
- `process-engine/src/test/resources/it/global-node-events-process.bpmn` (новый ресурс)
- `process-engine/src/test/java/net/tyt/process/engine/it/ProcessLifecycleEventsIT.java` (обновлён)
- `process-engine/src/test/java/net/tyt/process/engine/it/ProcessStartWithTaskIdIT.java` (обновлён)
- `process-engine/src/test/java/net/tyt/process/engine/it/TaskNameInCloudEventIT.java` (обновлён)
- `artifacts/TASK-010/03-testing/round-03/**` (настоящий отчёт)

`src/main/**`, `pom.xml`, `process-gateway/**`, `process-ui/**` **не изменялись**
в раунде (NFR-05 соблюдён).

> Примечание: в рабочем дереве присутствуют незакоммиченные изменения из
> предыдущих раундов/других задач (TASK-009 frontend в `process-ui/**`, `.opencode`
> скиллы, devops) — они **не относятся** к TASK-010 и не созданы данным раундом
> тестирования. `git diff` показывает `process-ui/**` только из-за этих внешних
> правок; собственно изменения TASK-010 (main + test + bpmn) — только в
> `process-engine/**` и `process-model/**`.

## Риски / ограничения

1. **Нет двойной публикации на `sampleTask` подтверждено IT** (ровно 1 STARTED +
   1 COMPLETED). Также подтверждено для `setTaskStatus`.
2. **Имя шага для node-level `COMPLETED` в `state` не отображается** (вариант B,
   DEC-006) — имя в событии есть, в `state` не подставляется; осознанный компромисс,
   не дефект.
3. **`setTaskStatus` теперь публикует node-события с `taskName="Set task status
   (demo)"`** — глобальная публикация (DEC-010). Это осознанное поведение; для
   процесса, связанного с задачей, состояние по `STARTED(setTaskStatus)` будет
   именем узла. Отражено в дизайне (§3.7).
4. **`STARTED(setTaskStatus)` несёт `taskStatus == null`** (переменная задаётся
   делегатом после входа узла) — корректный след глобальной публикации; учтено в
   тестах.
5. Ограничение длины `state` (100 симв.) — имя узла под обрезку (unit-тест dev);
   риск задокументирован в design.md §11.4.

## Дефекты

Открытых дефектов нет (см. `defects.md`). Демо-контракт 3→5 и старые IT —
корректировка тестов, не дефект продукта.

## Вердикт

Все `AC-01..05` подтверждены тестами; `DEC-010/DEC-011` (глобальная публикация всех
task-узлов, `userTask taskName`, отсутствие двойной публикации `sampleTask`);
открытых `blocker`/`major` нет. Полная сборка `./mvnw -B verify` — **BUILD SUCCESS**.
**Вердикт: PASS.**
