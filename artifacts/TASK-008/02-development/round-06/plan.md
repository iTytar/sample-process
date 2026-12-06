# Plan: TASK-008 — 02-development, round-06 (backend, ревизия 3 дизайна, DEC-012..DEC-016 / ADR-009, ADR-010)

## Цель раунда

Реализовать ревизию 3 дизайна (финал, DEC-012..DEC-017; ADR-009, ADR-010) в **backend**
(`process-engine` + `process-model`): состояние задачи из `data.taskStatus` (источник
processVariable `taskStatus`), fallback `"! " + taskDefinitionKey`, «ЗАВЕРШЕНО» на
`PROCESS_COMPLETED` (DEC-014); снятие «НЕ ОПРЕДЕЛЕНО» и удаление `undefined-state`/
`event-state-mapping` (DEC-015); авто-прогресс демо-процесса (DEC-016) + задание
`taskStatus` в `sample-process.bpmn` (DEC-013). **DEC-017:** `setTaskStatus` реализован
serviceTask-делегатом `SetTaskStatusDelegate` (Java) вместо Groovy `scriptTask`
(блокер Q-DEV-01 — нет Groovy/JSR-223 движка; новая зависимость не требуется).

## Закрываемые задачи (ревизия 3)

| T | Модуль | Что делаю |
|---|---|---|
| T-21 | process-engine | `TaskEventPayload` + `taskStatus` (после `businessKey`); заполнить в node-/task-слушателях и `ProcessCompletionListener` из processVariable `taskStatus`; обновить все вызовы `new TaskEventPayload(...)` в src/test |
| T-22 | process-engine | unit-тесты: `CloudEventTest`, `KafkaTaskEventPublisherTest`, `TaskEventPublishingListenerTest`, `TaskEventPublishingTaskListenerTest`, `ProcessCompletionListenerTest` под новую сигнатуру; проверка `taskStatus` (непустой при заданной переменной, `null` при отсутствии) |
| T-23 | process-model | `event/TaskEventPayload` + `taskStatus` (зеркало + обратно-совместимый 6-арг. конструктор); `TaskEventService.applyProcessEvent` — состояние из `taskStatus` → fallback `! <key>` → «ЗАВЕРШЕНО»; `TaskService.associateProcess` — убрать append «НЕ ОПРЕДЕЛЕНО»; `TaskProperties` — удалить `undefinedState`/`eventStateMapping`; `TaskEventConsumer` — читать/передавать `taskStatus`+`taskDefinitionKey`, DEBUG-лог + `taskStatus`; `application.yml` — удалить ключи; unit-тесты |
| T-24 | process-engine | `sample-process.bpmn` — `startEvent → scriptTask setTaskStatus` (задаёт `taskStatus='На согласовании'`) → `serviceTask sampleTask` (`SampleAutoCompleteDelegate`, no-op) → `endEvent`; node-слушатели start/end на `sampleTask`; удалены task-слушатели; новый `delegate/SampleAutoCompleteDelegate`; проверка цепочки `STARTED→COMPLETED→PROCESS_COMPLETED` — в IT движка (зона тестировщика) |

## Порядок выполнения

1. process-engine: `TaskEventPayload` + 3 слушателя → `TaskEventPayload` с `taskStatus`.
2. process-engine: `sample-process.bpmn` (авто-прогресс + `setTaskStatus`) + `delegate/SampleAutoCompleteDelegate`.
3. process-engine unit-тесты (T-22).
4. process-model: `TaskEventPayload` (+`taskStatus`, конверт-конструктор).
5. process-model: `TaskEventService` (состояние из `taskStatus`/`! <key>`/«ЗАВЕРШЕНО»), `TaskService.associateProcess`, `TaskProperties`, `TaskEventConsumer`, `application.yml`.
6. process-model unit-тесты (T-23).
7. Прогон `./mvnw -B -pl process-engine,process-model -am test` → BUILD SUCCESS.
8. Прогон `-am verify`; зафиксировать падения IT тестировщика (зону не трогаю).

## Затрагиваемые файлы

- `process-engine/src/main/java/.../event/TaskEventPayload.java`
- `process-engine/src/main/java/.../listener/{TaskEventPublishingListener,TaskEventPublishingTaskListener,ProcessCompletionListener}.java`
- `process-engine/src/main/java/.../delegate/SampleAutoCompleteDelegate.java` (новый)
- `process-engine/src/main/resources/bpmn/sample-process.bpmn`
- `process-engine/src/test/java/.../{event/CloudEventTest,kafka/KafkaTaskEventPublisherTest,listener/*}.java`
- `process-model/src/main/java/.../event/TaskEventPayload.java`
- `process-model/src/main/java/.../service/{TaskEventService,TaskService}.java`
- `process-model/src/main/java/.../kafka/TaskEventConsumer.java`
- `process-model/src/main/java/.../TaskProperties.java`
- `process-model/src/main/resources/application.yml`
- `process-model/src/test/java/.../{service/TaskEventServiceTest,service/TaskServiceTest,kafka/TaskEventConsumerTest,TaskPropertiesTest}.java`

## Вне scope этого раунда

- `process-ui/**` (frontend, ревизия 3 — без существенных изменений).
- `01-architecture/**`, `03-testing/**`.
- `*IT.java`, `src/test/resources/it/**` (зона тестировщика — требует обновления по 5→3 событиям и источнику состояния).
- `pom.xml` (зона менеджера/devops — правка не потребовалась: Groovy-блокер снят DEC-017 заменой на делегат, новая зависимость не нужна).
