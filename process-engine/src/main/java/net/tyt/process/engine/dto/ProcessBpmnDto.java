package net.tyt.process.engine.dto;

/**
 * Публичный контракт BPMN-ресурса определения (design.md §4.1, ADR-002, TASK-009).
 *
 * <p>Ответ эндпоинта {@code GET /api/v1/processes/{processKey}/bpmn} — BPMN 2.0 XML
 * последней версии определения (для «Редактировать», DEC-003). Маппинг из
 * {@code org.camunda.bpm.engine.repository.ProcessDefinition} + содержимое
 * {@code RepositoryService.getProcessModel(...)} — явный (см. {@code service/ProcessService}).
 *
 * @param processKey   ключ определения ({@code getKey()})
 * @param version      версия определения ({@code getVersion()})
 * @param deploymentId идентификатор деплоя последней версии ({@code getDeploymentId()})
 * @param resourceName имя BPMN-ресурса ({@code getResourceName()}), может быть {@code null}
 * @param bpmnXml      содержимое BPMN 2.0 XML (последняя версия), UTF-8
 */
public record ProcessBpmnDto(
        String processKey,
        int version,
        String deploymentId,
        String resourceName,
        String bpmnXml) {
}
