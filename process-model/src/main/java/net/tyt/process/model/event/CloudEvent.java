package net.tyt.process.model.event;

import java.time.Instant;

/**
 * CloudEvents v1.0.1-обёртка события движка (зеркало контракта, TASK-008/ADR-004).
 *
 * <p>Событие публикуется в Kafka в **structured**-представлении (все атрибуты
 * полями JSON). Используется потребителем для десериализации
 * ({@code ObjectMapper}, Jackson 3 {@code tools.jackson}) перед корреляцией по
 * {@code data.businessKey} и дедупликацией по {@code id}.
 *
 * @param specversion      версия спецификации CloudEvents — {@code "1.0"}
 * @param id               уникальный идентификатор UUID (дедупликация, ADR-004)
 * @param source           источник события
 * @param type             тип события {@code net.tyt.process.task.started|...}
 * @param subject          {@code processInstanceId:taskDefinitionKey}
 * @param time             момент события, ISO-8601 UTC (Z)
 * @param datacontenttype  медиа-тип полезных данных — {@code application/json}
 * @param data             полезные данные — {@link TaskEventPayload}
 */
public record CloudEvent(
        String specversion,
        String id,
        String source,
        String type,
        String subject,
        Instant time,
        String datacontenttype,
        TaskEventPayload data) {
}
