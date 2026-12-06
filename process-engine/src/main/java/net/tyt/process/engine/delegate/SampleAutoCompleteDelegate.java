package net.tyt.process.engine.delegate;

import org.camunda.bpm.engine.delegate.DelegateExecution;
import org.camunda.bpm.engine.delegate.JavaDelegate;
import org.springframework.stereotype.Component;

/**
 * No-op {@link JavaDelegate} для демо-процесса {@code sample-process.bpmn}
 * (TASK-008, DEC-016, ADR-010).
 *
 * <p>Обеспечивает <b>автоматическое завершение</b> сервисного шага {@code sampleTask}:
 * узел входит и сразу выходит, поэтому демо-процесс сам доходит до
 * {@code PROCESS_COMPLETED} без ручного шага (Q-TEST-02 — закрыт DEC-016).
 *
 * <p>Сам делегат ничего не делает (no-op {@code execute}) — всю работу по
 * продвижению состояния несёт {@code scriptTask} {@code setTaskStatus},
 * задающий processVariable {@code taskStatus} (DEC-013/ADR-009), и
 * {@code TaskEventPublishingListener} (node-уровень {@code STARTED}/{@code COMPLETED}).
 *
 * <p>Диапазон — только демо {@code sample-process.bpmn} (DEC-016); прочие процессы
 * используют собственные делегаты.
 */
@Component("sampleAutoCompleteDelegate")
public class SampleAutoCompleteDelegate implements JavaDelegate {

    @Override
    public void execute(DelegateExecution execution) {
        // намеренно пусто: автоматическое завершение serviceTask (no-op)
    }
}
