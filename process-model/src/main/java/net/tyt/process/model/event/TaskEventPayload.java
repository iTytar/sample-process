package net.tyt.process.model.event;

import java.time.Instant;

/**
 * Данные события CloudEvents (зеркало контракта движка, TASK-008/ADR-004).
 *
 * <p>Независимый модуль (ADR-004 TASK-003/002: межмодульных
 * {@code net.tyt.process} зависимостей нет) — контракт повторён, а не
 * импортирован из process-engine. Соответствует члену {@code data}
 * CloudEvents-сообщения, публикуемого движком в topic {@code task-events}.
 *
 * @param processInstanceId идентификатор процесса (execution)
 * @param taskId            идентификатор Camunda-задачи; {@code null} на node-уровне
 *                          (STARTED/COMPLETED/PROCESS_COMPLETED), не-null на task-уровне
 * @param taskDefinitionKey ключ (id) task-узла BPMN
 * @param eventType         тип события: {@code STARTED}|{@code COMPLETED}|
 *                          {@code TASK_CREATED}|{@code TASK_COMPLETED}|{@code PROCESS_COMPLETED}
 * @param timestamp         момент публикации, ISO-8601 UTC (Z)
 * @param businessKey       бизнес-ключ процесса == id доменной задачи (ADR-002);
 *                          {@code null} для процессов, запущенных без задачи
 * @param taskStatus        processVariable {@code taskStatus} — <b>источник состояния
 *                          задачи</b> (ADR-009, ревизия 3, DEC-012); {@code null}/пусто,
 *                          если переменная не задана (тогда — fallback {@code "! " +
 *                          taskDefinitionKey} / «ЗАВЕРШЕНО»)
 */
public record TaskEventPayload(
        String processInstanceId,
        String taskId,
        String taskDefinitionKey,
        String eventType,
        Instant timestamp,
        String businessKey,
        String taskStatus) {

    /**
     * Обратно-совместимый конструктор без {@code taskStatus} (ревизия 3, DEC-015/
     * ADR-009): исторические вызовы (в т.ч. интеграционные тесты, зона тестировщика)
     * продолжают компилироваться; {@code taskStatus} = {@code null} → потребитель
     * применит fallback. Для новых случаев используйте канонический 7-аргументный
     * конструктор.
     */
    public TaskEventPayload(String processInstanceId, String taskId, String taskDefinitionKey,
                            String eventType, Instant timestamp, String businessKey) {
        this(processInstanceId, taskId, taskDefinitionKey, eventType, timestamp,
                businessKey, null);
    }
}
