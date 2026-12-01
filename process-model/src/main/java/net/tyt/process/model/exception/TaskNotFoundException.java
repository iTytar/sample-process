package net.tyt.process.model.exception;

import java.util.UUID;

/**
 * Задача не найдена по id (design.md §7.3) → HTTP 404.
 * id задачи хранится в поле и в сообщении (ADR-004:
 * «Задача не найдена: {id}»).
 */
public class TaskNotFoundException extends RuntimeException {

    private final UUID taskId;

    public TaskNotFoundException(UUID taskId) {
        super("Задача не найдена: " + taskId);
        this.taskId = taskId;
    }

    public UUID getTaskId() {
        return taskId;
    }
}
