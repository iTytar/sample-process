package net.tyt.process.model.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Запись истории состояний задачи (FR-02, design.md §5.2).
 *
 * <p>История append-only: записи только добавляются (ADR-002).
 * {@code id} — identity: порядок вставки = порядок {@code id}
 * (ADR-002, design.md §5.3).
 */
@Entity
@Table(name = "task_state_history")
public class TaskStateHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "task_id", nullable = false)
    private UUID taskId;

    @Column(name = "state", nullable = false, length = 100)
    private String state;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    /** Для JPA. */
    protected TaskStateHistory() {
    }

    public TaskStateHistory(UUID taskId, String state, Instant startedAt) {
        this.taskId = taskId;
        this.state = state;
        this.startedAt = startedAt;
    }

    public Long getId() {
        return id;
    }

    public UUID getTaskId() {
        return taskId;
    }

    public String getState() {
        return state;
    }

    public Instant getStartedAt() {
        return startedAt;
    }
}
