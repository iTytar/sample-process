package net.tyt.process.model.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Instant;
import java.util.UUID;

/**
 * Запись состояния задачи (FR-02, design.md §5.2; round-01:
 * {@code TaskStateHistory} — переименована, DEC-014; TASK-013, ADR-006:
 * состояние — единый тип {@code ProcessStep{id, name}}).
 *
 * <p>История append-only: записи только добавляются (ADR-002).
 * {@code id} — UUID, генерируется приложением ({@link UUID#randomUUID()}
 * в конструкторе, ADR-006). Порядок записей задаёт служебная
 * последовательность {@code seq} на задачу (ADR-006): начальная запись —
 * {@code seq = 1}, последующие — {@code max(seq) + 1}; уникальность —
 * ограничение {@code UNIQUE (task_id, seq)}. {@code startedAt} — время
 * наступления события, не часть порядка.
 *
 * <p><b>TASK-013 (ADR-006 §2):</b> колонка {@code state} (VARCHAR(100))
 * хранит <b>name</b> состояния (имя для отображения); новая колонка
 * {@code state_id} (VARCHAR(255), nullable) — <b>id</b> состояния:
 * activity id ({@code taskDefinitionKey}) для процессных шагов, системные
 * id ({@code initial}/{@code undefined}/{@code completed}/{@code unknown},
 * ADR-006 §1) для не-шаговых; {@code null} — legacy-записи (старые строки
 * без колонки) и ручная смена {@code PUT /state} без {@code id}
 * (не кликабельны, не acknoledged, R12).
 */
@Entity
@Table(name = "task_state",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_task_state_task_seq",
                columnNames = {"task_id", "seq"}))
public class TaskStateEntity {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "task_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private TaskEntity task;

    /** Id состояния: activity id / системный id / {@code null} (legacy). */
    @Column(name = "state_id", length = 255)
    private String stateId;

    /** Name состояния (текст отображения, 1..100). */
    @Column(name = "state", nullable = false, length = 100)
    private String state;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "seq", nullable = false)
    private Long seq;

    /**
     * Идентификатор события движка (CloudEvent {@code id}), породившего запись
     * состояния — дедупликация при повторной доставке (ADR-004, TASK-008).
     * {@code null} для записей, созданных не из события движка (создание/ручная
     * смена). В DTO не выводится (контракт задач без изменений, NFR-05).
     */
    @Column(name = "source_event_id", length = 64)
    private String sourceEventId;

    /** Для JPA. */
    protected TaskStateEntity() {
    }

    /**
     * Создаёт запись состояния с системным id и id состояния.
     *
     * @param task      задача-владелец (FK, обязательная)
     * @param stateId   id состояния (activity id / системный id; nullable)
     * @param state     name состояния (текст отображения, 1..100)
     * @param startedAt время наступления события (система, из {@code Clock})
     * @param seq       порядковый номер на задачу (ADR-006)
     */
    public TaskStateEntity(TaskEntity task, String stateId, String state, Instant startedAt,
                     Long seq) {
        this(task, stateId, state, startedAt, seq, null);
    }

    /**
     * Создаёт запись состояния с системным id, id состояния и идентификатором
     * события (ADR-004, TASK-008): используется при применении события движка.
     *
     * @param task          задача-владелец (FK, обязательная)
     * @param stateId       id состояния (activity id / системный id; nullable)
     * @param state         name состояния (текст отображения, 1..100)
     * @param startedAt     время наступления события (система, из {@code Clock})
     * @param seq           порядковый номер на задачу (ADR-006)
     * @param sourceEventId id CloudEvents-события, породившего запись (nullable)
     */
    public TaskStateEntity(TaskEntity task, String stateId, String state, Instant startedAt,
                     Long seq, String sourceEventId) {
        this.id = UUID.randomUUID();
        this.task = task;
        this.stateId = stateId;
        this.state = state;
        this.startedAt = startedAt;
        this.seq = seq;
        this.sourceEventId = sourceEventId;
    }

    public UUID getId() {
        return id;
    }

    public TaskEntity getTask() {
        return task;
    }

    /** Id состояния (nullable — legacy-записи/ручная смена без id). */
    public String getStateId() {
        return stateId;
    }

    /** Name состояния (текст отображения). */
    public String getState() {
        return state;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Long getSeq() {
        return seq;
    }

    public String getSourceEventId() {
        return sourceEventId;
    }

    /**
     * Сущность → доменная модель {@link net.tyt.process.model.domain.TaskState}
     * (TASK-014, ADR-003; TASK-013, ADR-006: {@code state} —
     * {@code ProcessStep{id, name}}): полный маппинг доменных полей,
     * {@code taskId = task.getId()} без инициализации lazy-ссылки.
     * {@code sourceEventId} — persistence-only (Kafka-дедупликация),
     * в доменную модель не переносится.
     */
    public net.tyt.process.model.domain.TaskState toDomain() {
        return new net.tyt.process.model.domain.TaskState(
                id, task.getId(),
                new net.tyt.process.model.domain.ProcessStep(stateId, state),
                startedAt, seq);
    }

    /**
     * Доменная модель {@link net.tyt.process.model.domain.TaskState} →
     * сущность (TASK-014, ADR-003): полный зеркальный маппинг
     * ({@code state} → {@code stateId} + {@code state}); ссылку
     * {@code TaskEntity} строит отсоединённой, с заданным только
     * {@code id} (достаточно для FK-ключа). {@code sourceEventId}
     * остаётся {@code null} (persistence-only, ADR-003).
     * Сущности из {@code fromDomain} сервисом напрямую не сохраняются.
     *
     * @param domain доменная модель (может быть {@code null})
     * @return сущность или {@code null} для {@code null}-входа
     */
    public static TaskStateEntity fromDomain(net.tyt.process.model.domain.TaskState domain) {
        if (domain == null) {
            return null;
        }
        TaskStateEntity entity = new TaskStateEntity();
        entity.id = domain.id();
        entity.task = new TaskEntity(domain.taskId(), null, null, null, null);
        entity.stateId = domain.state().id();
        entity.state = domain.state().name();
        entity.startedAt = domain.startedAt();
        entity.seq = domain.seq();
        return entity;
    }
}
