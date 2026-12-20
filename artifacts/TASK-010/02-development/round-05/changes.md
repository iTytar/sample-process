# Changes — TASK-010, 02-development, round-05

| Файл | Что изменено | Зачем | Задача |
|---|---|---|---|
| `process-engine/src/main/java/net/tyt/process/engine/config/GlobalActivityNodeEventPublishingBpmnParseListener.java` | Добавлена константа `TASK_EVENT_PUBLISHING_LISTENER_BEAN="taskEventPublishingListener"` (Spring-имя бина node-публикующего слушателя). | Для детекции уже присутствующего ручного `camunda:executionListener`, ссылающегося на тот же бин. | T-13, риск №6 ADR-013 |
| тот же | `addNodeExecutionListenerIfAbsent(...)`: вместо `existing.contains(taskEventPublishingListener)` теперь вызывается предикат `hasTaskEventPublishingListener(existing)`. | Устаревшая проверка по `List.contains(bean)` не отсекала дубль (см. самопроверку). | T-13 |
| тот же | Новый приватный `hasTaskEventPublishingListener(List<ExecutionListener>)`: `true`, если среди существующих node-слушателей есть (а) сам инжектируемый бин по тождеству, или (б) Camunda-обёртка (`DelegateExpressionExecutionListener`/`ExpressionExecutionListener`), чей delegate-выражение ссылается на бин `taskEventPublishingListener`. | Распознавание ручного слушателя по delegate-выражению; не блокирует автопростановку при наличии постороннего слушателя. | T-13 |
| тот же | Новые private `expressionTextOf(...)` и `stripExpressionBody(...)` (нормализация `${bean}`/`#{bean}`/`bean`). | Извлечение и нормализация имени бина из текста выражения Camunda-обёрток. | T-13 |
| тот же | Обновлён class-level и method-level javadoc: пояснение, почему `List.contains(bean)` не сработал, и как работает детекция. | Документация причины дефекта и механики фикса. | T-13 |
| `process-engine/src/test/java/net/tyt/process/engine/config/GlobalActivityNodeEventPublishingBpmnParseListenerTest.java` | +5 unit-тестов: `manualDelegateExpressionListener_forTaskEventPublishing_isNotDuplicated`, `manualExpressionListener_forTaskEventPublishing_isNotDuplicated`, `manualDelegateExpressionListener_forOtherBean_stillAddsPublisher`, `manualDelegateExpressionListener_forTaskEventPublishing_hashVariant_isNotDuplicated`, `manualDelegateExpressionListener_forTaskEventPublishing_bareBeanName_isNotDuplicated`. | Покрытие «не дублируем, если ручной слушатель есть» + «добавляем, если ручного нет (или он посторонний)». | T-13 |

## Не изменено (сознательно)

- `process-engine/src/main/resources/bpmn/sample-process.bpmn` — ручные
  node-listener'ы уже вычищены в T-15; не трогал.
- `process-model`, `process-gateway`, `process-ui`, `pom.xml` — вне зоны раунда.
- `src/test/resources/it/**`, `*IT.java` — зона тестировщика.
