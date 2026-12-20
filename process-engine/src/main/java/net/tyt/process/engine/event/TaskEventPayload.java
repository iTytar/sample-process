package net.tyt.process.engine.event;

import java.time.Instant;

/**
 * Данные события CloudEvents (design.md §9.2, DEC-009, DEC-018; пересмотр DEC-012;
 * ревизия round-03 — DEC-015, ADR-014).
 *
 * <p>Соответствует члену {@code data} CloudEvents-сообщения: поля
 * {@code processInstanceId}, {@code taskId}, {@code taskDefinitionKey},
 * {@code eventType} (STARTED|COMPLETED|TASK_CREATED|TASK_COMPLETED|PROCESS_COMPLETED),
 * {@code timestamp}, {@code businessKey}, {@code taskName}.
 *
 * <p><b>Двухуровневая семантика {@code taskId} (ревизия 6, DEC-018 — пересмотр
 * DEC-012):</b> гарантия не-null {@code taskId} перенесена с узлового события на
 * ресурсное (task-уровневое).
 *
 * <ul>
 *   <li><b>node-уровень</b> ({@code STARTED}/{@code COMPLETED}): {@code taskId} —
 *       всегда {@code null}. Событие описывает переход BPMN-узла, а не ресурс
 *       {@code Task}; на «входе» узла Camunda-задача ещё не создана, для service-узла
 *       её нет вовсе (Q-DEV-02). Корреляция — {@code processInstanceId} +
 *       {@code taskDefinitionKey} (+ {@code subject} в CloudEvent).</li>
 *   <li><b>task-уровень</b> ({@code TASK_CREATED}/{@code TASK_COMPLETED}):
 *       {@code taskId} — <b>не-null</b> (ресурс {@code Task} существует в момент
 *       события, {@code DelegateTask.getId()}).</li>
 * </ul>
 *
 * <p><b>Поле {@code taskStatus} удалено (ревизия round-03, DEC-015, ADR-014):</b>
 * источник состояния задачи — имя шага {@code taskName}, а не технический
 * processVariable {@code taskStatus}; само поле и его логика состояния больше не
 * нужны. Прежний ADR-009 в этой части суперседирован.
 *
 * @param processInstanceId идентификатор процесса (execution), строка из Camunda
 * @param taskId            идентификатор Camunda-задачи; {@code null} на node-уровне
 *                          (STARTED/COMPLETED), <b>не-null</b> на task-уровне
 *                          (TASK_CREATED/TASK_COMPLETED) — DEC-018
 * @param taskDefinitionKey ключ (id) task-узла BPMN, {@code currentActivityId}
 * @param eventType         тип события: {@code STARTED} | {@code COMPLETED} |
 *                          {@code TASK_CREATED} | {@code TASK_COMPLETED} |
 *                          {@code PROCESS_COMPLETED}
 * @param timestamp         момент публикации, ISO-8601 UTC (Z)
 * @param businessKey       бизнес-ключ процесса == id доменной задачи (processVariable
 *                          {@code taskId}, ADR-001/002, TASK-008); {@code null} для
 *                          процессов, запущенных без задачи
 * @param taskName          имя BPMN-узла (node-level, DEC-002/DEC-005, TASK-010):
 *                          заполняется в {@code TaskEventPublishingListener} из
 *                          {@code execution.getCurrentActivityName()}, при null/blank —
 *                          fallback на {@code taskDefinitionKey}
 *                          ({@code execution.getCurrentActivityId()}). Несут только
 *                          node-уровневые события ({@code STARTED}/{@code COMPLETED},
 *                          DEC-003); для {@code TASK_CREATED}/{@code TASK_COMPLETED}/
 *                          {@code PROCESS_COMPLETED} — {@code null}. Значение используется
 *                          в process-model как текст состояния только для node-level
 *                          {@code STARTED} (DEC-006, вариант B)
 */
public record TaskEventPayload(
        String processInstanceId,
        String taskId,
        String taskDefinitionKey,
        TaskEvent eventType,
        Instant timestamp,
        String businessKey,
        String taskName) {

    /**
     * Обратно-совместимый конструктор без {@code taskName} (TASK-010, DEC-005,
     * NFR-03): исторические вызовы (слушатели task-/process-уровня, тесты)
     * продолжают компилироваться; {@code taskName} = {@code null} — task-/process-
     * уровневые события имени шага не несут (DEC-003). Для новых случаев
     * (node-level {@code STARTED}/{@code COMPLETED}) используйте канонический
     * 7-аргументный конструктор.
     */
    public TaskEventPayload(String processInstanceId, String taskId,
                            String taskDefinitionKey, TaskEvent eventType, Instant timestamp,
                            String businessKey) {
        this(processInstanceId, taskId, taskDefinitionKey, eventType, timestamp,
                businessKey, null);
    }
}
