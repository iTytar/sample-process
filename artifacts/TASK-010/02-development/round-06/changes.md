# Changes: TASK-010, DEVELOPMENT, раунд-06 (удаление `taskStatus`, DEC-015/016, ADR-014, T-17..T-26)

Изменения подтверждены в рабочем дереве (состояние зафиксировано по итогам раундов 01-05
+ доработки раунда-06). Зона — только `process-engine`/`process-model`; UI, gateway,
`pom.xml`, `*IT.java`, `src/test/resources/it/**` не затронуты.

## Движок (engine)

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `event/TaskEventPayload.java` | Удалён компонент `String taskStatus`; канонический рекорд — 7 полей (`processInstanceId, taskId, taskDefinitionKey, eventType, timestamp, businessKey, taskName`); удалён конструктор, принимавший `taskStatus`; сохранён 6-арг без `taskName` (`taskName = null`); обновлён javadoc (ADR-009 → ADR-014) | Источник состояния — имя шага; `taskStatus` из контракта убран (DEC-015/ADR-014 §1) | T-17 |
| `listener/TaskEventPublishingListener.java` | Убрано чтение `getVariable("taskStatus")`; передача в `TaskEventPayload` без `taskStatus`; обновлён javadoc/комментарий | Слушатель не переносит `taskStatus` в событие (DEC-015/ADR-014 §2) | T-18 |
| `listener/TaskEventPublishingTaskListener.java` | Убрано чтение `getVariable("taskStatus")`; обновлён комментарий | То же по task-уровню | T-18 |
| `listener/ProcessCompletionListener.java` | Убрано чтение `getVariable("taskStatus")`; обновлён комментарий | То же по process-уровню | T-18 |
| `delegate/SetTaskStatusDelegate.java` | **Файл удалён** | Демо-делегат «На согласовании» не нужен (DEC-015/ADR-014 §3) | T-19 |
| `delegate/SampleAutoCompleteDelegate.java` | Обновлён javadoc (убрана ссылка на `SetTaskStatusDelegate`/`taskStatus`); исполнение no-op без изменений | Соответствие удалению (T-21) | T-21 |
| `resources/bpmn/sample-process.bpmn` | Удалён `<serviceTask id="setTaskStatus">` и связанные потоки; поток пересвязан `startEvent → sampleTask → endEvent`; сохранены `sampleTask` и process-level `processCompletionListener`; обновлён комментарий | Узел существовал только для установки `taskStatus`; после удаления делегата ссылался бы на отсутствующий бин (деплой упал бы) — T-20 | T-20 |

## Модель (model)

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `event/TaskEventPayload.java` | Удалён компонент `String taskStatus`; канонический рекорд — 7 полей; удалены конструкторы с `taskStatus`; сохранён 6-арг без `taskName`; обновлён javadoc (read-compat старого события) | Зеркало контракта; старое событие читается (Jackson игнорирует неизвестное поле) — T-22 | T-22 |
| `kafka/TaskEventConsumer.java` | Не читается `event.data().taskStatus()`; убран из DEBUG-лога «Событие распарсено» и INFO-лога «Применено событие движка»; в `applyProcessEvent` — без `taskStatus`; обновлён javadoc | Потребитель не читает/не логирует `taskStatus` — T-23 | T-23 |
| `service/TaskEventService.java` | Убран параметр `taskStatus` из `applyProcessEvent` (канонический 6-арг, делегирующий 5-арг overload с `taskName=null`); `stateTextFor(eventType, taskDefinitionKey, taskName)` — новая формула ADR-014; удалена ветка `taskStatus`; обновлён javadoc/DEBUG-лог | Новая формула состояния; `taskStatus` исключён — T-24 | T-24 |
| `TaskProperties.java` | Обновлён javadoc — источник состояния `data.taskName`, а не `data.taskStatus` | T-25 | T-25 |
| `resources/application.yml` | Обновлён устаревший комментарий (строки 33-36): источник состояния — `data.taskName`, а не `data.taskStatus` (ADR-014) | Устранение устаревшего описания контракта (в рамках T-23/T-25) | T-23/T-25 |

## Тесты (зона разработчика, unit-тесты — не `*IT.java`)

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `engine/.../event/TaskEventPayloadTest.java` | Убран `taskStatus`-кейс; проверка 6-арг конструктора → `taskName == null` | T-17 | T-17 |
| `engine/.../delegate/SetTaskStatusDelegateTest.java` | **Файл удалён** | T-19 | T-19 |
| `engine/.../listener/*Test.java` | Убраны проверки `payload.taskStatus()`/моки `taskStatus`; проверяется `taskName` | T-18 | T-18 |
| `model/.../event/TaskEventPayloadTest.java` | Убран `taskStatus`-кейс | T-22 | T-22 |
| `model/.../kafka/TaskEventConsumerTest.java` | Убран `taskStatus` из JSON и проверок | T-23 | T-23 |
| `model/.../service/TaskEventServiceTest.java` | Обновлены кейсы под новую формулу (без аргумента `taskStatus`) | T-24 | T-24 |

## ЧЕГО НЕ БЫЛО СДЕЛАНО (зона тестировщика)
- `process-model/src/test/java/.../TaskEventConsumerIT.java` — **не обновлён** (T-26):
  строка 509 использует удалённый 8-арг конструктор `TaskEventPayload(..., businessKey,
  taskStatus, taskName)`. Это `*IT.java` — зона тестировщика, разработчик по регламенту
  править не вправе.

## Не затронуто
`process-gateway`, `process-ui`, `pom.xml`, `src/test/resources/it/**`, прочие `*IT.java`.
