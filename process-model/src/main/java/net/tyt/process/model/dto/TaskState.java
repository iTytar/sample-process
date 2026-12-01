package net.tyt.process.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

/**
 * DTO записи состояния задачи — ровно 2 DTO, по одному на сущность
 * (ADR-008, design.md §7.2). Тело GET /api/v1/tasks/{id}/history (выход,
 * JSON-массив), GET /api/v1/tasks/{id}/state (выход) и
 * PUT /api/v1/tasks/{id}/state (вход).
 *
 * <p>Системные поля: {@code id} (UUID, генерируется доменом),
 * {@code taskId} (задача определяется путём), {@code startedAt}
 * (из {@code Clock}), {@code seq} (назначается доменом, ADR-006) —
 * ограничений на входе не имеют, из тела PUT игнорируются (§7.2).
 *
 * @param id        идентификатор записи состояния, UUID (система)
 * @param taskId    идентификатор задачи, UUID (система)
 * @param state     состояние — открытое множество строк, 1..100 (DEC-005)
 * @param startedAt время наступления события, ISO-8601 UTC (система, ADR-003)
 * @param seq       порядковый номер записи на задачу (ADR-006, система)
 */
public record TaskState(
        UUID id,
        UUID taskId,
        @NotBlank(message = "не может быть пустым")
        @Size(max = 100, message = "длина не должна превышать 100 символов")
        String state,
        Instant startedAt,
        Long seq) {
}
