package net.tyt.process.engine.listener;

import java.time.Instant;

import net.tyt.process.engine.event.TaskEvent;
import net.tyt.process.common.event.TaskEventPayload;
import net.tyt.process.engine.service.TaskEventPublisher;
import org.camunda.bpm.engine.delegate.DelegateTask;
import org.camunda.bpm.engine.delegate.TaskListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * TaskListener — <b>task-уровневая</b> публикация события жизненного цикла ресурса
 * Camunda {@code Task} (design.md §9.1, §10, ADR-002, DEC-018, FR-02/FR-04
 * дополнение). Добавлен в ревизии 6 (DEC-018 — ГИБРИД, вариант C).
 *
 * <p>Регистрируется в BPMN через {@code delegateExpression}
 * {@code ${taskEventPublishingTaskListener}} ({@code camunda:taskListener}
 * {@code create}/{@code complete}), что обеспечивает DI Spring-бином без {@code new}
 * (NFR-06). {@code create} → {@link TaskEvent#TASK_CREATED},
 * {@code complete} → {@link TaskEvent#TASK_COMPLETED}; прочие события игнорируются.
 *
 * <p>Уровень task закрывает корректный <b>не-null {@code taskId}</b>: {@code create}/
 * {@code complete} получает готовый {@link DelegateTask}, ресурс {@code Task}
 * существует в момент события, поэтому {@code delegateTask.getId()} гарантированно
 * не-null (в отличие от node-уровня, где {@code taskId = null} всегда — Q-DEV-02).
 * Применим **только** к user/external task; для service-узла {@code TASK_*} события
 * не публикуются (это ожидаемо — FR-04 покрывается node-уровнем).
 *
 * <p>Оба слушателя делегируют общему {@link TaskEventPublisher} (контракт не меняется);
 * разделение node- и task-уровня — по {@code data.eventType}/{@code type}.
 */
@Component("taskEventPublishingTaskListener")
public class TaskEventPublishingTaskListener implements TaskListener {

    private static final Logger log = LoggerFactory.getLogger(TaskEventPublishingTaskListener.class);

    private final TaskEventPublisher publisher;

    public TaskEventPublishingTaskListener(TaskEventPublisher publisher) {
        this.publisher = publisher;
    }

    @Override
    public void notify(DelegateTask delegateTask) {
        TaskEvent event = switch (delegateTask.getEventName()) {
            case TaskListener.EVENTNAME_CREATE -> TaskEvent.TASK_CREATED;
            case TaskListener.EVENTNAME_COMPLETE -> TaskEvent.TASK_COMPLETED;
            default -> null;
        };
        if (event == null) {
            return;
        }
        // task-уровень: taskId = delegateTask.getId() — ресурс Camunda Task существует
        // (create/complete), поэтому идентификатор гарантированно не-null (DEC-018).
        // TASK-008/ADR-002: businessKey = processVariable "taskId" (== id доменной задачи);
        // для процессов, запущенных без задачи, — null.
        // TASK-010 (DEC-003, ADR-011): taskName = null всегда — task-уровневые события
        // (TASK_CREATED/TASK_COMPLETED) имя шага не несут (6-арг конструктор → null).
        // DEC-015/ADR-014: processVariable "taskStatus" больше не читается и не
        // переносится в событие.
        TaskEventPayload payload = new TaskEventPayload(
                delegateTask.getProcessInstanceId(),
                delegateTask.getId(),
                delegateTask.getTaskDefinitionKey(),
                event.name(),
                Instant.now(),
                (String) delegateTask.getVariable("taskId"));
        // Тask-уровневое событие жизненного цикла ресурса Camunda Task (user/external).
        // DEBUG-уровень: основной трекинг шагов дают node-уровневые STARTED/COMPLETED
        // (INFO); здесь фиксируем факт создания/завершения ресурса (без PII, NFR-04).
        log.debug("Задача Camunda [{}]: taskId={}, taskDefinitionKey={}, processInstanceId={}, businessKey={}",
                event.name(), payload.taskId(), payload.taskDefinitionKey(),
                payload.processInstanceId(), payload.businessKey());
        publisher.publish(event, payload);
    }
}
