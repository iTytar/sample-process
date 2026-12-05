package net.tyt.process.model.exception;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import net.tyt.process.model.dto.ApiError;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Unit-тесты {@link GlobalExceptionHandler} — маппинг исключений на HTTP-коды
 * (design.md §7.3, ADR-004 + ревизия 2 T-16): {@link TaskAlreadyInProcessException}
 * → 409 (защита от повторного запуска, AC-08).
 */
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void alreadyInProcessMapsTo409Conflict() {
        UUID id = UUID.randomUUID();
        ResponseEntity<ApiError> response =
                handler.handleAlreadyInProcess(new TaskAlreadyInProcessException(id));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        ApiError body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.status()).isEqualTo(409);
        assertThat(body.message()).isEqualTo("Задача уже в процессе: " + id);
        // единый формат: причина статуса CONFLICT, без стек-трейсов
        assertThat(body.error()).isEqualTo(HttpStatus.CONFLICT.getReasonPhrase());
    }

    @Test
    void notFoundMapsTo404() {
        UUID id = UUID.randomUUID();
        ResponseEntity<ApiError> response =
                handler.handleNotFound(new TaskNotFoundException(id));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().status()).isEqualTo(404);
        assertThat(response.getBody().message()).isEqualTo("Задача не найдена: " + id);
    }
}
