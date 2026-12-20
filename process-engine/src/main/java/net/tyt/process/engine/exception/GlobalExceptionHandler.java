package net.tyt.process.engine.exception;

import java.time.Instant;
import java.util.List;

import net.tyt.process.engine.dto.ApiError;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

/**
 * Единый формат ошибок API (design.md §7, ADR-005) — по образцу TASK-002 §7.3.
 *
 * <ul>
 *   <li>400 — {@code IllegalArgumentException} (пустой/невалидный {@code processKey})
 *       и несовпадение типа параметра пути;
 *   <li>400 — {@code HttpMessageNotReadableException} (невалидный {@code taskId}
 *       в теле {@code StartProcessRequest}, TASK-008/ADR-001);</li>
 *   <li>400 — {@link MethodArgumentNotValidException} (Bean Validation тела
 *       «закончить шаг»: {@code step} отсутствует/null, {@code step.id} blank —
 *       TASK-012, ADR-004 рев. 2), с {@code fields};</li>
 *   <li>404 — {@link ProcessNotFoundException} (процесс не задеплоен);</li>
 *   <li>404 — {@link ProcessInstanceNotFoundException} /
 *       {@link ActiveStepNotFoundException} (активного инстанса / активного шага
 *       с id нет — TASK-012, ADR-004/005 рев. 2);</li>
 *   <li>500 — прочее; {@code message} фиксирован, детали только в лог.</li>
 * </ul>
 * Стек-трейсы наружу не отдаются.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ProcessNotFoundException.class)
    public ResponseEntity<ApiError> handleNotFound(ProcessNotFoundException ex) {
        return build(HttpStatus.NOT_FOUND, ex.getMessage(), null);
    }

    /**
     * Активного инстанса процесса нет (TASK-012, ADR-004/005 рев. 2) → 404.
     */
    @ExceptionHandler(ProcessInstanceNotFoundException.class)
    public ResponseEntity<ApiError> handleInstanceNotFound(ProcessInstanceNotFoundException ex) {
        return build(HttpStatus.NOT_FOUND, ex.getMessage(), null);
    }

    /**
     * Инстанс активен, но активного ожидающего шага с id нет (TASK-012,
     * ADR-004/005 рев. 2) → 404.
     */
    @ExceptionHandler(ActiveStepNotFoundException.class)
    public ResponseEntity<ApiError> handleActiveStepNotFound(ActiveStepNotFoundException ex) {
        return build(HttpStatus.NOT_FOUND, ex.getMessage(), null);
    }

    /**
     * Ошибки Bean Validation тела запроса (TASK-012, ADR-004 рев. 2: {@code step}
     * отсутствует/null, {@code step.id} blank) → 400 с {@code fields}.
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException ex) {
        List<ApiError.FieldError> fields = ex.getFieldErrors().stream()
                .map(fieldError -> new ApiError.FieldError(fieldError.getField(), fieldError.getDefaultMessage()))
                .toList();
        return build(HttpStatus.BAD_REQUEST, "Ошибка валидации запроса", fields);
    }

    /**
     * Невалидный/повреждённый BPMN либо неверное расширение → 400 (ADR-002).
     */
    @ExceptionHandler(InvalidBpmnException.class)
    public ResponseEntity<ApiError> handleInvalidBpmn(InvalidBpmnException ex) {
        return build(HttpStatus.BAD_REQUEST, ex.getMessage(), null);
    }

    /**
     * Отсутствующий парт {@code file} при деплое → 400 (design.md §4.2, ADR-002).
     */
    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<ApiError> handleMissingPart(MissingServletRequestPartException ex) {
        return build(HttpStatus.BAD_REQUEST, "Не указан файл BPMN", null);
    }

    /**
     * Превышение размера загружаемого файла → 400 (design.md §4.2, ADR-002).
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiError> handleMaxUploadSize(MaxUploadSizeExceededException ex) {
        return build(HttpStatus.BAD_REQUEST, "Слишком большой файл", null);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiError> handleBadRequest(IllegalArgumentException ex) {
        return build(HttpStatus.BAD_REQUEST, ex.getMessage(), null);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return build(HttpStatus.BAD_REQUEST, "Некорректный параметр пути", null);
    }

    /**
     * Нечитаемое/невалидное тело запроса (напр. {@code taskId} не-UUID в
     * {@code StartProcessRequest}) → 400 (TASK-008, ADR-001). Ошибка
     * контракта клиента, не сбой сервера.
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleNotReadable(HttpMessageNotReadableException ex) {
        return build(HttpStatus.BAD_REQUEST, "Некорректное тело запроса", null);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleGeneric(Exception ex) {
        log.error("Внутренняя ошибка сервера", ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "Внутренняя ошибка сервера", null);
    }

    private ResponseEntity<ApiError> build(HttpStatus status, String message,
                                           java.util.List<ApiError.FieldError> fields) {
        ApiError body = new ApiError(Instant.now(), status.value(),
                status.getReasonPhrase(), message, fields);
        return ResponseEntity.status(status).body(body);
    }
}
