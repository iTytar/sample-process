# Questions to manager: TASK-009, 02-development, round-01 (backend process-engine, разработчик)

Открытых вопросов нет.

## Прояснено в ходе реализации (не блокирует)

- **Фактический метод получения BPMN-ресурса** (риск design.md §14): подтверждён через `javap` по `camunda-engine-7.24.0.jar` — `RepositoryService.getProcessModel(String processDefinitionId)` → `InputStream`; `ProcessDefinition` наследует `getId()/getKey()/getVersion()/getDeploymentId()/getResourceName()` от `ResourceDefinition`. Использовано `getProcessModel`. Fallback `getResourceAsStream` не потребовался.
- **Маппинг 400/404/500**: `GlobalExceptionHandler` уже содержит `ProcessNotFoundException`→404, `IllegalArgumentException`→400, `InvalidBpmnException`→400, generic→500; новых обработчиков не требуется (T-04). Движковые ошибки не маскируются.
- **Семантика `DELETE` по ключу**: реализовано удаление **всех** `deploymentId` по ключу (`processDefinitionKey(key).list()` → множество деплоев, каждый `deleteDeployment(id, true)`), как вариант A из Q-ARCH-01 (DEC-005). 404 при отсутствии/уже удалено.

Все решения уже покрыты ADR-001..003 и DEC-001..006 — вопросов к менеджеру нет.
