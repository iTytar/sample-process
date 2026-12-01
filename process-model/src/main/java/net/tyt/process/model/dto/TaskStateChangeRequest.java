package net.tyt.process.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Тело PUT /api/v1/tasks/{id}/state (design.md §7.2).
 *
 * @param state новое состояние — открытое множество строк, 1..100 (DEC-005)
 */
public record TaskStateChangeRequest(
        @NotBlank(message = "не может быть пустым")
        @Size(max = 100, message = "длина не должна превышать 100 символов")
        String state) {
}
