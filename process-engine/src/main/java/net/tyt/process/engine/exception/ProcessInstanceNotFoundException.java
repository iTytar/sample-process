package net.tyt.process.engine.exception;

/**
 * Активного инстанса процесса с указанным id нет (TASK-012, ADR-004/005 рев. 2)
 * → HTTP 404 в {@link GlobalExceptionHandler}.
 *
 * <p>Сообщение: {@code «Активный инстанс процесса не найден: {id}»}.
 */
public class ProcessInstanceNotFoundException extends RuntimeException {

    private final String processInstanceId;

    public ProcessInstanceNotFoundException(String processInstanceId) {
        super("Активный инстанс процесса не найден: " + processInstanceId);
        this.processInstanceId = processInstanceId;
    }

    public String getProcessInstanceId() {
        return processInstanceId;
    }
}
