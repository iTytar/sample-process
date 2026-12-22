package net.tyt.process.model.exception;

import java.time.Instant;
import java.util.List;

import net.tyt.process.common.api.ApiError;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Единый формат ошибок API (design.md §7.3, ADR-004).
 *
 * <ul>
 *   <li>400 — валидация тела, невалидный JSON/enum, некорректный UUID в пути;</li>
 *   <li>404 — задача не найдена ({@link TaskNotFoundException});</li>
 *   <li>409 — задача уже в процессе ({@link TaskAlreadyInProcessException},
 *       ревизия 2, ADR-007/DEC-010 — защита от повторного запуска, AC-08);</li>
 *   <li>409 — завершить шаг: у задачи нет процесса
 *       ({@link TaskNotInProcessException}) / активного шага нет
 *       ({@link TaskHasNoActiveStepException}, TASK-013, ADR-003);</li>
 *   <li>502 — движок вернул ошибку ({@link EngineResponseException}, TASK-013,
 *       ADR-001);</li>
 *   <li>503 — движок недоступен ({@link EngineUnavailableException}, TASK-013,
 *       ADR-001);</li>
 *   <li>500 — остальное; {@code message} фиксирован, детали только в лог.</li>
 * </ul>
 * Стек-трейсы наружу не отдаются.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(TaskNotFoundException.class)
    public ResponseEntity<ApiError> handleNotFound(TaskNotFoundException ex) {
        return build(HttpStatus.NOT_FOUND, ex.getMessage(), null);
    }

    @ExceptionHandler(TaskAlreadyInProcessException.class)
    public ResponseEntity<ApiError> handleAlreadyInProcess(TaskAlreadyInProcessException ex) {
        return build(HttpStatus.CONFLICT, ex.getMessage(), null);
    }

    /** У задачи нет запущенного процесса (TASK-013, ADR-003) → 409. */
    @ExceptionHandler(TaskNotInProcessException.class)
    public ResponseEntity<ApiError> handleNotInProcess(TaskNotInProcessException ex) {
        return build(HttpStatus.CONFLICT, ex.getMessage(), null);
    }

    /** Активного (ожидающего) шага нет / процесс уже завершён (TASK-013,
     *  ADR-003, design §8) → 409. */
    @ExceptionHandler(TaskHasNoActiveStepException.class)
    public ResponseEntity<ApiError> handleNoActiveStep(TaskHasNoActiveStepException ex) {
        return build(HttpStatus.CONFLICT, ex.getMessage(), null);
    }

    /** Движок процессов вернул ошибку (TASK-013, ADR-001) → 502. */
    @ExceptionHandler(EngineResponseException.class)
    public ResponseEntity<ApiError> handleEngineResponse(EngineResponseException ex) {
        return build(HttpStatus.BAD_GATEWAY, ex.getMessage(), null);
    }

    /** Движок процессов недоступен (TASK-013, ADR-001) → 503. */
    @ExceptionHandler(EngineUnavailableException.class)
    public ResponseEntity<ApiError> handleEngineUnavailable(EngineUnavailableException ex) {
        return build(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage(), null);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException ex) {
        List<ApiError.FieldError> fields = ex.getBindingResult().getFieldErrors().stream()
                .map(this::toFieldError)
                .toList();
        return build(HttpStatus.BAD_REQUEST, "Ошибка валидации", fields);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleNotReadable(HttpMessageNotReadableException ex) {
        log.warn("Нечитаемое тело запроса: {}", ex.getMessage());
        return build(HttpStatus.BAD_REQUEST, "Тело запроса некорректно", null);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return build(HttpStatus.BAD_REQUEST, "Некорректный идентификатор задачи", null);
    }

    @ExceptionHandler(InvalidPaginationException.class)
    public ResponseEntity<ApiError> handleInvalidPagination(InvalidPaginationException ex) {
        return build(HttpStatus.BAD_REQUEST, "Некорректный параметр пагинации", null);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleGeneric(Exception ex) {
        log.error("Внутренняя ошибка сервера", ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "Внутренняя ошибка сервера", null);
    }

    private ApiError.FieldError toFieldError(FieldError error) {
        return new ApiError.FieldError(error.getField(), error.getDefaultMessage());
    }

    private ResponseEntity<ApiError> build(HttpStatus status, String message,
                                           List<ApiError.FieldError> fields) {
        ApiError body = new ApiError(Instant.now(), status.value(),
                status.getReasonPhrase(), message, fields);
        return ResponseEntity.status(status).body(body);
    }
}
