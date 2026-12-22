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
 * ExecutionListener — <b>node-уровневая</b> публикация события при входе/выходе из
 * task-узла (design.md §9.1, §10, ADR-002, DEC-013/DEC-018, FR-02/FR-04).
 *
 * <p>Регистрируется в BPMN через {@code delegateExpression}
 * {@code ${taskEventPublishingListener}} ({@code camunda:executionListener}
 * {@code start}/{@code end}), что обеспечивает DI Spring-бином без {@code new} (NFR-06).
 * {@code start} → {@link TaskEvent#STARTED}, {@code end} → {@link TaskEvent#COMPLETED};
 * прочие события игнорируются. Уровень node покрывает user <b>и</b> service task (FR-04).
 *
 * <p><b>{@code taskId} = {@code null} всегда</b> (ревизия 6, DEC-018): событие
 * описывает переход BPMN-узла, а не ресурс Camunda {@code Task}; на «входе» узла
 * Camunda-задача ещё не создана, для service-узла её нет вовсе, на «выходе» она уже
 * снята (Q-DEV-02). Поэтому {@link TaskService} <b>не используется</b>, метод
 * {@code resolveTaskId(...)} удалён. Корреляция — {@code processInstanceId} +
 * {@code taskDefinitionKey} (+ {@code subject} в CloudEvent), стабильны на обоих
 * уровнях. Разделение node- и task-уровня — по {@code data.eventType}/{@code type}.
 */
@Component("taskEventPublishingListener")
public class TaskEventPublishingListener implements ExecutionListener {

    private static final Logger log = LoggerFactory.getLogger(TaskEventPublishingListener.class);

    private final TaskEventPublisher publisher;

    public TaskEventPublishingListener(TaskEventPublisher publisher) {
        this.publisher = publisher;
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
        // node-уровень: taskId = null всегда (событие описывает переход узла, а не ресурс
        // Camunda Task; на «входе» узла задача ещё не создана, для service — нет вовсе,
        // на «выходе» уже снята — Q-DEV-02). Корреляция — pi+taskDefinitionKey.
        // TASK-008/ADR-002: businessKey = processVariable "taskId" (== id доменной задачи);
        // для процессов, запущенных без задачи, — null.
        // TASK-010 (DEC-002, ADR-011): taskName = имя BPMN-узла (node-level). Источник —
        // execution.getCurrentActivityName() (name из <bpmn:* name="..."> текущего узла);
        // при null/blank — fallback на getCurrentActivityId() (== taskDefinitionKey).
        // Несут только node-уровневые STARTED/COMPLETED (DEC-003); task/process-уровень —
        // null (6-арг конструктор).
        // DEC-015/ADR-014: processVariable "taskStatus" больше не читается и не
        // переносится в событие — источник состояния задачи — имя шага (taskName).
        String activityName = execution.getCurrentActivityName();
        if (activityName == null || activityName.isBlank()) {
            // Отладочная информация: имя узла недоступно → в событие пойдёт
            // taskDefinitionKey (DEC-002, fallback). Логируем, чтобы пользователь видел
            // причину, почему в событии/key имя = id узла (без PII, NFR-04).
            log.debug("Имя BPMN-узла не определено/пусто для key={}, используем id узла",
                    execution.getCurrentActivityId());
            activityName = execution.getCurrentActivityId();
        }
        String taskName = activityName;
        TaskEventPayload payload = new TaskEventPayload(
                execution.getProcessInstanceId(),
                null,
                execution.getCurrentActivityId(),
                event.name(),
                Instant.now(),
                (String) execution.getVariable("taskId"),
                taskName);
        // Усиленный лог прохождения процесса (DELIVERY_REWORK): на входе/выходе узла
        // выводим ключ, имя шага, id инстанса процесса и businessKey. Без PII/секретов
        // (NFR-04) — только ключи/имена/идентификаторы. LEVEL=INFO, чтобы пользователь
        // видел каждый шаг.
        log.info("Шаг процесса [{}]: key={}, name={}, processInstanceId={}, businessKey={}",
                event.name(), payload.taskDefinitionKey(), payload.taskName(),
                payload.processInstanceId(), payload.businessKey());
        publisher.publish(event, payload);
    }
}
