package net.tyt.process.common.event;

import java.time.Instant;

/**
 * Данные события CloudEvents — член {@code data} сообщения topic
 * {@code task-events} (общий контракт продюсера process-engine и потребителя
 * process-model, TASK-014, ADR-002).
 *
 * <p>Поле {@code eventType} — {@link String} (ADR-004): движок сериализует
 * свой enum {@code TaskEvent} по имени ({@code "STARTED"} и т.п.), потребитель
 * работает со строками (неизвестный тип → состояние {@code unknown}, без
 * parse-ошибки и бесконечного ретрая).
 *
 * @param processInstanceId идентификатор процесса (execution)
 * @param taskId            идентификатор Camunda-задачи; {@code null} на node-уровне
 *                          (STARTED/COMPLETED/PROCESS_COMPLETED), не-null на task-уровне
 *                          (TASK_CREATED/TASK_COMPLETED)
 * @param taskDefinitionKey ключ (id) task-узла BPMN
 * @param eventType         тип события: {@code STARTED}|{@code COMPLETED}|
 *                          {@code TASK_CREATED}|{@code TASK_COMPLETED}|
 *                          {@code PROCESS_COMPLETED}
 * @param timestamp         момент публикации, ISO-8601 UTC (Z)
 * @param businessKey       бизнес-ключ процесса == id доменной задачи (ADR-002);
 *                          {@code null} для процессов, запущенных без задачи
 * @param taskName          имя BPMN-узла (node-level); заполняется движком из
 *                          {@code getCurrentActivityName()} (fallback
 *                          {@code taskDefinitionKey}); {@code null} для
 *                          task-/process-уровневых событий
 */
public record TaskEventPayload(
        String processInstanceId,
        String taskId,
        String taskDefinitionKey,
        String eventType,
        Instant timestamp,
        String businessKey,
        String taskName) {

    /**
     * Обратно-совместимый конструктор без {@code taskName}: исторические
     * вызовы (в т.ч. интеграционные тесты) продолжают компилироваться;
     * {@code taskName} = {@code null} — task-/process-уровень имени шага
     * не несёт. Для node-level {@code STARTED}/{@code COMPLETED} используйте
     * канонический 7-аргументный конструктор.
     */
    public TaskEventPayload(String processInstanceId, String taskId, String taskDefinitionKey,
                            String eventType, Instant timestamp, String businessKey) {
        this(processInstanceId, taskId, taskDefinitionKey, eventType, timestamp,
                businessKey, null);
    }
}
