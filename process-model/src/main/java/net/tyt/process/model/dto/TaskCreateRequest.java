package net.tyt.process.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import net.tyt.process.model.domain.Urgency;

/**
 * Тело POST /api/v1/tasks (design.md §7.2).
 *
 * @param name     название задачи — обязательно, 1..255 (FR-01)
 * @param urgency  срочность — обязательна; LOW/MEDIUM/HIGH/CRITICAL (DEC-003);
 *                 невалидное значение в JSON → 400 (design.md §7.3)
 * @param assignee исполнитель — опционально, 0..255, {@code null} допустим (DEC-009)
 */
public record TaskCreateRequest(
        @NotBlank(message = "не может быть пустым")
        @Size(max = 255, message = "длина не должна превышать 255 символов")
        String name,
        @NotNull(message = "не может отсутствовать")
        Urgency urgency,
        @Size(max = 255, message = "длина не должна превышать 255 символов")
        String assignee) {
}
