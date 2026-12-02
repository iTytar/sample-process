package net.tyt.process.engine.listener;

import java.time.Instant;
import java.util.List;

import net.tyt.process.engine.event.TaskEvent;
import net.tyt.process.engine.event.TaskEventPayload;
import net.tyt.process.engine.service.TaskEventPublisher;
import org.camunda.bpm.engine.TaskService;
import org.camunda.bpm.engine.delegate.DelegateExecution;
import org.camunda.bpm.engine.delegate.ExecutionListener;
import org.camunda.bpm.engine.task.Task;
import org.springframework.stereotype.Component;

/**
 * ExecutionListener, публикующий событие при входе/выходе из task-узла
 * (design.md §9.1, §10, ADR-002, DEC-013).
 *
 * <p>Регистрируется в BPMN через {@code delegateExpression}
 * {@code ${taskEventPublishingListener}} (start/end), что обеспечивает DI
 * Spring-бином без {@code new} (NFR-06). {@code start} → {@link TaskEvent#STARTED},
 * {@code end} → {@link TaskEvent#COMPLETED}; прочие события игнорируются.
 *
 * <p>{@code taskId} резолвится через {@link TaskService} по
 * {@code processInstanceId + taskDefinitionKey}; если задача к моменту события не
 * найдена (в {@code COMPLETED} — снята), {@code taskId = null} (DEC-012 — в
 * {@code COMPLETED} допускается {@code null}).
 */
@Component("taskEventPublishingListener")
public class TaskEventPublishingListener implements ExecutionListener {

    private final TaskEventPublisher publisher;
    private final TaskService taskService;

    public TaskEventPublishingListener(TaskEventPublisher publisher, TaskService taskService) {
        this.publisher = publisher;
        this.taskService = taskService;
    }

    @Override
    public void notify(DelegateExecution execution) {
        TaskEvent event = switch (execution.getEventName()) {
            case ExecutionListener.EVENTNAME_START -> TaskEvent.STARTED;
            case ExecutionListener.EVENTNAME_END -> TaskEvent.COMPLETED;
            default -> null;
        };
        if (event == null) {
            return;
        }
        TaskEventPayload payload = new TaskEventPayload(
                execution.getProcessInstanceId(),
                resolveTaskId(execution),
                execution.getCurrentActivityId(),
                event,
                Instant.now());
        publisher.publish(event, payload);
    }

    /**
     * Пытается определить id Camunda-задачи по процессу и узлу; при отсутствии
     * активной задачи (в {@code COMPLETED} она уже может быть снята) — {@code null}.
     */
    private String resolveTaskId(DelegateExecution execution) {
        List<Task> tasks = taskService.createTaskQuery()
                .processInstanceId(execution.getProcessInstanceId())
                .taskDefinitionKey(execution.getCurrentActivityId())
                .list();
        return tasks.isEmpty() ? null : tasks.get(0).getId();
    }
}
