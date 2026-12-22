package net.tyt.process.model.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.UUID;

/**
 * Строка трекера активного (ожидающего) шага процесса (TASK-013, ADR-002
 * рев. 2, DEC-005 п.1) — таблица {@code process_step}.
 *
 * <p>Одна строка на {@code (processInstanceId, stepId)} (activity id =
 * {@code taskDefinitionKey}) со счётчиком {@code activeCount} (≥ 1 —
 * multi-instance/цикл, ADR-002). Заполняется событием
 * {@code STARTED} (добавляет/инкремент), снимается {@code COMPLETED}
 * (декремент, 0 → удаление), снимает всё {@code PROCESS_COMPLETED}.
 *
 * <p>Трекер — внутреннее свойство инстанса процесса (не задачи): целевой
 * шаг для клика (ADR-005) и «остаточный» шаг после {@code COMPLETED}
 * (ADR-006). {@code id} — UUID, генерируется приложением (конвенция
 * {@link Task}/{@link TaskState}).
 */
@Entity
@Table(name = "process_step",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_process_step_pi_step",
                columnNames = {"process_instance_id", "step_id"}),
        indexes = @Index(name = "ix_process_step_pi",
                columnList = "process_instance_id"))
public class ProcessStepEntity {

    @Id
    private UUID id;

    @Column(name = "process_instance_id", nullable = false, length = 64)
    private String processInstanceId;

    @Column(name = "step_id", nullable = false, length = 255)
    private String stepId;

    /** Последнее {@code taskName} из {@code STARTED}; {@code null} у узла без label. */
    @Column(name = "step_name", length = 255)
    private String stepName;

    /** Сколько экземпляров этого {@code stepId} одновременно активно (≥ 1). */
    @Column(name = "active_count", nullable = false)
    private int activeCount;

    /** Время <b>первого</b> {@code STARTED} — «первый по порядку старта» (ADR-005). */
    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Для JPA. */
    protected ProcessStepEntity() {
    }

    /**
     * Создаёт строку трекера с системным id и первым активным экземпляром.
     *
     * @param processInstanceId идентификатор инстанса процесса (обязательно)
     * @param stepId            activity id ({@code taskDefinitionKey}, обязательно)
     * @param stepName          имя узла (nullable — без label)
     * @param startedAt         время первого {@code STARTED} (из {@code Clock})
     */
    public ProcessStepEntity(String processInstanceId, String stepId, String stepName,
                       Instant startedAt) {
        this.id = UUID.randomUUID();
        this.processInstanceId = processInstanceId;
        this.stepId = stepId;
        this.stepName = stepName;
        this.activeCount = 1;
        this.startedAt = startedAt;
        this.updatedAt = startedAt;
    }

    public UUID getId() {
        return id;
    }

    public String getProcessInstanceId() {
        return processInstanceId;
    }

    public String getStepId() {
        return stepId;
    }

    public String getStepName() {
        return stepName;
    }

    public int getActiveCount() {
        return activeCount;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /**
     * Сущность → доменная модель {@link net.tyt.process.model.domain.ProcessStepTracker}
     * (TASK-014, ADR-003): все 7 полей зеркально.
     */
    public net.tyt.process.model.domain.ProcessStepTracker toDomain() {
        return new net.tyt.process.model.domain.ProcessStepTracker(
                id, processInstanceId, stepId, stepName,
                activeCount, startedAt, updatedAt);
    }

    /**
     * Доменная модель {@link net.tyt.process.model.domain.ProcessStepTracker}
     * → сущность (TASK-014, ADR-003): все 7 полей зеркально.
     *
     * @param domain доменная модель (может быть {@code null})
     * @return сущность или {@code null} для {@code null}-входа
     */
    public static ProcessStepEntity fromDomain(
            net.tyt.process.model.domain.ProcessStepTracker domain) {
        if (domain == null) {
            return null;
        }
        ProcessStepEntity entity = new ProcessStepEntity();
        entity.id = domain.id();
        entity.processInstanceId = domain.processInstanceId();
        entity.stepId = domain.stepId();
        entity.stepName = domain.stepName();
        entity.activeCount = domain.activeCount();
        entity.startedAt = domain.startedAt();
        entity.updatedAt = domain.updatedAt();
        return entity;
    }
}
