# Test report: TASK-010 — TESTING, round-01

- Задача: **TASK-010**
- Шаг: 03-testing, round-01
- Роль: tester
- Дата: 2026-12-06
- Вердикт: **PASS**

## Окружение

- Java 21 (проектный `java.version`), Maven Wrapper (`./mvnw`), Spring Boot 4.2.0, Camunda 7 (standalone-ядро).
- ОС: Linux.
- Итстовые фреймворки: JUnit 5, AssertJ, Spring Boot Test, `@EmbeddedKafka`, embedded Kafka (Kafka 4.1.2), H2 (in-memory / file).
- Инфраструктура: встроенный Kafka-брокер (Testcontainers не требуется — дизайн использует `@EmbeddedKafka`), H2 в памяти.

## Прогнанные команды

```bash
./mvnw -B verify
```

- Результат: **BUILD SUCCESS** (Reactor: `process-parent` SUCCESS, `process-ui` SUCCESS,
  `process-gateway` SUCCESS, `process-model` SUCCESS, `process-engine` SUCCESS).

Дополнительно (целевая проверка затронутых модулей):

```bash
./mvnw -B -pl process-engine,process-model -am verify
```

- Результат: **BUILD SUCCESS** (process-parent, process-model, process-engine SUCCESS).

## Сводка тестов (суммарно unit + IT по модулям, из surefire/failsafe-отчётов)

| Модуль | Unit (surefire) | IT (failsafe) | Fail | Err | Skip |
|---|---|---|---|---|---|
| process-engine | 70 | 28 | 0 | 0 | 0 |
| process-model | 81 | 58 | 0 | 0 | 0 |
| process-gateway | 1 | 2 | 0 | 0 | 0 |

Полная сборка (`./mvnw -B verify`) — без ошибок и без падений; это закрывает AC-01,
AC-02, AC-03, AC-04, AC-05 и NFR-01.

## Реализованные тесты (зона тестировщика — T-07, T-08)

### T-07 — process-engine IT (`taskName` в CloudEvent `data`)

- Новый файл: `process-engine/src/test/java/net/tyt/process/engine/it/TaskNameInCloudEventIT.java`
- Ресурс: `process-engine/src/test/resources/it/task-user-process.bpmn` (userTask-процесс для task-уровня).
- `TaskNameInCloudEventIT`: **2 теста, 0 Fail, 0 Err**.
  - `nodeLevelEventsCarryTaskNameAndProcessCompletedIsNull` — PASS:
    node-level `STARTED`/`COMPLETED` несут `data.taskName == "Sample auto task (demo)"`,
    `PROCESS_COMPLETED` — `taskName == null`.
  - `taskLevelEventsHaveNullTaskName` — PASS:
    `TASK_CREATED`/`TASK_COMPLETED` несут `data.taskName == null`.

### T-08 — process-model IT (сквозное применение имени шага)

- `process-model/src/test/java/net/tyt/process/model/TaskEventConsumerIT.java` (дополнен 4 тестами) — итого **12 тестов, 0 Fail, 0 Err**.
  - `consumerUsesTaskNameAsStateForNodeLevelStarted` — **AC-03**: `STARTED` + `taskName` → `state == "Sample auto task (demo)"`.
  - `consumerIgnoresTaskNameForNodeLevelCompleted` — **DEC-006/вариант B**: `COMPLETED` + `taskName` → «НЕ ОПРЕДЕЛЕНО».
  - `consumerFallsBackToTaskStatusWhenTaskNameBlank` — STARTED + blank `taskName` → `taskStatus`.
  - `consumerOldEventWithoutTaskNameFallsBackToTaskStatus` — **AC-05**: старое событие (7-арг) без `taskName` → `taskStatus`.

## Матрица покрытия критериев приёмки

| Критерий | Подтверждён | Как |
|---|---|---|
| AC-01 | ✅ | Поле `taskName` + заполнение/fallback — unit (dev, не регресс), см. review.md |
| AC-02 | ✅ | T-07 IT (`TaskNameInCloudEventIT`): node → имя, `TASK_*`/`PROCESS_COMPLETED` → null |
| AC-03 | ✅ | T-08 IT (`consumerUsesTaskNameAsStateForNodeLevelStarted`): `state == taskName` |
| AC-04 | ✅ | `./mvnw -B verify` → BUILD SUCCESS, без регресса |
| AC-05 | ✅ | T-08 IT (COMPLETED → «НЕ ОПРЕДЕЛЕНО», blank/старое событие → fallback); обратная совместимость контракта Kafka |

## Сверка с декомпозицией задач

| Задача | Статус |
|---|---|
| T-07 [eng] IT `taskName` в `data` (node-level, `TASK_*`, `PROCESS_COMPLETED`) | ✅ реализован и зелёный (2 теста) |
| T-08 [mdl] IT сквозного применения имени шага (вариант B DEC-006, AC-03/AC-05) | ✅ реализован и зелёный (4 новых теста) |

## Зоны NFR-05

Изменения, внесённые **в данном раунде тестирования**, ограничены зоной тестировщика:

- `process-engine/src/test/java/net/tyt/process/engine/it/TaskNameInCloudEventIT.java` (новый)
- `process-engine/src/test/resources/it/task-user-process.bpmn` (новый ресурс)
- `process-model/src/test/java/net/tyt/process/model/TaskEventConsumerIT.java` (дополнен)
- `artifacts/TASK-010/03-testing/round-01/**` (настоящий отчёт)

`src/main/**`, `pom.xml`, `process-gateway/**`, `process-ui/**` в данном раунде **не изменялись** (NFR-05 соблюдён).

> Примечание: в рабочем дереве присутствуют незакоммиченные изменения из предыдущих
> раундов (DEV round-01, TASK-009 frontend и др.) — они не относятся к зоне
> тестирования TASK-010 и не созданы данным раундом. Зоны NFR-05 для теста соблюдены.

## Риски / ограничения

1. **Имя для node-level `COMPLETED` в `state` не отображается** (вариант B, DEC-006) — имя в событии есть, но в `state` не подставляется. Осознанный компромисс, не дефект.
2. **Ограничение длины `state` (100 симв.)** — защитная обрезка `taskName` (unit-тест dev). Риск задокументирован в design.md §11.4.
3. Надёжность `getCurrentActivityName()` на node-end — для `COMPLETED` имя в `state` не используется, поэтому риска для контракта нет.
4. Десериализация старого события без `taskName` → `null` → fallback (подтверждено IT).

## Дефекты

Открытых дефектов нет (см. `defects.md`).

## Вердикт

Все `AC-01..05` подтверждены тестами; открытых `blocker`/`major` нет. Полная сборка
`./mvnw -B verify` — BUILD SUCCESS. **Вердикт: PASS.**
