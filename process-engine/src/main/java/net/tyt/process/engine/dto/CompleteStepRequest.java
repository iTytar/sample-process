package net.tyt.process.engine.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Тело REST-запроса «закончить шаг» (TASK-012, ADR-004 рев. 2, DEC-008 п.3):
 * {@code POST /api/v1/processes/{processInstanceId}/steps/complete}.
 *
 * <pre>
 * { "step": { "id": "sampleTask", "name": "Sample auto task (demo)" },
 *   "comment": "опциональный комментарий" }
 * </pre>
 *
 * <p>{@code step} обязателен (валидация — Bean Validation → 400); {@code comment}
 * опционален (не персистится, логи — DEBUG, design §5.3/§13). Неизвестные поля
 * игнорируются.
 *
 * <p>Неизвестные поля JSON игнорируются (Jackson 3: по умолчанию, см.
 * {@link ProcessStep}).
 *
 * @param step     шаг (activity id — ключ корреляции) — обязателен
 * @param comment  опциональный комментарий (макс. 1000 символов)
 */
public record CompleteStepRequest(
        @NotNull @Valid ProcessStep step,
        @Size(max = 1000) String comment) {
}
