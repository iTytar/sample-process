package net.tyt.process.model.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import net.tyt.process.model.domain.Urgency;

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
public class TaskEntity {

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
    protected TaskEntity() {
    }

    /**
     * Создаёт задачу с явным системным временем создания (передаёт
     * сервис из инжектированного {@code Clock}, design.md §9).
     */
    public TaskEntity(String name, Urgency urgency, String assignee, Instant createdAt) {
        this(UUID.randomUUID(), name, urgency, assignee, createdAt);
    }

    /**
     * Создаёт задачу с заданным id — полный зеркальный маппинг из доменной
     * модели (TASK-014, ADR-003: {@link #fromDomain}) и отсоединённая ссылка
     * на задачу (только id) в {@code TaskStateEntity.fromDomain}. Служебный:
     * сервисы сущности из него не сохраняют.
     */
    TaskEntity(UUID id, String name, Urgency urgency, String assignee, Instant createdAt) {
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
     * Сущность → доменная модель {@link net.tyt.process.model.domain.Task}
     * (TASK-014, ADR-003): полный маппинг хранимых полей;
     * {@code acknoledged} — вычисляемое поле (зависит от истории состояний,
     * на сущность не хранится), поэтому возвращается как {@code null};
     * сервис, владеющий логикой, выставляет его через
     * {@code Task#withAcknoledged(boolean)}. {@code processKey}/
     * {@code processInstanceId} берутся из сущности (nullable-поля процесса).
     */
    public net.tyt.process.model.domain.Task toDomain() {
        return new net.tyt.process.model.domain.Task(
                id, name, urgency, assignee, createdAt,
                null, processKey, processInstanceId);
    }

    /**
     * Доменная модель {@link net.tyt.process.model.domain.Task} → сущность
     * (TASK-014, ADR-003): зеркальный маппинг хранимых полей;
     * {@code acknoledged} игнорируется (системное, не хранится);
     * {@code processKey}/{@code processInstanceId} из доменной модели
     * не переносятся (системные/внешние поля — пишутся только синхронной
     * обратной связью).
     *
     * @param domain доменная модель (может быть {@code null})
     * @return сущность или {@code null} для {@code null}-входа
     */
    public static TaskEntity fromDomain(net.tyt.process.model.domain.Task domain) {
        if (domain == null) {
            return null;
        }
        return new TaskEntity(domain.id(), domain.name(), domain.urgency(),
                domain.assignee(), domain.createdAt());
    }
}
