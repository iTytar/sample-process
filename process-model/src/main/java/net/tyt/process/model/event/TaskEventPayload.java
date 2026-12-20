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
 * <p><b>Поле {@code taskStatus} удалено (ревизия round-03, DEC-015, ADR-014):</b>
 * источник состояния задачи — имя шага {@code taskName}, а не технический
 * processVariable {@code taskStatus}. Старые события, пришедшие с неизвестным
 * ключом {@code taskStatus}, десериализуются корректно: Jackson игнорирует
 * неизвестное поле (read-compat сохранён, ADR-014 §«Обратная совместимость»).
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
 * @param taskName          имя BPMN-узла (node-level, TASK-010, DEC-002/005, зеркало
 *                          контракта движка); заполняется движком из
 *                          {@code getCurrentActivityName()} (fallback
 *                          {@code taskDefinitionKey}). Несут только node-уровневые
 *                          события ({@code STARTED}/{@code COMPLETED}); для
 *                          {@code TASK_CREATED}/{@code TASK_COMPLETED}/
 *                          {@code PROCESS_COMPLETED} — {@code null} (DEC-003).
 *                          Используется как текст состояния только для node-level
 *                          {@code STARTED} (DEC-006, вариант B)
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
     * Обратно-совместимый конструктор без {@code taskName} (TASK-010, DEC-005/
     * ADR-011, NFR-03): исторические вызовы (в т.ч. интеграционные тесты, зона
     * тестировщика) продолжают компилироваться; {@code taskName} = {@code null} —
     * task-/process-уровень имени шага не несёт (DEC-003). Для новых случаев
     * (node-level {@code STARTED}/{@code COMPLETED}) используйте канонический
     * 7-аргументный конструктор.
     */
    public TaskEventPayload(String processInstanceId, String taskId, String taskDefinitionKey,
                            String eventType, Instant timestamp, String businessKey) {
        this(processInstanceId, taskId, taskDefinitionKey, eventType, timestamp,
                businessKey, null);
    }
}
