# План — TASK-003, шаг 02-development, раунд 03

- Роль: developer
- Шаг: 02-development, round 03
- Дата: 2026-12-02
- Основание: design.md **ревизия 6** (DEC-018 — ГИБРИД, вариант C), tasks.md REV 6,
  ADR-002 (пересмотрен на гибрид), 00-intake/decisions.md (DEC-012 пересмотрен,
  DEC-013, DEC-014, DEC-018), 01-architecture/step.json (rev 6)

## Цель раунда

Реализовать **гибридный** механизм публикации событий (ревизия 6, DEC-018):
`ExecutionListener` (start/end) → node-события STARTED/COMPLETED (`taskId=null`)
+ `TaskListener` (create/complete) → task-события TASK_CREATED/TASK_COMPLETED
(`taskId` не-null). Расширить `TaskEvent` до 4 значений, добавить
`TaskEventPublishingTaskListener`, обновить BPMN и unit-тесты под 4-событийную
модель.

## Закрываемые задачи (tasks.md REV 6)

| Задача | Содержание | Статус |
|---|---|---|
| T-03 | `TaskEvent` → 4 значения + `typeSuffix()`; `TaskEventPayload` — двухуровневая семантика `taskId`; `CloudEvent` — по rev 6 | закрыта |
| T-04 | `TaskEventPublishingListener` (node, taskId=null, удалить TaskService/resolveTaskId); новый `TaskEventPublishingTaskListener` (task, taskId=delegateTask.getId()); BPMN — 2 executionListener + 2 taskListener | закрыта |
| T-05 | `KafkaTaskEventPublisher` — без структурных изменений (4 типа через `typeSuffix`) | закрыта (проверено) |
| T-06 | `CloudEventTest` (4 типа); `TaskEventPublishingListenerTest` (taskId=null); новый `TaskEventPublishingTaskListenerTest`; обновление существующих unit-тестов | закрыта |

T-01/T-02 (pom/standalone-движок/деплой), T-07 (REST), T-08 (скелет/сборка) — без
изменений механизма, уже исполнены в round-01/02; в раунде 03 не затрагиваются.

## Порядок и затрагиваемые файлы

1. **T-03** — `src/main/java/.../event/TaskEvent.java`,
   `.../event/TaskEventPayload.java`, `.../event/CloudEvent.java` (код не меняется,
   только комментарий).
2. **T-04** — `.../listener/TaskEventPublishingListener.java` (node: taskId=null,
   убрать TaskService), новый `.../listener/TaskEventPublishingTaskListener.java`,
   `.../service/TaskEventPublisher.java` (Javadoc под гибрид),
   `src/main/resources/bpmn/sample-process.bpmn`.
3. **T-05** — `.../kafka/KafkaTaskEventPublisher.java` (без изменений; проверить).
4. **T-06** — `src/test/java/.../event/CloudEventTest.java`,
   `.../listener/TaskEventPublishingListenerTest.java`,
   новый `.../listener/TaskEventPublishingTaskListenerTest.java`,
   `.../kafka/KafkaTaskEventPublisherTest.java`.

## Сборка

- `./mvnw -B -pl process-engine test` → unit-тесты (surefire) зелёные.
- `./mvnw -B -pl process-engine verify` → surefire зелёный; failsafe IT — зона
  тестировщика (см. self-check: старый IT ожидает 2 события → ожид. устарел).
- `./mvnw -B verify` (корень) → реактор; process-engine не должен падать по иной
  причине, кроме устаревшего IT тестировщика.
