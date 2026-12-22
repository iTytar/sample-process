package net.tyt.process.model.domain;

/**
 * Строка списка задач с пагинацией: задача + её текущее состояние
 * (design.md §4.2–§5, ADR-001). Только выход — Bean Validation не требуется.
 *
 * @param task         задача (полный {@link dto.Task})
 * @param currentState текущее состояние — запись с {@code max(seq)} (FR-03, AC-04)
 */
public record TaskEntry(Task task, TaskState currentState) {
}
