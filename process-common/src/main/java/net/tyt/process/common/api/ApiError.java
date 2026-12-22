package net.tyt.process.common.api;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.List;

/**
 * Единый формат ошибок API (общий контракт process-model и process-engine,
 * TASK-014, ADR-002).
 *
 * <p>{@code fields} присутствует только для 400 (ошибки Bean Validation);
 * в остальных ответах поле отсутствует (NON_NULL).
 *
 * @param timestamp момент ошибки, ISO-8601 UTC (ADR-003)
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
