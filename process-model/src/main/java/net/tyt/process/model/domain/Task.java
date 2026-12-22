package net.tyt.process.model.domain;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

/**
 * DTO задачи — ровно 2 DTO, по одному на сущность (ADR-008, design.md §7.2).
 * Тело POST /api/v1/tasks (вход) и GET/POST /api/v1/tasks/{id} (выход).
 *
 * <p>Системные поля: {@code id} (генерируется доменом) и
 * {@code createdAt} (из {@code Clock}) — ограничений на входе не имеют,
 * при создании из тела запроса игнорируются (§7.2).
 *
 * @param id        идентификатор задачи, UUID (система)
 * @param name      название задачи — обязательно, 1..255 (FR-01)
 * @param urgency   срочность — обязательна; LOW/MEDIUM/HIGH/CRITICAL (DEC-003);
 *                  невалидное значение в JSON → 400 (design.md §7.3)
 * @param assignee  исполнитель — опционально, 0..255, {@code null} допустим (DEC-009)
 * @param createdAt момент создания, ISO-8601 UTC (система, ADR-003)
 * @param acknoledged признак «задача в начальном состоянии и процесс не запущен»
 *                   (переименован из {@code launchable} — DEC-006, TASK-013:
 *                   чистое переименование, логика без изменений, ADR-006 §4):
 *                   вычисляется в process-model как
 *                   {@code state.id == "initial" && processInstanceId == null};
 *                   системное, на входе POST /api/v1/tasks не участвует
 *                   (игнорируется, §7.2). Boxed {@link Boolean}
 *                   (DEC-009): при отсутствии поля в теле запроса —
 *                   {@code null}, и Jackson 3 не падает на {@code null → boolean};
 *                   в ответе всегда {@code true}/{@code false}.
 * @param processKey ключ определения запущенного процесса — nullable; {@code null}
 *                   до запуска (AC-10); системное/внешнее, на входе
 *                   POST /api/v1/tasks не участвует (ADR-007, ревизия 2)
 * @param processInstanceId идентификатор запущенного инстанса процесса —
 *                   nullable; {@code null} до запуска (AC-08/AC-10);
 *                   системное/внешнее, на входе POST /api/v1/tasks не участвует
 *                   (ADR-007, ревизия 2)
 */
public record Task(
        UUID id,
        @NotBlank(message = "не может быть пустым")
        @Size(max = 255, message = "длина не должна превышать 255 символов")
        String name,
        @NotNull(message = "не может отсутствовать")
        Urgency urgency,
        @Size(max = 255, message = "длина не должна превышать 255 символов")
        String assignee,
        Instant createdAt,
        Boolean acknoledged,
        String processKey,
        String processInstanceId) {

    /**
     * Возвращает копию record с выставленным признаком {@code acknoledged}
     * (TASK-014, ADR-003): флаг — вычисляемое поле (сущность его не хранит),
     * сервис, владеющий логикой, формирует итоговый record через этот метод
     * после {@code jpa.TaskEntity#toDomain()} (возвращает
     * {@code acknoledged = null}).
     *
     * @param acknoledged признак «задача в начальном состоянии и процесс не
     *                    запущен» ({@code state.id == "initial" &&
     *                    processInstanceId == null}, ADR-006 §4)
     * @return копия этого record с заданным флагом (прочие поля без изменений)
     */
    public Task withAcknoledged(boolean acknoledged) {
        return new Task(id, name, urgency, assignee, createdAt,
                acknoledged, processKey, processInstanceId);
    }
}
