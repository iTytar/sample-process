package net.tyt.process.model.dto;

import net.tyt.process.model.domain.Urgency;

import java.time.Instant;
import java.util.UUID;

/**
 * Тело ответов GET/POST /api/v1/tasks (design.md §7.2).
 * {@code createdAt} — ISO-8601 UTC (ADR-003).
 */
public record TaskResponse(
        UUID id,
        String name,
        Urgency urgency,
        String assignee,
        Instant createdAt) {
}
