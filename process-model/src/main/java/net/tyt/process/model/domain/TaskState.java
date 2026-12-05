package net.tyt.process.model.domain;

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
 * {@code TaskStateHistory} — переименована, DEC-014).
 *
 * <p>История append-only: записи только добавляются (ADR-002).
 * {@code id} — UUID, генерируется приложением ({@link UUID#randomUUID()}
 * в конструкторе, ADR-006). Порядок записей задаёт служебная
 * последовательность {@code seq} на задачу (ADR-006): начальная запись —
 * {@code seq = 1}, последующие — {@code max(seq) + 1}; уникальность —
 * ограничение {@code UNIQUE (task_id, seq)}. {@code startedAt} — время
 * наступления события, не часть порядка.
 */
@Entity
@Table(name = "task_state",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_task_state_task_seq",
                columnNames = {"task_id", "seq"}))
public class TaskState {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "task_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Task task;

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
    protected TaskState() {
    }

    /**
     * Создаёт запись состояния с системным id ({@link UUID#randomUUID()},
     * ADR-006).
     *
     * @param task      задача-владелец (FK, обязательная)
     * @param state     состояние — открытое множество строк, 1..100 (DEC-005)
     * @param startedAt время наступления события (система, из {@code Clock})
     * @param seq       порядковый номер на задачу (ADR-006)
     */
    public TaskState(Task task, String state, Instant startedAt, Long seq) {
        this(task, state, startedAt, seq, null);
    }

    /**
     * Создаёт запись состояния с системным id и идентификатором события
     * (ADR-004, TASK-008): используется при применении события движка.
     *
     * @param task          задача-владелец (FK, обязательная)
     * @param state         состояние — открытое множество строк, 1..100 (DEC-005)
     * @param startedAt     время наступления события (система, из {@code Clock})
     * @param seq           порядковый номер на задачу (ADR-006)
     * @param sourceEventId id CloudEvents-события, породившего запись (nullable)
     */
    public TaskState(Task task, String state, Instant startedAt, Long seq,
                     String sourceEventId) {
        this.id = UUID.randomUUID();
        this.task = task;
        this.state = state;
        this.startedAt = startedAt;
        this.seq = seq;
        this.sourceEventId = sourceEventId;
    }

    public UUID getId() {
        return id;
    }

    public Task getTask() {
        return task;
    }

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
     * Сущность → {@link net.tyt.process.model.dto.TaskState} (ADR-008):
     * полный маппинг, {@code taskId = task.getId()} без инициализации
     * lazy-ссылки.
     */
    public net.tyt.process.model.dto.TaskState toDto() {
        return new net.tyt.process.model.dto.TaskState(
                id, task.getId(), state, startedAt, seq);
    }

    /**
     * {@link net.tyt.process.model.dto.TaskState} → сущность (ADR-008):
     * полный зеркальный маппинг; ссылку {@code Task} строит отсоединённой,
     * с заданным только {@code id} (достаточно для FK-ключа).
     * Сущности из {@code fromDto} сервисом напрямую не сохраняются.
     *
     * @param dto DTO (может быть {@code null})
     * @return сущность или {@code null} для {@code null}-входа
     */
    public static TaskState fromDto(net.tyt.process.model.dto.TaskState dto) {
        if (dto == null) {
            return null;
        }
        TaskState entity = new TaskState();
        entity.id = dto.id();
        entity.task = new Task(dto.taskId(), null, null, null, null);
        entity.state = dto.state();
        entity.startedAt = dto.startedAt();
        entity.seq = dto.seq();
        return entity;
    }
}
