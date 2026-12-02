package net.tyt.process.engine.exception;

/**
 * Определение процесса не задеплоено в движке (design.md §7, ADR-005) → HTTP 404.
 *
 * <p>Ключ процесса хранится в поле и в сообщении ({@code «Процесс не найден: {key}»}).
 */
public class ProcessNotFoundException extends RuntimeException {

    private final String processKey;

    public ProcessNotFoundException(String processKey) {
        super("Процесс не найден: " + processKey);
        this.processKey = processKey;
    }

    public String getProcessKey() {
        return processKey;
    }
}
