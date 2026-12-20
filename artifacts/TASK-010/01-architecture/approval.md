# Approval: TASK-010 — имя шага в событии движка (node-level) — ревизия round-02

- Шаг: ARCHITECTURE_APPROVAL, round-02 (ревизия после DEC-009/DEC-010/DEC-011)
- Вердикт: **APPROVED_BY_USER** (после подтверждения пользователем; см. решение/ответ)
- Итерация: 1/3

## Повод ревизии

Приёмка выявила дефект: для добавленных моделлером узлов (в т.ч. userTask «Шаг 3») node-level событие `STARTED` с именем шага **не публикуется**. Первопричина: node-listener `taskEventPublishingListener` объявлен в BPMN **только на `sampleTask`**; добавленные узлы его не имеют.

## Ключевые изменения дизайна (ADR-013)

- **Глобальная публикация node-level `STARTED`/`COMPLETED`** для всех task-семантических узлов — через `BpmnParseListener` (`GlobalActivityNodeEventPublishingBpmnParseListener`), подключается в `ProcessEngineConfig.springProcessEngineConfiguration` через `setCustomPreBPMNParseListeners`. Работает для **любого загруженного процесса** (DEC-010), не только демо.
- **Охват:** task-семантические activity (userTask, serviceTask, scriptTask, manualTask, businessRuleTask, receiveTask, sendTask, task, callActivity, subProcess, transaction); структурные (start/end/gateway/sequenceFlow/boundaryEvent) исключаются (DEC-011).
- **Устранение дублирования:** ручные `camunda:executionListener` (`start`/`end`) в `sample-process.bpmn` на `sampleTask` **вычищаются** (переходит на глобальный механизм); процесс-уровневый `processCompletionListener` (`<process>`) сохраняется. Защитная проверка на дубликат в helper.
- **Сохранено:** `taskName` (`getCurrentActivityName()` → fallback); task-level (`TASK_*`), `PROCESS_COMPLETED`, корреляция `pi+taskDefinitionKey`, дедупликация, разделение node/task/process — без изменений.
- **Не-регресс:** `./mvnw -B verify`.

## Демо-ожидание после фикса

При входе в userTask «Шаг 3» придёт `STARTED` с `taskName = "шаг 3"` → состояние задачи станет «шаг 3». `COMPLETED`/`PROCESS_COMPLETED` для «шаг 3» — после завершения задачи человеком (wait-state, норма).

## Риски

1. Глобальное изменение поведения для всех процессов — контролируется охватом (task-узлы) и тестами.
2. Дублирование при остатке ручных node-listener — вычистка BPMN + защитная проверка.
3. Публикация для ранее «немых» сервис-узлов (напр. `setTaskStatus`) — теперь тоже даёт события; проверяется тестами.

## Ответ пользователя

Охват — task-узлы (DEC-011).
