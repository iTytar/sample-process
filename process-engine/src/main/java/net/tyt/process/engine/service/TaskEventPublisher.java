package net.tyt.process.engine.service;

import net.tyt.process.engine.event.TaskEvent;
import net.tyt.process.engine.event.TaskEventPayload;

/**
 * Публикация событий task-узла (design.md §10, контракт unit-тестов, ADR-002/003).
 *
 * <p>Реализация публикует CloudEvents-сообщение в Kafka (топик {@code task-events},
 * DEC-005). Единственный потребитель в модуле — {@code TaskEventPublishingListener}.
 */
public interface TaskEventPublisher {

    /**
     * Публикует событие типа {@code event} с полезными данными {@code payload}.
     *
     * @param event   тип события ({@code STARTED}/{@code COMPLETED})
     * @param payload данные события (processInstanceId, taskId, taskDefinitionKey, ...)
     */
    void publish(TaskEvent event, TaskEventPayload payload);
}
