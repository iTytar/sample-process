package net.tyt.process.model.dto;

import java.util.List;
import java.util.UUID;

/**
 * Тело ответа GET /api/v1/tasks/{id}/history (design.md §7.2).
 * {@code states} — по возрастанию времени начала (первая/начальная запись первой, AC-03).
 */
public record TaskHistoryResponse(
        UUID taskId,
        List<TaskStateEntryResponse> states) {
}
