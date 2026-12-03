package net.tyt.process.engine.exception;

/**
 * Невалидный/повреждённый BPMN-файл либо неподдерживаемое расширение файла
 * (design.md §4.2, ADR-002, TASK-007).
 *
 * <p>Переводится в HTTP {@code 400} в {@link GlobalExceptionHandler}. Представляет
 * ошибку <strong>запроса клиента</strong> (неверный файл), а не сбой движка:
 * поэтому «не маскировать» (наследует ADR-005 TASK-003) — ловится только
 * parse/валидация BPMN-модели, прочие {@code ProcessEngineException} в сервисе
 * не перехватываются и уходят в generic-обработчик → 500.
 */
public class InvalidBpmnException extends RuntimeException {

    /** Фиксированное сообщение, отдаваемое клиенту (ADR-002). */
    public static final String MESSAGE = "Некорректный BPMN-файл";

    public InvalidBpmnException(String message) {
        super(message);
    }

    public InvalidBpmnException(String message, Throwable cause) {
        super(message, cause);
    }

    public InvalidBpmnException(Throwable cause) {
        super(MESSAGE, cause);
    }
}
