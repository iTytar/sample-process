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

    /**
     * Идентификатор запущенного инстанса процесса (Camunda) — nullable (ADR-007,
     * ревизия 2, DEC-010): {@code null} до запуска; устанавливается обратной
     * связью {@code POST /api/v1/tasks/{id}/process} и (резервно) потребителем.
     * Основание защиты от повторного запуска (AC-08) и резервной корреляции (AC-04).
     */
    @Column(name = "process_instance_id", length = 64)
    private String processInstanceId;

    /**
     * Ключ определения запущенного процесса — nullable (ADR-007, ревизия 2).
     * Приходит только синхронной обратной связью; в событии движка отсутствует,
     * поэтому в резервном сценарии остаётся {@code null}.
     */
    @Column(name = "process_key", length = 255)
    private String processKey;

    /** Для JPA. */
    protected Task() {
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

    public String getProcessInstanceId() {
        return processInstanceId;
    }

    public String getProcessKey() {
        return processKey;
    }

    /**
     * Устанавливает идентификатор инстанса процесса (ADR-007, ревизия 2):
     * пишется синхронной обратной связью {@code associateProcess} и (резервно)
     * потребителем. {@code null} не сбрасывает ранее записанный идентификатор
     * (защита AC-08: после запуска задача не перезапускаема).
     */
    public void setProcessInstanceId(String processInstanceId) {
        this.processInstanceId = processInstanceId;
    }

    /**
     * Устанавливает ключ определения процесса (ADR-007, ревизия 2): пишется
     * только синхронной обратной связью {@code associateProcess}.
     */
    public void setProcessKey(String processKey) {
        this.processKey = processKey;
    }

    /**
     * Сущность → {@link net.tyt.process.model.dto.Task} (ADR-008):
     * полный маппинг всех полей; {@code acknoledged} (переименован из
     * {@code launchable} — DEC-006, TASK-013) — внешнее (вычисляется
     * в сервисе из текущего состояния по {@code state.id == "initial"}
     * и {@code processInstanceId}, ADR-006 §4/ADR-007/DEC-010), поэтому
     * передаётся аргументом. {@code processKey}/{@code processInstanceId}
     * берутся из сущности (nullable-поля процесса, ревизия 2).
     */
    public net.tyt.process.model.dto.Task toDto(boolean acknoledged) {
        return new net.tyt.process.model.dto.Task(
                id, name, urgency, assignee, createdAt, acknoledged,
                processKey, processInstanceId);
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
