package net.tyt.process.model.dto;

import java.time.Instant;

/**
 * Тело ответов GET/PUT /api/v1/tasks/{id}/state (design.md §7.2).
 * {@code startedAt} — ISO-8601 UTC (ADR-003).
 */
public record TaskStateResponse(
        String state,
        Instant startedAt) {
}
