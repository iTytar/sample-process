package net.tyt.process.model.mapper;

import net.tyt.process.model.domain.Task;
import net.tyt.process.model.domain.TaskStateHistory;
import net.tyt.process.model.dto.TaskCreateRequest;
import net.tyt.process.model.dto.TaskResponse;
import net.tyt.process.model.dto.TaskStateEntryResponse;
import net.tyt.process.model.dto.TaskStateResponse;

import java.time.Instant;

/**
 * Явный маппинг сущность ↔ DTO (design.md §8, NFR-05) — без рефлексии.
 *
 * <p>{@code id} и {@code createdAt} у {@link Task} — системные:
 * id генерируется в конструкторе сущности, {@code createdAt} передаётся
 * сервисом из инжектированного {@code Clock} (design.md §9).
 */
public final class TaskMapper {

    private TaskMapper() {
    }

    /** DTO запроса → сущность {@link Task} (id/createdAt — система). */
    public static Task toEntity(TaskCreateRequest request, Instant createdAt) {
        return new Task(request.name(), request.urgency(), request.assignee(), createdAt);
    }

    /** Сущность {@link Task} → {@link TaskResponse} (design.md §7.2). */
    public static TaskResponse toResponse(Task task) {
        return new TaskResponse(task.getId(), task.getName(), task.getUrgency(),
                task.getAssignee(), task.getCreatedAt());
    }

    /** Запись истории → элемент истории в {@link net.tyt.process.model.dto.TaskHistoryResponse}. */
    public static TaskStateEntryResponse toEntry(TaskStateHistory history) {
        return new TaskStateEntryResponse(history.getState(), history.getStartedAt());
    }

    /** Запись истории → {@link TaskStateResponse} (текущее состояние). */
    public static TaskStateResponse toState(TaskStateHistory history) {
        return new TaskStateResponse(history.getState(), history.getStartedAt());
    }
}
