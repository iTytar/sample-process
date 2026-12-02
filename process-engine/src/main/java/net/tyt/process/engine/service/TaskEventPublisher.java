package net.tyt.process.engine.service;

import net.tyt.process.engine.event.TaskEvent;
import net.tyt.process.engine.event.TaskEventPayload;

/**
 * Публикация событий task-узла (design.md §10, контракт unit-тестов, ADR-002/003).
 *
 * <p>Реализация публикует CloudEvents-сообщение в Kafka (топик {@code task-events},
 * DEC-005). Потребители в модуле (ревизия 6, DEC-018 — ГИБРИД): {@code
 * TaskEventPublishingListener} (node-уровень, {@code STARTED}/{@code COMPLETED}) и
 * {@code TaskEventPublishingTaskListener} (task-уровень, {@code TASK_CREATED}/
 * {@code TASK_COMPLETED}). Оба используют общий контракт {@code publish(TaskEvent,
 * TaskEventPayload)}; контракт сам по себе не меняется (только расширяется набор
 * значений {@link TaskEvent} до 4).
 */
public interface TaskEventPublisher {

    /**
     * Публикует событие типа {@code event} с полезными данными {@code payload}.
     *
     * @param event   тип события ({@code STARTED}/{@code COMPLETED}/
     *                {@code TASK_CREATED}/{@code TASK_COMPLETED})
     * @param payload данные события (processInstanceId, taskId, taskDefinitionKey, ...)
     */
    void publish(TaskEvent event, TaskEventPayload payload);
}
