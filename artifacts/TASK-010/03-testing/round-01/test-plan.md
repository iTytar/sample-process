# Test plan: TASK-010 — TESTING, round-01

- Задача: **TASK-010** (имя шага в событии движка node-level как значение состояния)
- Шаг: 03-testing, round-01
- Роль: tester
- Основание: `00-intake/requirements.md` (AC-01..05, FR-01..05, NFR-01..05),
  `00-intake/decisions.md` (DEC-001..007), `01-architecture/design.md` (§3.2–§3.5),
  `01-architecture/tasks.md` (T-07/T-08), `01-architecture/review.md` (APPROVED),
  `02-development/round-01/{changes.md, self-check.md, step.json}`.

## Матрица покрытия `AC-... → тест → тип → что проверяем`

| Критерий | Тест | Тип | Что проверяем |
|---|---|---|---|
| AC-01 (`TaskEventPayload` + имя/fallback) | `TaskEventPublishingListenerTest` (unit, dev), `TaskEventPayloadTest` (unit, dev) | unit | Поле `taskName`; заполнение `name` узла; при пустом/`null` — fallback `taskDefinitionKey` |
| **AC-02** (node-level имя / `TASK_*`,`PROCESS_COMPLETED` → `null`) | `TaskNameInCloudEventIT` (T-07, tester) | integration | В CloudEvent `data`: node-level `STARTED`/`COMPLETED` → `taskName == "Sample auto task (demo)"`; `PROCESS_COMPLETED` и `TASK_CREATED`/`TASK_COMPLETED` → `taskName == null` |
| **AC-03** (имя шага как `state`) | `TaskEventConsumerIT#consumerUsesTaskNameAsStateForNodeLevelStarted` (T-08, tester) | integration | node-level `STARTED` с `taskName` → `TaskState.state == taskName` |
| **AC-04** (`./mvnw -B verify` BUILD SUCCESS) | `./mvnw -B verify` | build | Полная сборка всех модулей (unit+IT) зелёная, без регресса |
| **AC-05** (обратная совместимость, Kafka) | `TaskEventConsumerIT#consumerIgnoresTaskNameForNodeLevelCompleted`, `...#consumerFallsBackToTaskStatusWhenTaskNameBlank`, `...#consumerOldEventWithoutTaskNameFallsBackToTaskStatus` | integration | `COMPLETED` с `taskName` → «НЕ ОПРЕДЕЛЕНО» (DEC-006/вариант B); blank `taskName` → `taskStatus`; старое событие без `taskName` → fallback. Обратная совместимость контракта не сломана |

## Сценарии (покрываю минимум по правилу пирамиды)

### node-level (движок → Kafka `data`) — T-07

- `TaskNameInCloudEventIT#nodeLevelEventsCarryTaskNameAndProcessCompletedIsNull`:
  старт `sampleProcess` → 3 события (STARTED → COMPLETED → PROCESS_COMPLETED).
  - `STARTED.data.taskName == "Sample auto task (demo)"` (имя узла `sampleTask`).
  - `COMPLETED.data.taskName == "Sample auto task (demo)"`.
  - `PROCESS_COMPLETED.data.taskName == null` (DEC-003).
- `TaskNameInCloudEventIT#taskLevelEventsHaveNullTaskName`:
  деплой userTask-процесса → старт → завершение user-шага.
  - `TASK_CREATED.data.taskName == null`.
  - `TASK_COMPLETED.data.taskName == null`.

### process-model (сквозное применение) — T-08

- `consumerUsesTaskNameAsStateForNodeLevelStarted` (AC-03): STARTED + `taskName` → `state == taskName`.
- `consumerIgnoresTaskNameForNodeLevelCompleted` (DEC-006/вариант B): COMPLETED + `taskName` → «НЕ ОПРЕДЕЛЕНО».
- `consumerFallsBackToTaskStatusWhenTaskNameBlank`: STARTED + blank `taskName` → `taskStatus`.
- `consumerOldEventWithoutTaskNameFallsBackToTaskStatus`: старое событие (7-арг) → `taskStatus` (обратная совместимость).

## Граничные случаи и безопасность

- Валидация имени: blank/`null` `taskName` → fallback на `taskDefinitionKey` (движок, unit dev) и на `taskStatus` (model, T-08 IT).
- Обратная совместимость: старое событие без `taskName` → `taskName = null` → прежний маппинг (AC-05).
- Транзакционность/дубликация: покрыта существующим `TaskEventConsumerIT` (`consumerDeduplicatesByIdempotentEventId`), не регрессирована.
- Безопасность/доступ: не затронута (TASK-010 не меняет REST/авторизацию).
- Коды ответов: не затронуты (TASK-010 не меняет контроллеры).

## Команды

```bash
./mvnw -B verify                       # полная сборка: unit (surefire) + IT (failsafe)
./mvnw -B -pl process-engine,process-model -am verify   # целевая проверка затронутых модулей
```

## Вне проверки (не регрессировано в TASK-010)

- UI (`process-ui/**`), `process-gateway`, `pom.xml` — не изменялись.
- REST-контракты TASK-009 — не изменялись (покрыты существующими IT).
