package net.tyt.process.model.event;

import java.time.Instant;

/**
 * Данные события CloudEvents (зеркало контракта движка, TASK-008/ADR-004).
 *
 * <p>Независимый модуль (ADR-004 TASK-003/002: межмодульных
 * {@code net.tyt.process} зависимостей нет) — контракт повторён, а не
 * импортирован из process-engine. Соответствует члену {@code data}
 * CloudEvents-сообщения, публикуемого движком в topic {@code task-events}.
 *
 * @param processInstanceId идентификатор процесса (execution)
 * @param taskId            идентификатор Camunda-задачи; {@code null} на node-уровне
 *                          (STARTED/COMPLETED/PROCESS_COMPLETED), не-null на task-уровне
 * @param taskDefinitionKey ключ (id) task-узла BPMN
 * @param eventType         тип события: {@code STARTED}|{@code COMPLETED}|
 *                          {@code TASK_CREATED}|{@code TASK_COMPLETED}|{@code PROCESS_COMPLETED}
 * @param timestamp         момент публикации, ISO-8601 UTC (Z)
 * @param businessKey       бизнес-ключ процесса == id доменной задачи (ADR-002);
 *                          {@code null} для процессов, запущенных без задачи
 */
public record TaskEventPayload(
        String processInstanceId,
        String taskId,
        String taskDefinitionKey,
        String eventType,
        Instant timestamp,
        String businessKey) {
}
