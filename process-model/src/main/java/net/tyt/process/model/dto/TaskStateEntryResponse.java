package net.tyt.process.model.dto;

import java.time.Instant;

/**
 * Запись истории внутри {@link TaskHistoryResponse} (design.md §7.2).
 * Внутренний id записи истории наружу не выводится.
 * {@code startedAt} — ISO-8601 UTC (ADR-003).
 */
public record TaskStateEntryResponse(
        String state,
        Instant startedAt) {
}
