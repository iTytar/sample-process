package net.tyt.process.model.exception;

/**
 * Движок процессов недоступен (соединение/таймаут, TASK-013, ADR-001) →
 * HTTP 503 SERVICE UNAVAILABLE. Повторный клик после исправления
 * доступности допустим (FR-05).
 */
public class EngineUnavailableException extends RuntimeException {

    public EngineUnavailableException() {
        super("Движок процессов временно недоступен");
    }
}
