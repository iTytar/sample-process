package net.tyt.process.engine.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Идентификатор шага (TASK-012, DEC-008 п.3): контракт REST
 * ({@link CompleteStepRequest}) и Kafka ({@link CompleteStepCommand}).
 *
 * <p>Симметрия с «шагом начат» ({@code task-events} node-level {@code STARTED},
 * design §5.4): {@code id} ↔ {@code taskDefinitionKey} (= activity id из моделлера —
 * <b>ключ корреляции</b>, DEC-008 п.2); {@code name} ↔ {@code taskName}
 * (информационный — мягкая сверка, design §5.3).
 *
 * <p>Неизвестные поля JSON игнорируются (по замыслу design §4.1
 * {@code @JsonIgnoreProperties(ignoreUnknown = true)}; Jackson 3 (Boot 4) удалил
 * эту аннотацию — поведение по умолчанию {@code StreamReadFeature.IGNORE_UNDEFINED}
 * включено, конвенция проекта: {@code process-model/CloudEvent} без аннотации).
 *
 * @param id   id узла BPMN (activity id / {@code taskDefinitionKey}) — обязателен
 * @param name имя узла (label) — опционально; mismatch с именем найденной задачи →
 *             WARN-лог, завершение не блокируется (design §5.3)
 */
public record ProcessStep(
        @NotBlank @Size(max = 255) String id,
        @Size(max = 512) String name) {
}
