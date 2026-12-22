package net.tyt.process.model.jpa;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import net.tyt.process.model.domain.ProcessStep;
import net.tyt.process.model.domain.TaskState;
import net.tyt.process.model.domain.Urgency;
import org.junit.jupiter.api.Test;

/**
 * Unit-тесты конвертации {@code toDomain()}/{@code fromDomain(...)}
 * сущности {@link TaskStateEntity} (TASK-014, FR-02, ADR-003; round-trip —
 * AC-02): без Spring-контекста.
 *
 * <p>Семантика (ADR-003): {@code sourceEventId} — persistence-only (Kafka-
 * дедупликация) — в доменную модель не переносится (round-trip сохраняет
 * все поля <b>доменной</b> модели); {@code taskId = task.getId()} без
 * инициализации lazy-ссылки.
 */
class TaskStateEntityTest {

    private static final Instant NOW = Instant.parse("2026-12-01T11:30:00Z");

    @Test
    void toDomainMapsAllDomainFields() {
        TaskEntity task = detachedTask();
        TaskStateEntity entity = new TaskStateEntity(task, "stepA", "Шаг А", NOW, 2L);

        TaskState domain = entity.toDomain();

        assertThat(domain.id()).isEqualTo(entity.getId());
        assertThat(domain.taskId()).isEqualTo(task.getId());
        assertThat(domain.state().id()).isEqualTo("stepA");
        assertThat(domain.state().name()).isEqualTo("Шаг А");
        assertThat(domain.startedAt()).isEqualTo(NOW);
        assertThat(domain.seq()).isEqualTo(2L);
    }

    @Test
    void toDomainMapsSystemStateId() {
        TaskEntity task = detachedTask();
        TaskStateEntity entity = new TaskStateEntity(task, "initial", "СОЗДАНА", NOW, 1L);

        TaskState domain = entity.toDomain();

        assertThat(domain.state().id()).isEqualTo("initial");
        assertThat(domain.state().name()).isEqualTo("СОЗДАНА");
    }

    @Test
    void toDomainKeepsNullStateIdForLegacyRecords() {
        TaskEntity task = detachedTask();
        TaskStateEntity entity = new TaskStateEntity(task, null, "СОЗДАНА", NOW, 1L);

        TaskState domain = entity.toDomain();

        assertThat(domain.state().id()).isNull();
        assertThat(domain.state().name()).isEqualTo("СОЗДАНА");
    }

    @Test
    void sourceEventIdIsNotTransferredToDomain() {
        // ADR-003: sourceEventId — persistence-only (дедупликация),
        // в доменную модель не выводится
        TaskEntity task = detachedTask();
        TaskStateEntity entity = new TaskStateEntity(
                task, "unknown", "! TASK_CREATED", NOW, 2L, "evt-123");

        TaskState domain = entity.toDomain();

        assertThat(entity.getSourceEventId()).isEqualTo("evt-123");
        // доменная модель поля не содержит; round-trip его теряет —
        // задокументированное поведение (AC-02 формулируется как
        // «все поля доменной модели»)
        TaskStateEntity restored = TaskStateEntity.fromDomain(domain);
        assertThat(restored.getSourceEventId()).isNull();
    }

    @Test
    void roundTripPreservesAllDomainFields() {
        TaskStateEntity entity = new TaskStateEntity(
                detachedTask(), "stepB", "Ветка B", NOW, 3L);

        TaskStateEntity restored = TaskStateEntity.fromDomain(entity.toDomain());

        assertThat(restored.getId()).isEqualTo(entity.getId());
        assertThat(restored.getTask().getId()).isEqualTo(entity.getTask().getId());
        assertThat(restored.getStateId()).isEqualTo("stepB");
        assertThat(restored.getState()).isEqualTo("Ветка B");
        assertThat(restored.getStartedAt()).isEqualTo(NOW);
        assertThat(restored.getSeq()).isEqualTo(3L);
        assertThat(restored.toDomain()).isEqualTo(entity.toDomain());
    }

    @Test
    void roundTripPreservesNullStateId() {
        TaskStateEntity entity = new TaskStateEntity(
                detachedTask(), null, "В РАБОТЕ", NOW, 3L);

        TaskStateEntity restored = TaskStateEntity.fromDomain(entity.toDomain());

        assertThat(restored.getStateId()).isNull();
        assertThat(restored.toDomain()).isEqualTo(entity.toDomain());
    }

    @Test
    void fromDomainReturnsNullForNullDomain() {
        assertThat(TaskStateEntity.fromDomain(null)).isNull();
    }

    @Test
    void fromDomainBuildsDetachedTaskReferenceWithSameId() {
        UUID taskId = UUID.randomUUID();

        TaskStateEntity restored = TaskStateEntity.fromDomain(
                new TaskState(UUID.randomUUID(), taskId,
                        new ProcessStep("stepA", "Шаг А"), NOW, 1L));

        assertThat(restored.getTask()).isNotNull();
        assertThat(restored.getTask().getId()).isEqualTo(taskId);
        // отсоединённая ссылка: задан только id, остальные поля не заполнены
        assertThat(restored.getTask().getName()).isNull();
        assertThat(restored.getTask().getUrgency()).isNull();
        assertThat(restored.getTask().getAssignee()).isNull();
        assertThat(restored.getTask().getCreatedAt()).isNull();
    }

    @Test
    void toDomainOutputsTaskIdWithoutInitializingReference() {
        UUID taskId = UUID.randomUUID();
        TaskStateEntity entity = new TaskStateEntity(
                new TaskEntity(taskId, null, null, null, null),
                "initial", "СОЗДАНА", NOW, 1L);

        // ссылка TaskEntity — отсоединённая: toDomain выводит taskId,
        // не обращаясь к полям задачи (без инициализации lazy-ссылки)
        assertThat(entity.toDomain().taskId()).isEqualTo(taskId);
    }

    /** Отсоединённая (detached) сущность TaskEntity с заданным id — для тестов. */
    private static TaskEntity detachedTask() {
        return new TaskEntity(UUID.randomUUID(), "Задача", Urgency.LOW, null, NOW);
    }
}
