package net.tyt.process.model.exception;

import java.util.UUID;

/**
 * Задача уже привязана к запущенному процессу (ADR-007, ревизия 2, DEC-010)
 * → HTTP 409 CONFLICT. Защита от повторного запуска (AC-08): повторный вызов
 * {@code POST /api/v1/tasks/{id}/process} при уже установленном
 * {@code processInstanceId} запрещён.
 */
public class TaskAlreadyInProcessException extends RuntimeException {

    private final UUID taskId;

    public TaskAlreadyInProcessException(UUID taskId) {
        super("Задача уже в процессе: " + taskId);
        this.taskId = taskId;
    }

    public UUID getTaskId() {
        return taskId;
    }
}
