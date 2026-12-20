package net.tyt.process.model.exception;

import java.util.UUID;

/**
 * Активный (ожидающий) шаг процесса не найден (TASK-013, ADR-003) →
 * HTTP 409 CONFLICT. Два случая:
 * <ul>
 *   <li>трекер {@code ProcessStep} пуст по {@code processInstanceId} —
 *       сообщение «Активный (ожидающий) шаг не найден: задача {id}»
 *       (окно «состояние-шаг, но трекер пуст», design §8);</li>
 *   <li>самоисцеление по 404 движка — сообщения «Процесс уже завершён или
 *       удалён: {pi}» (инстанс не найден) и «Шаг уже завершён: {pi}»
 *       (шага с id не найдено), design §8/§15 R10.</li>
 * </ul>
 */
public class TaskHasNoActiveStepException extends RuntimeException {

    private final UUID taskId;

    /** Трекер пуст по {@code processInstanceId}. */
    public TaskHasNoActiveStepException(UUID taskId) {
        super("Активный (ожидающий) шаг не найден: задача " + taskId);
        this.taskId = taskId;
    }

    /** Самоисцеление по 404 движка (ADR-003, design §8) — заданное сообщение. */
    public TaskHasNoActiveStepException(String message) {
        super(message);
        this.taskId = null;
    }

    public UUID getTaskId() {
        return taskId;
    }
}
