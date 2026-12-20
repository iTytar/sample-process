package net.tyt.process.engine.exception;

/**
 * Инстанс активен, но активного ожидающего шага с указанным id нет (TASK-012,
 * ADR-004/005 рев. 2) → HTTP 404 в {@link GlobalExceptionHandler}.
 *
 * <p>Сообщение: {@code «Активный шаг с id «{id}» не найден в инстансе {pi}»}.
 */
public class ActiveStepNotFoundException extends RuntimeException {

    private final String processInstanceId;
    private final String stepId;

    public ActiveStepNotFoundException(String processInstanceId, String stepId) {
        super("Активный шаг с id «" + stepId + "» не найден в инстансе " + processInstanceId);
        this.processInstanceId = processInstanceId;
        this.stepId = stepId;
    }

    public String getProcessInstanceId() {
        return processInstanceId;
    }

    public String getStepId() {
        return stepId;
    }
}
