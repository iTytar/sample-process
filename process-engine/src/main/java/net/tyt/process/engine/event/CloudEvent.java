package net.tyt.process.engine.event;

import java.time.Instant;
import java.util.UUID;

import net.tyt.process.engine.EngineProperties;

/**
 * CloudEvents v1.0.1-обёртка события task-узла (design.md §9.2, DEC-008/009/014, FR-03).
 *
 * <p>Сообщение передаётся в Kafka в **structured**-представлении (все атрибуты
 * полями JSON) для детерминированной проверки контракта (AC-05). Медиа-тип записи
 * (деталь реализации) — {@code application/cloudevents+json} (FR-03); атрибут
 * {@code datacontenttype} внутри — {@code application/json} (DEC-008).
 *
 * @param specversion      версия спецификации CloudEvents — {@code "1.0"}
 * @param id               уникальный идентификатор UUID
 * @param source           источник события (из {@code EngineProperties.kafka.source})
 * @param type             тип события {@code net.tyt.process.task.started|completed|task-created|task-completed}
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

    /**
     * Строит CloudEvent по событию, данным и свойствам модуля (design.md §9.2).
     *
     * <p>Происходит {@code type = typePrefix + "." + event.typeSuffix()} (префикс
     * {@code net.tyt.process.task} — DEC-014; суффикс — динамический, ревизия 6:
     * {@code started|completed|task-created|task-completed}), {@code subject =
     * processInstanceId + ":" + taskDefinitionKey}, {@code data = payload},
     * {@code time = payload.timestamp}.
     */
    public static CloudEvent of(TaskEvent event, TaskEventPayload payload, EngineProperties props) {
        return new CloudEvent(
                "1.0",
                UUID.randomUUID().toString(),
                props.getKafka().getSource(),
                props.getKafka().getTypePrefix() + "." + event.typeSuffix(),
                payload.processInstanceId() + ":" + payload.taskDefinitionKey(),
                payload.timestamp(),
                "application/json",
                payload);
    }
}
