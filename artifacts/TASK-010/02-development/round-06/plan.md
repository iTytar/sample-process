# План: TASK-010, DEVELOPMENT, раунд-06 (удаление `taskStatus` — DEC-015/016, ADR-014, T-17..T-26)

## Контекст
Пользователь потребовал (DEC-015): «убрать везде taskStatus, мы заменили его наименованием задачи».
Состояние задачи определяется именем шага (`taskName`). DEC-016: внешних потребителей
`data.taskStatus` нет, удаление согласовано (breaking-change на запись новых событий;
read-compat старого события сохранён — Jackson игнорирует неизвестное поле).

## Закрываемые задачи (round-06)
Движок (engine):
- T-17 — удалить поле `taskStatus` из `TaskEventPayload` (канонический рекорд — 7 полей,
  удалён конструктор с `taskStatus`, сохранён 6-арг без `taskName`).
- T-18 — обновить слушатели движка (убрать чтение processVariable `taskStatus`).
- T-19 — удалить `SetTaskStatusDelegate` + `SetTaskStatusDelegateTest`.
- T-20 — удалить узел `setTaskStatus` из `sample-process.bpmn`, пере-связать потоки.
- T-21 — обновить javadoc `SampleAutoCompleteDelegate`.

Модель (model):
- T-22 — удалить поле `taskStatus` из `TaskEventPayload` model (старое событие читается).
- T-23 — обновить `TaskEventConsumer` (не читать/не логировать `taskStatus`).
- T-24 — обновить `TaskEventService` (`stateTextFor`/`applyProcessEvent` без `taskStatus`,
  новая формула).
- T-25 — обновить javadoc `TaskProperties`.

Тестировщик (не входит в scope раунда разработки, метка для TESTING):
- T-26 — обновить `*IT.java` (зона тестировщика, разработчик не трогает).

## Итоговая формула состояния (DEC-015/ADR-014 §3.4.1)
1. `STARTED` (node-level) + непустой `taskName` → `taskName`
2. `PROCESS_COMPLETED` → «ЗАВЕРШЕНО»
3. `COMPLETED` → «НЕ ОПРЕДЕЛЕНО»
4. прочие (`STARTED` без имени / `TASK_CREATED` / `TASK_COMPLETED`) → `"! " + taskDefinitionKey`

## Порядок
1. Подтвердить состояние рабочего дерева по T-17..T-25 (ранее частично выполнено).
2. Запустить `./mvnw -B -pl process-engine,process-model -am test`.
3. Зафиксировать результат, заполнить артефакты и `step.json`.

## Затрагиваемые файлы (зоны разработчика)
- `process-engine/src/main/java/.../event/TaskEventPayload.java`
- `process-engine/src/main/java/.../listener/{TaskEventPublishingListener, TaskEventPublishingTaskListener, ProcessCompletionListener}.java`
- `process-engine/src/main/java/.../delegate/SampleAutoCompleteDelegate.java`
- `process-engine/src/main/java/.../delegate/SetTaskStatusDelegate.java` (удалён)
- `process-engine/src/main/resources/bpmn/sample-process.bpmn`
- `process-engine/src/test/java/.../delegate/SetTaskStatusDelegateTest.java` (удалён)
- `process-model/src/main/java/.../event/TaskEventPayload.java`
- `process-model/src/main/java/.../kafka/TaskEventConsumer.java`
- `process-model/src/main/java/.../service/TaskEventService.java`
- `process-model/src/main/java/.../TaskProperties.java`
- `process-model/src/main/resources/application.yml` (устаревший комментарий)

## Не затрагиваем
`process-gateway`, `process-ui`, `pom.xml`, `*IT.java`, `src/test/resources/it/**`.
