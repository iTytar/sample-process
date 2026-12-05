package net.tyt.process.engine.event;

/**
 * Тип события task-узла процесса Camunda (design.md §9.1/§9.2, ADR-002, DEC-013/DEC-018).
 *
 * <p>Ревизия 6 (DEC-018 — ГИБРИД, вариант C): enum расширен с двух до **четырёх**
 * значений — два **node-уровневых** (вход/выход узла, {@code ExecutionListener}) и два
 * **task-уровневых** (жизненный цикл ресурса Camunda {@code Task},
 * {@code TaskListener}).
 *
 * <ul>
 *   <li><b>node-уровень</b> ({@code ExecutionListener}, {@code start}/{@code end}),
 *       покрывает user <b>и</b> service task (FR-04): вход → {@link #STARTED},
 *       выход → {@link #COMPLETED}. {@code data.taskId} — всегда {@code null}
 *       (событие описывает переход BPMN-узла, а не ресурс {@code Task}).</li>
 *   <li><b>task-уровень</b> ({@code TaskListener}, {@code create}/{@code complete}),
 *       только user/external task: создание → {@link #TASK_CREATED},
 *       завершение → {@link #TASK_COMPLETED}. {@code data.taskId} — гарантированно
 *       <b>не-null</b> (ресурс {@code Task} существует в момент события).</li>
 * </ul>
 *
 * <p>Имена node-событий приведены к {@code STARTED}/{@code COMPLETED} по решению
 * пользователя (DEC-013, было {@code ENTERED}/{@code EXITED}); task-события добавлены
 * в ревизии 6 (DEC-018). Событие {@link #PROCESS_COMPLETED} добавлено в TASK-008
 * (ADR-003, DEC-006 — расширение списка значений, а не переработка механизма).
 */
public enum TaskEvent {

    /** Вход в task-узел процесса (старт узла); node-уровень, {@code typeSuffix=started}. */
    STARTED("started"),

    /** Выход из task-узла процесса (завершение узла); node-уровень, {@code typeSuffix=completed}. */
    COMPLETED("completed"),

    /** Camunda-задача создана (task-уровень), {@code typeSuffix=task-created}. */
    TASK_CREATED("task-created"),

    /** Camunda-задача завершена (task-уровень), {@code typeSuffix=task-completed}. */
    TASK_COMPLETED("task-completed"),

    /**
     * Процесс завершён (process-level {@code ExecutionListener} {@code end}),
     * {@code typeSuffix=process-completed} (ADR-003, TASK-008). Событие
     * публикуется при переходе инстанса процесса в состояние «завершён»;
     * {@code data.taskId}/{@code taskDefinitionKey} — {@code null} на этом
     * уровне (это событие процесса, а не узла/задачи).
     */
    PROCESS_COMPLETED("process-completed");

    private final String typeSuffix;

    TaskEvent(String typeSuffix) {
        this.typeSuffix = typeSuffix;
    }

    /**
     * Суффикс события CloudEvents {@code type}
     * ({@code started} / {@code completed} / {@code task-created} / {@code task-completed}
     * / {@code process-completed}).
     * Итоговый {@code type} строится как {@code typePrefix + "." + typeSuffix()}
     * (design.md §9.2; префикс — {@code net.tyt.process.task}, DEC-014).
     */
    public String typeSuffix() {
        return typeSuffix;
    }
}
