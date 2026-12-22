package net.tyt.process.model.domain;

import java.util.List;

/**
 * Страница списка задач с пагинацией (design.md §4.2, ADR-001).
 * Кастомный DTO вместо сериализации Spring Data {@code Page}: поля
 * публичного контракта стабильны (нет вложенного {@code pageable}/{@code sort}).
 * Только выход — Bean Validation не требуется.
 *
 * @param content       элементы страницы (задача + текущее состояние)
 * @param page          текущий индекс страницы (0-based)
 * @param size          размер страницы (фактический)
 * @param totalElements всего задач
 * @param totalPages    всего страниц
 */
public record TaskPage(List<TaskEntry> content, int page, int size,
                       long totalElements, int totalPages) {
}
