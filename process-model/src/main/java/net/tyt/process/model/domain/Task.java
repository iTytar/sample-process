package net.tyt.process.model.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Задача (FR-01, design.md §5.1).
 *
 * <p>{@code id} генерируется приложением ({@link UUID#randomUUID()} в
 * конструкторе — ADR-002); {@code createdAt} присваивается системой.
 * Коллекция истории на сущности не отображается (ADR-002) — чтение
 * истории идёт через {@code TaskStateRepository} (design.md §5.4).
 */
@Entity
@Table(name = "task")
public class Task {

    @Id
    private UUID id;

    @Column(name = "name", nullable = false, length = 255)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "urgency", nullable = false, length = 16)
    private Urgency urgency;

    @Column(name = "assignee", length = 255)
    private String assignee;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** Для JPA. */
    protected Task() {
    }

    /**
     * Создаёт задачу с системным временем создания {@link Instant#now()}.
     */
    public Task(String name, Urgency urgency, String assignee) {
        this(name, urgency, assignee, Instant.now());
    }

    /**
     * Создаёт задачу с явным системным временем создания (передаёт
     * сервис из инжектированного {@code Clock}, design.md §9).
     */
    public Task(String name, Urgency urgency, String assignee, Instant createdAt) {
        this(UUID.randomUUID(), name, urgency, assignee, createdAt);
    }

    /**
     * Создаёт задачу с заданным id — полный зеркальный маппинг из DTO
     * (ADR-008: {@link #fromDto}) и отсоединённая ссылка на задачу
     * (только id) в {@code TaskState.fromDto}. Служебный: сервисы
     * сущности из него не сохраняют.
     */
    Task(UUID id, String name, Urgency urgency, String assignee, Instant createdAt) {
        this.id = id;
        this.name = name;
        this.urgency = urgency;
        this.assignee = assignee;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public Urgency getUrgency() {
        return urgency;
    }

    public String getAssignee() {
        return assignee;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    /**
     * Сущность → {@link net.tyt.process.model.dto.Task} (ADR-008):
     * полный маппинг всех 5 полей.
     */
    public net.tyt.process.model.dto.Task toDto() {
        return new net.tyt.process.model.dto.Task(
                id, name, urgency, assignee, createdAt);
    }

    /**
     * {@link net.tyt.process.model.dto.Task} → сущность (ADR-008):
     * полный зеркальный маппинг всех 5 полей ({@code id}/{@code createdAt}
     * зеркально).
     *
     * @param dto DTO (может быть {@code null})
     * @return сущность или {@code null} для {@code null}-входа
     */
    public static Task fromDto(net.tyt.process.model.dto.Task dto) {
        if (dto == null) {
            return null;
        }
        return new Task(dto.id(), dto.name(), dto.urgency(),
                dto.assignee(), dto.createdAt());
    }
}
