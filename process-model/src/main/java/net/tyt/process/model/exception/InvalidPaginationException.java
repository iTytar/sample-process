package net.tyt.process.model.exception;

/**
 * Некорректный параметр пагинации (design.md §4.1, §6.3) → HTTP 400.
 *
 * <p>Проверяется в {@link net.tyt.process.model.controller.TaskController}
 * перед вызовом сервиса: {@code page < 0} или {@code size <= 0}.
 * Сообщение — фиксированное «Некорректный параметр пагинации» (контракт §4.1).
 */
public class InvalidPaginationException extends RuntimeException {

    private final String parameter;

    public InvalidPaginationException(String parameter) {
        super("Некорректный параметр пагинации: " + parameter);
        this.parameter = parameter;
    }

    /** Имя некорректного параметра запроса ({@code page} / {@code size}). */
    public String getParameter() {
        return parameter;
    }
}
