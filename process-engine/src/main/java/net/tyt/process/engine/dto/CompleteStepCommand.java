package net.tyt.process.engine.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * Сообщение входного Kafka-топика {@code step-completions} «закончить шаг»
 * (TASK-012, ADR-003 рев. 2, DEC-008 п.3) — plain JSON (команда, не CloudEvent):
 *
 * <pre>
 * { "processInstanceId": "12345",
 *   "step": { "id": "sampleTask", "name": "Sample auto task (demo)" },
 *   "comment": "..." }
 * </pre>
 *
 * <p>{@code processInstanceId} и {@code step.id} обязательны; {@code step.name} —
 * опционален (информационный); {@code comment} — опционален, не персистится.
 * Неизвестные поля игнорируются. Невалидное сообщение (parse-ошибка или blank
 * {@code processInstanceId}/{@code step}/{@code step.id}) — WARN + не ack (ADR-003).
 *
 * <p>Неизвестные поля JSON игнорируются (Jackson 3: по умолчанию, см.
 * {@link ProcessStep}).
 *
 * @param processInstanceId идентификатор активного инстанса процесса — обязателен
 * @param step              шаг (activity id — ключ корреляции) — обязателен
 * @param comment           опциональный комментарий
 */
public record CompleteStepCommand(
        @NotBlank String processInstanceId,
        @NotNull @Valid ProcessStep step,
        String comment) {
}
