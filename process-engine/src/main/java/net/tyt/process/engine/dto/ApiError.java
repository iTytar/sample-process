package net.tyt.process.engine.dto;

import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Единый формат ошибок API (design.md §7, как TASK-002 §7.3, NFR-06).
 *
 * <p>{@code fields} присутствует только для 400 (ошибки валидации);
 * в остальных ответах поле отсутствует (NON_NULL).
 *
 * @param timestamp момент ошибки, ISO-8601 UTC
 * @param status    HTTP-код
 * @param error     стандартное reason-имя статуса (например, "Not Found")
 * @param message   человекочитаемое сообщение на русском; для 500 — фиксированное
 * @param fields    ошибки полей; только для 400, в иных случаях {@code null}
 */
public record ApiError(
        Instant timestamp,
        int status,
        String error,
        String message,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        List<FieldError> fields) {

    /**
     * Ошибка конкретного поля (для 400).
     *
     * @param field   имя поля
     * @param message сообщение об ошибке
     */
    public record FieldError(String field, String message) {
    }
}
