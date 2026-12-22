package net.tyt.process.model.domain;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Состояние задачи как шаг процесса (TASK-013, ADR-006): единый тип
 * {@code {id, name}} на всех этапах жизненного цикла задачи — в унисон с
 * DTO {@code ProcessStep{id, name}} движка из TASK-012 (DEC-005 п.1).
 *
 * <p>Используется в {@link TaskState#state()} (вход {@code PUT /state} и
 * выход GET-эндпоинтов) и как тело запроса к движку
 * ({@code client/ProcessEngineClient}, ADR-001).
 *
 * <p>На входе {@code PUT /state}: {@code id} опционален
 * ({@code null} → запись legacy-формы, не кликабельна), {@code name}
 * обязателен 1..100. В выходных DTO {@code id} может быть {@code null}
 * (legacy-записи/ручная смена без id); {@code name} — всегда непусто.
 *
 * @param id   id состояния: activity id ({@code taskDefinitionKey}) для
 *             процессных шагов; системные id
 *             ({@code initial}/{@code undefined}/{@code completed}/
 *             {@code unknown}, ADR-006 §1) для не-шаговых; nullable
 * @param name имя состояния (текст отображения) — обязательно, 1..100
 */
public record ProcessStep(
        @Size(max = 255, message = "длина не должна превышать 255 символов")
        String id,
        @NotBlank(message = "не может быть пустым")
        @Size(max = 100, message = "длина не должна превышать 100 символов")
        String name) {
}
