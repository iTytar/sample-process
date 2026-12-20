package net.tyt.process.model.exception;

/**
 * Движок процессов вернул ошибку (прочие 4xx/5xx на
 * {@code POST /api/v1/processes/{pi}/steps/complete}, TASK-013, ADR-001) →
 * HTTP 502 BAD GATEWAY.
 */
public class EngineResponseException extends RuntimeException {

    private final int httpStatus;

    public EngineResponseException(int httpStatus) {
        super("Движок процессов вернул ошибку (код " + httpStatus + ")");
        this.httpStatus = httpStatus;
    }

    public int getHttpStatus() {
        return httpStatus;
    }
}
