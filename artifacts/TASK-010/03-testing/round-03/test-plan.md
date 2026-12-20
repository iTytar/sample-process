# Test plan: TASK-010 — TESTING, round-03

- Задача: **TASK-010** (имя шага в событии движка node-level как значение состояния)
- Шаг: 03-testing, **round-03**
- Роль: tester
- Основание: `00-intake/requirements.md` (AC-01..05, NFR-01..05),
  `00-intake/decisions.md` (DEC-009/DEC-010/DEC-011/DEC-013),
  `01-architecture/design.md` (§3.7), `01-architecture/adr/ADR-013`,
  `01-architecture/tasks.md` (T-16), `01-architecture/review.md` (round-03 — APPROVED),
  `02-development/round-03/{changes.md, self-check.md, step.json}`.
- Область раунда: **интеграционное тестирование глобальной публикации node-level
  событий** (DEC-009/DEC-010, ADR-013) — T-16, плюс сквозной контроль не-регресса
  (T-07/T-08), полная сборка (AC-04/NFR-01) и NFR-05.

## Контекст

Реализация round-03 (T-13/T-14/T-15) вводит глобальную автопростановку node-level
`STARTED`/`COMPLETED` на все task-семантические activity-узлы через
`GlobalActivityNodeEventPublishingBpmnParseListener` (ADR-013). Это меняет демо-контракт:
**раньше** демо `sampleProcess` публиковал **3** события (только `sampleTask` node +
`PROCESS_COMPLETED`); **теперь** публикует **5** событий (node события добавляются и
для `setTaskStatus` — тоже `serviceTask`). Ожидаемое поведение соответствует
DEC-010/DEC-011 (публикуются все task-узлы).

## Матрица покрытия `AC-... → тест → тип → что проверяем`

| Критерий | Тест | Тип | Что проверяем |
|---|---|---|---|
| AC-01 (`TaskEventPayload` + имя/fallback) | `TaskEventPublishingListenerTest` (unit, dev) | unit | Поле `taskName`; заполнение `name` узла; fallback `taskDefinitionKey` (не-регресс) |
| **AC-02** (node-level имя / `TASK_*`,`PROCESS_COMPLETED` → `null`) | `TaskNameInCloudEventIT` (T-07), `GlobalNodeEventPublishingIT` (T-16) | integration | В CloudEvent `data`: node-level `STARTED`/`COMPLETED` всех узлов → `taskName == имя узла`; `TASK_*`/`PROCESS_COMPLETED` → `taskName == null` |
| **AC-03** (имя шага как `state`) | `TaskEventConsumerIT#consumerUsesTaskNameAsStateForNodeLevelStarted` (T-08) | integration | node-level `STARTED` с `taskName` → `TaskState.state == taskName` (вариант B, DEC-006) |
| **AC-04** (`./mvnw -B verify` BUILD SUCCESS) | `./mvnw -B verify` | build | Полная сборка всех модулей (unit+IT) зелёная, без регресса |
| **AC-05** (обратная совместимость, Kafka) | `TaskEventConsumerIT#consumerIgnoresTaskNameForNodeLevelCompleted`, `...#consumerFallsBackToTaskStatusWhenTaskNameBlank`, `...#consumerOldEventWithoutTaskNameFallsBackToTaskStatus` | integration | `COMPLETED` с `taskName` → «НЕ ОПРЕДЕЛЕНО» (DEC-006/вариант B); blank → `taskStatus`; старое событие → fallback. Контракт не сломан |
| **DEC-010/DEC-011** (глобальная публикация для всех task-узлов) | `GlobalNodeEventPublishingIT` (T-16) | integration | Для **всех** task-узлов произвольного BPMN (userTask/serviceTask без ручного node-listener) публикуются `STARTED`/`COMPLETED`; `userTask` `taskName == name`; `serviceTask` без ручного listener — событие приходит; **нет двойной публикации** на `sampleTask` |

## Сценарии (покрываю минимум по правилу пирамиды)

### T-16 — глобальная публикация для моделлер-добавленных узлов (process-engine)

Новый ресурс `it/global-node-events-process.bpmn` (процесс `itGlobalNodeEventsProcess`):
`start → serviceTask autoStepA → userTask userStep3 («Шаг 3») → serviceTask autoStepB → end`.
Ни на одном узле нет ручного node-listener'а; userTask имеет только task-level
`taskListener` (TASK_CREATED/TASK_COMPLETED); на `<process>` — процесс-уровневый
`processCompletionListener`.

- `publishesNodeEventsForAllModelerAddedTaskNodes`:
  - старт → завершение userTask через `TaskService` → сбор всех событий процесса;
  - для `autoStepA`/`userStep3`/`autoStepB` — **ровно один** `STARTED` и **ровно один**
    `COMPLETED` (глобальная публикация, без пропуска и без дублей);
  - `userTask` (`userStep3`): `data.taskName == "Шаг 3"`, `data.taskDefinitionKey == "userStep3"`;
  - `serviceTask` без ручного listener (`autoStepA`/`autoStepB`): событие приходит
    (глобальный parse-listener), `taskName == имя узла`;
  - ровно один `PROCESS_COMPLETED` (taskName=null); `TASK_CREATED`/`TASK_COMPLETED`
    (taskName=null) — по одному.
- `sampleTaskPublishesNodeEventsExactlyOnce`:
  - старт демо `sampleProcess` → 5 событий;
  - `sampleTask`: **ровно один** `STARTED` и один `COMPLETED` (T-15: ручные
    node-listener'ы вычищены, дублей нет); `setTaskStatus` — тоже ровно по одному.

### Не-регресс (T-07/T-08) — корректировка под новый демо-контракт

Глобальная публикация изменяет демо-контракт с 3 на 5 событий. Три ранее
написанных IT зафиксировали старое число (3) — обновлены тестировщиком в этом раунде:

- `ProcessLifecycleEventsIT` → ожидается 5 событий; node-события для
  `setTaskStatus` и `sampleTask`; `STARTED(setTaskStatus)` имеет `taskStatus == null`
  (переменная задаётся делегатом после входа узла).
- `ProcessStartWithTaskIdIT` → ожидается 5 событий; `businessKey == taskId` во всех;
  `taskStatus == "На согласовании"` кроме `STARTED(setTaskStatus)` (null).
- `TaskNameInCloudEventIT#nodeLevelEventsCarryTaskNameAndProcessCompletedIsNull` →
  ожидается 5 событий; `taskName` для `setTaskStatus` и `sampleTask`; `PROCESS_COMPLETED`
  → null.

### Сквозное применение в process-model (T-08, вариант B DEC-006)

- `consumerUsesTaskNameAsStateForNodeLevelStarted` (AC-03): `STARTED` + `taskName` →
  `state == taskName`.
- `consumerIgnoresTaskNameForNodeLevelCompleted`: `COMPLETED` + `taskName` →
  «НЕ ОПРЕДЕЛЕНО».
- `consumerAppliesProcessEventsUpToCompletedState`: (демо-цепочка) —
  `PROCESS_COMPLETED` → «ЗАВЕРШЕНО».
- `consumerOldEventWithoutTaskNameFallsBackToTaskStatus` (AC-05): старое событие →
  `taskStatus`.

## Граничные случаи и безопасность

- Имя узла: `userTask`/`serviceTask` с `name` → `taskName == name` (T-16).
- Отсутствие двойной публикации: на каждом узле ровно один `STARTED`/`COMPLETED`
  (T-16, `assertExactlyOneNodeEvent`).
- Обратная совместимость: старое событие без `taskName` → `null` → fallback (AC-05).
- Транзакционность/дедупликация: покрыта существующим `TaskEventConsumerIT`, не
  регрессирована.
- Безопасность/доступ, коды ответов: не затронуты (TASK-010 не меняет REST/авторизацию).

## Команды

```bash
./mvnw -B verify                       # полная сборка: unit (surefire) + IT (failsafe)
# целевая проверка:
./mvnw -B -pl process-engine verify -Dit.test='GlobalNodeEventPublishingIT' -Dfailsafe.failIfNoSpecifiedTests=false
```

## Вне проверки (не регрессировано в TASK-010)

- UI (`process-ui/**`), `process-gateway`, `pom.xml` — не изменялись.
- REST-контракты TASK-009 — не изменялись (покрыты существующими IT).
