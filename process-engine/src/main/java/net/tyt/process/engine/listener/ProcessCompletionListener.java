package net.tyt.process.engine.listener;

import java.time.Instant;

import net.tyt.process.engine.event.TaskEvent;
import net.tyt.process.common.event.TaskEventPayload;
import net.tyt.process.engine.service.TaskEventPublisher;
import org.camunda.bpm.engine.delegate.DelegateExecution;
import org.camunda.bpm.engine.delegate.ExecutionListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * ExecutionListener — <b>process-level</b> публикация события завершения процесса
 * (TASK-008, ADR-003: {@code camunda:executionListener event="end"} на {@code <process>}).
 *
 * <p>Регистрируется в BPMN через {@code delegateExpression}
 * {@code ${processCompletionListener}} на элементе {@code <process>}, что обеспечивает
 * DI Spring-бином без {@code new} (NFR-06). Срабатывает при переходе инстанса процесса
 * в состояние «завершён»; публикует ровно одно {@link TaskEvent#PROCESS_COMPLETED}.
 *
 * <p>Это событие <b>уровня процесса</b>, а не узла/задачи: {@code data.taskId} и
 * {@code data.taskDefinitionKey} — {@code null}. {@code data.businessKey} заполняется
 * из processVariable {@code taskId} (== id доменной задачи, ADR-002); для процессов,
 * запущенных без задачи, — {@code null} (потребитель такие события пропускает).
 *
 * <p>Отдельный бин (не node-уровень {@link TaskEventPublishingListener}), т.к. у
 * node-end и process-end разная семантика и разные источники данных (ADR-003).
 */
@Component("processCompletionListener")
public class ProcessCompletionListener implements ExecutionListener {

    private static final Logger log = LoggerFactory.getLogger(ProcessCompletionListener.class);

    private final TaskEventPublisher publisher;

    public ProcessCompletionListener(TaskEventPublisher publisher) {
        this.publisher = publisher;
    }

    @Override
    public void notify(DelegateExecution execution) {
        // Процесс-уровневый listener получает только start/end инстанса процесса;
        // публикуем на "end" (завершение процесса), прочие события игнорируем.
        if (!ExecutionListener.EVENTNAME_END.equals(execution.getEventName())) {
            return;
        }
        // TASK-010 (DEC-003, ADR-011): taskName = null всегда — событие уровня процесса
        // (PROCESS_COMPLETED) имя шага не несёт (6-арг конструктор → null).
        // DEC-015/ADR-014: processVariable "taskStatus" больше не читается и не
        // переносится в событие.
        TaskEventPayload payload = new TaskEventPayload(
                execution.getProcessInstanceId(),
                null,
                null,
                TaskEvent.PROCESS_COMPLETED.name(),
                Instant.now(),
                (String) execution.getVariable("taskId"));
        log.info("Шаг процесса [PROCESS_COMPLETED]: processInstanceId={}, businessKey={}",
                payload.processInstanceId(), payload.businessKey());
        publisher.publish(TaskEvent.PROCESS_COMPLETED, payload);
    }
}
