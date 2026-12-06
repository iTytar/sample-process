package net.tyt.process.engine.event;

import java.time.Instant;

/**
 * Данные события CloudEvents (design.md §9.2, DEC-009, DEC-018; пересмотр DEC-012).
 *
 * <p>Соответствует члену {@code data} CloudEvents-сообщения: поля
 * {@code processInstanceId}, {@code taskId}, {@code taskDefinitionKey},
 * {@code eventType} (STARTED|COMPLETED|TASK_CREATED|TASK_COMPLETED), {@code timestamp}.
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
 * @param taskStatus        processVariable {@code taskStatus} — <b>источник состояния
 *                          задачи</b> (ADR-009, TASK-008 ревизия 3, DEC-012); исходное
 *                          значение задаёт сам процесс; {@code null}, если переменная
 *                          не установлена (тогда потребитель применяет fallback
 *                          {@code "! " + taskDefinitionKey} / «ЗАВЕРШЕНО»)
 */
public record TaskEventPayload(
        String processInstanceId,
        String taskId,
        String taskDefinitionKey,
        TaskEvent eventType,
        Instant timestamp,
        String businessKey,
        String taskStatus) {
}
