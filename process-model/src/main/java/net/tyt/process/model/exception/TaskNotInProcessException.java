package net.tyt.process.model.exception;

import java.util.UUID;

/**
 * У задачи нет запущенного процесса ({@code processInstanceId == null}) при
 * попытке завершить шаг процесса (TASK-013, ADR-003) → HTTP 409 CONFLICT.
 */
public class TaskNotInProcessException extends RuntimeException {

    private final UUID taskId;

    public TaskNotInProcessException(UUID taskId) {
        super("У задачи нет запущенного процесса");
        this.taskId = taskId;
    }

    public UUID getTaskId() {
        return taskId;
    }
}
