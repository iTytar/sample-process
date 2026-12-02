package net.tyt.process.engine.event;

import java.time.Instant;

/**
 * Данные события CloudEvents (design.md §9.2, DEC-009, DEC-012/DEC-013).
 *
 * <p>Соответствует члену {@code data} CloudEvents-сообщения: поля
 * {@code processInstanceId}, {@code taskId}, {@code taskDefinitionKey},
 * {@code eventType} (STARTED|COMPLETED), {@code timestamp}.
 *
 * @param processInstanceId идентификатор процесса (execution), строка из Camunda
 * @param taskId            идентификатор Camunda-задачи; в {@code COMPLETED} может быть
 *                          {@code null} (задача снята к моменту завершения узла, DEC-012);
 *                          в {@code STARTED} — гарантированно не-null
 * @param taskDefinitionKey ключ (id) task-узла BPMN, {@code currentActivityId}
 * @param eventType         тип события: {@code STARTED} | {@code COMPLETED}
 * @param timestamp         момент публикации, ISO-8601 UTC (Z)
 */
public record TaskEventPayload(
        String processInstanceId,
        String taskId,
        String taskDefinitionKey,
        TaskEvent eventType,
        Instant timestamp) {
}
