package net.tyt.process.engine.event;

/**
 * Тип события task-узла процесса Camunda (design.md §9, ADR-002, DEC-013).
 *
 * <p>Вход в узел → {@link #STARTED} (событие {@code start}), завершение узла →
 * {@link #COMPLETED} (событие {@code end}). Имена приведены к {@code STARTED} /
 * {@code COMPLETED} по решению пользователя (DEC-013, было {@code ENTERED}/{@code EXITED}).
 */
public enum TaskEvent {

    /** Вход в task-узел процесса (старт узла). */
    STARTED("started"),

    /** Выход из task-узла процесса (завершение узла). */
    COMPLETED("completed");

    private final String typeSuffix;

    TaskEvent(String typeSuffix) {
        this.typeSuffix = typeSuffix;
    }

    /**
     * Суффикс события CloudEvents {@code type} ({@code started} / {@code completed}).
     * Итоговый {@code type} строится как {@code typePrefix + "." + typeSuffix()}
     * (design.md §9.2; префикс — {@code net.tyt.process.task}, DEC-014).
     */
    public String typeSuffix() {
        return typeSuffix;
    }
}
