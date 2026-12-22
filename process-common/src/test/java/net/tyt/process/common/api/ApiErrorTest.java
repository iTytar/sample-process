package net.tyt.process.common.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * Unit-тесты {@link ApiError} (TASK-014, ADR-002): значения полей
 * record/вложенного {@link ApiError.FieldError}. JSON-поведение
 * {@code @JsonInclude(NON_NULL)} подтверждается существующими
 * {@code GlobalExceptionHandlerTest} и IT в process-model/process-engine
 * (в common mapper не подключается, чтобы не расширять зависимости).
 */
class ApiErrorTest {

    private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");

    @Test
    void carriesAllFields() {
        ApiError.FieldError field = new ApiError.FieldError("name", "не может быть пустым");
        ApiError error = new ApiError(NOW, 400, "Bad Request", "Ошибка валидации",
                List.of(field));

        assertThat(error.timestamp()).isEqualTo(NOW);
        assertThat(error.status()).isEqualTo(400);
        assertThat(error.error()).isEqualTo("Bad Request");
        assertThat(error.message()).isEqualTo("Ошибка валидации");
        assertThat(error.fields()).containsExactly(field);
    }

    @Test
    void fieldsCanBeNullForNonValidationErrors() {
        ApiError error = new ApiError(NOW, 500, "Internal Server Error",
                "Внутренняя ошибка сервера", null);

        assertThat(error.fields()).isNull();
    }

    @Test
    void fieldErrorCarriesFieldAndMessage() {
        ApiError.FieldError field = new ApiError.FieldError("urgency", "не может отсутствовать");

        assertThat(field.field()).isEqualTo("urgency");
        assertThat(field.message()).isEqualTo("не может отсутствовать");
    }
}
