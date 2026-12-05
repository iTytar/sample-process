package net.tyt.process.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import net.tyt.process.model.domain.Urgency;

import java.time.Instant;
import java.util.UUID;

/**
 * DTO задачи — ровно 2 DTO, по одному на сущность (ADR-008, design.md §7.2).
 * Тело POST /api/v1/tasks (вход) и GET/POST /api/v1/tasks/{id} (выход).
 *
 * <p>Системные поля: {@code id} (генерируется доменом) и
 * {@code createdAt} (из {@code Clock}) — ограничений на входе не имеют,
 * при создании из тела запроса игнорируются (§7.2).
 *
 * @param id        идентификатор задачи, UUID (система)
 * @param name      название задачи — обязательно, 1..255 (FR-01)
 * @param urgency   срочность — обязательна; LOW/MEDIUM/HIGH/CRITICAL (DEC-003);
 *                  невалидное значение в JSON → 400 (design.md §7.3)
 * @param assignee  исполнитель — опционально, 0..255, {@code null} допустим (DEC-009)
 * @param createdAt момент создания, ISO-8601 UTC (система, ADR-003)
 * @param launchable признак «задача может быть запущена в процесс» — вычисляется
 *                   в process-model из {@code process-model.task.initial-state}
 *                   (DEC-008, DEC-005); системное, на входе POST /api/v1/tasks
 *                   не участвует (игнорируется, §7.2). Boxed {@link Boolean}
 *                   (DEC-009): при отсутствии поля в теле запроса — {@code null},
 *                   и Jackson 3 не падает на {@code null → boolean}; в ответе
 *                   всегда {@code true}/{@code false}.
 */
public record Task(
        UUID id,
        @NotBlank(message = "не может быть пустым")
        @Size(max = 255, message = "длина не должна превышать 255 символов")
        String name,
        @NotNull(message = "не может отсутствовать")
        Urgency urgency,
        @Size(max = 255, message = "длина не должна превышать 255 символов")
        String assignee,
        Instant createdAt,
        Boolean launchable) {
}
