package net.tyt.process.model.domain;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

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
 * <p><b>TASK-013 (ADR-006 §1/§6):</b> {@code state} — {@link ProcessStep}
 * (было {@code String}): JSON
 * {@code {"id":"…","taskId":"…","state":{"id":"stepA","name":"Шаг А"},
 * "startedAt":"…","seq":1}}; на входе {@code state} обязателен
 * (объект), {@code state.id} опционален (1..255), {@code state.name}
 * обязателен (1..100) — валидация по {@link ProcessStep}.
 *
 * @param id        идентификатор записи состояния, UUID (система)
 * @param taskId    идентификатор задачи, UUID (система)
 * @param state     состояние — {@link ProcessStep} (id + name, ADR-006)
 * @param startedAt время наступления события, ISO-8601 UTC (система, ADR-003)
 * @param seq       порядковый номер записи на задачу (ADR-006, система)
 */
public record TaskState(
        UUID id,
        UUID taskId,
        @NotNull(message = "не может отсутствовать")
        @Valid
        ProcessStep state,
        Instant startedAt,
        Long seq) {
}
