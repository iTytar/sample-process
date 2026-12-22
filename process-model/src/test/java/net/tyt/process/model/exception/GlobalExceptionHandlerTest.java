package net.tyt.process.model.exception;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import net.tyt.process.common.api.ApiError;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Unit-тесты {@link GlobalExceptionHandler} — маппинг исключений на HTTP-коды
 * (design.md §7.3, ADR-004 + ревизия 2 T-16; TASK-013, ADR-003/ADR-001:
 * {@link TaskNotInProcessException}/{@link TaskHasNoActiveStepException}
 * → 409, {@link EngineResponseException} → 502,
 * {@link EngineUnavailableException} → 503).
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

    @Test
    void notInProcessMapsTo409() {
        UUID id = UUID.randomUUID();
        ResponseEntity<ApiError> response =
                handler.handleNotInProcess(new TaskNotInProcessException(id));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        ApiError body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.status()).isEqualTo(409);
        assertThat(body.message()).isEqualTo("У задачи нет запущенного процесса");
        assertThat(body.error()).isEqualTo(HttpStatus.CONFLICT.getReasonPhrase());
    }

    @Test
    void noActiveStepMapsTo409WithTrackerMessage() {
        UUID id = UUID.randomUUID();
        ResponseEntity<ApiError> response =
                handler.handleNoActiveStep(new TaskHasNoActiveStepException(id));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        ApiError body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.status()).isEqualTo(409);
        assertThat(body.message())
                .isEqualTo("Активный (ожидающий) шаг не найден: задача " + id);
    }

    @Test
    void noActiveStepSelfHealingMessagesMapTo409() {
        // самоисцеление по 404 движка (design §8) — те же 409, свои сообщения
        ResponseEntity<ApiError> instanceGone = handler.handleNoActiveStep(
                new TaskHasNoActiveStepException("Процесс уже завершён или удалён: pi-1"));
        assertThat(instanceGone.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(instanceGone.getBody().message())
                .isEqualTo("Процесс уже завершён или удалён: pi-1");

        ResponseEntity<ApiError> stepDone = handler.handleNoActiveStep(
                new TaskHasNoActiveStepException("Шаг уже завершён: pi-1"));
        assertThat(stepDone.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(stepDone.getBody().message()).isEqualTo("Шаг уже завершён: pi-1");
    }

    @Test
    void engineResponseMapsTo502() {
        ResponseEntity<ApiError> response =
                handler.handleEngineResponse(new EngineResponseException(500));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
        ApiError body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.status()).isEqualTo(502);
        assertThat(body.message()).isEqualTo("Движок процессов вернул ошибку (код 500)");
        assertThat(body.error()).isEqualTo(HttpStatus.BAD_GATEWAY.getReasonPhrase());
    }

    @Test
    void engineUnavailableMapsTo503() {
        ResponseEntity<ApiError> response =
                handler.handleEngineUnavailable(new EngineUnavailableException());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        ApiError body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.status()).isEqualTo(503);
        assertThat(body.message()).isEqualTo("Движок процессов временно недоступен");
        assertThat(body.error())
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE.getReasonPhrase());
    }
}
