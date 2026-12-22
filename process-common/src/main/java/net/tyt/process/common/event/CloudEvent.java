package net.tyt.process.common.event;

import java.time.Instant;
import java.util.UUID;

/**
 * CloudEvents v1.0.1-обёртка события движка — общий контракт Kafka-топика
 * {@code task-events} (продюсер process-engine, потребитель process-model;
 * TASK-014, ADR-002).
 *
 * <p>Событие публикуется в Kafka в **structured**-представлении (все атрибуты
 * полями JSON). Потребитель использует record для десериализации перед
 * корреляцией по {@code data.businessKey} и дедупликацией по {@code id}.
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

    /**
     * Строит CloudEvent (общая фабрика, ADR-002): {@code specversion = "1.0"},
     * {@code id = UUID.randomUUID()}, {@code subject =
     * data.processInstanceId() + ":" + data.taskDefinitionKey()},
     * {@code time = data.timestamp()}, {@code datacontenttype =
     * "application/json"}. Правило конструирования фиксируется в одном месте
     * (ранее дублировалось в process-engine).
     *
     * @param source источник события (например, {@code process-engine})
     * @param type   тип события ({@code net.tyt.process.task.<suffix>})
     * @param data   полезные данные (обязательно)
     */
    public static CloudEvent of(String source, String type, TaskEventPayload data) {
        return new CloudEvent(
                "1.0",
                UUID.randomUUID().toString(),
                source,
                type,
                data.processInstanceId() + ":" + data.taskDefinitionKey(),
                data.timestamp(),
                "application/json",
                data);
    }
}
