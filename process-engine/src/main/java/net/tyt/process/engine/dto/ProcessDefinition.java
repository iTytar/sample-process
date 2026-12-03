package net.tyt.process.engine.dto;

import java.time.Instant;

/**
 * Публичный контракт одного определения процесса (design.md §4.1, ADR-001, TASK-007).
 *
 * <p>Единый DTO, переиспользуемый для элемента списка {@code GET /api/v1/processes}
 * (ADR-001) и для результата деплоя {@code POST /api/v1/processes} (ADR-002).
 * Маппинг из {@code org.camunda.bpm.engine.repository.ProcessDefinition} — явный
 * (построчный, без рефлексии), см. {@code service/ProcessService}.
 *
 * @param processKey     ключ определения ({@code processDefinition.getKey()})
 * @param name           имя определения ({@code getName()}), может быть {@code null}
 * @param version        версия определения ({@code getVersion()})
 * @param deploymentTime время деплоя ({@code getDeploymentTime()}), маппится в {@link Instant} (UTC)
 * @param deploymentId   идентификатор деплоя ({@code getDeploymentId()})
 * @param resourceName   имя BPMN-ресурса ({@code getResourceName()}), может быть {@code null}
 */
public record ProcessDefinition(
        String processKey,
        String name,
        int version,
        Instant deploymentTime,
        String deploymentId,
        String resourceName) {
}
