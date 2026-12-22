package net.tyt.process.model.jpa;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import net.tyt.process.model.domain.Task;
import net.tyt.process.model.domain.Urgency;
import org.junit.jupiter.api.Test;

/**
 * Unit-тесты конвертации {@code toDomain()}/{@code fromDomain(...)}
 * сущности {@link TaskEntity} (TASK-014, FR-02, ADR-003; round-trip — AC-02):
 * без Spring-контекста.
 *
 * <p>Семантика (ADR-003): {@code acknoledged} — вычисляемое поле (сущность
 * не хранит) → {@code toDomain()} возвращает {@code null}, сервис выставляет
 * флаг через {@link Task#withAcknoledged(boolean)}; {@code processKey}/
 * {@code processInstanceId} в {@code fromDomain} не переносятся (системные/
 * внешние поля — пишутся только синхронной обратной связью).
 */
class TaskEntityTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    @Test
    void toDomainMapsAllStoredFieldsAndNullAcknoledged() {
        TaskEntity entity = new TaskEntity(
                UUID.randomUUID(), "Мигрировать сервис", Urgency.HIGH,
                "ivan.petrov", NOW);
        entity.setProcessKey("sampleProcess");
        entity.setProcessInstanceId("9f8fad5b-0000-0000-0000-000000000000");

        Task domain = entity.toDomain();

        assertThat(domain.id()).isEqualTo(entity.getId());
        assertThat(domain.name()).isEqualTo("Мигрировать сервис");
        assertThat(domain.urgency()).isEqualTo(Urgency.HIGH);
        assertThat(domain.assignee()).isEqualTo("ivan.petrov");
        assertThat(domain.createdAt()).isEqualTo(NOW);
        // acknoledged — вычисляемое (ADR-003): toDomain возвращает null,
        // сервис выставляет через withAcknoledged(...)
        assertThat(domain.acknoledged()).isNull();
        assertThat(domain.processKey()).isEqualTo("sampleProcess");
        assertThat(domain.processInstanceId()).isEqualTo("9f8fad5b-0000-0000-0000-000000000000");
    }

    @Test
    void toDomainKeepsNullProcessFieldsWhenNotAssociated() {
        TaskEntity entity = new TaskEntity("Задача", Urgency.LOW, null, NOW);

        Task domain = entity.toDomain();

        assertThat(domain.processKey()).isNull();
        assertThat(domain.processInstanceId()).isNull();
        assertThat(domain.assignee()).isNull();
    }

    @Test
    void withAcknoledgedSetsDerivedFlagOnCopy() {
        TaskEntity entity = new TaskEntity("Задача", Urgency.LOW, null, NOW);

        Task domain = entity.toDomain();

        assertThat(domain.acknoledged()).isNull();
        assertThat(domain.withAcknoledged(true).acknoledged()).isTrue();
        assertThat(domain.withAcknoledged(false).acknoledged()).isFalse();
        // исходный record не мутируется
        assertThat(domain.acknoledged()).isNull();
    }

    @Test
    void roundTripPreservesAllStoredFields() {
        TaskEntity entity = new TaskEntity(
                UUID.randomUUID(), "Мигрировать сервис", Urgency.MEDIUM,
                "ivan.petrov", NOW);

        TaskEntity restored = TaskEntity.fromDomain(entity.toDomain());

        // round-trip entity → domain → entity сохраняет все поля доменной
        // модели (AC-02)
        assertThat(restored.getId()).isEqualTo(entity.getId());
        assertThat(restored.getName()).isEqualTo(entity.getName());
        assertThat(restored.getUrgency()).isEqualTo(entity.getUrgency());
        assertThat(restored.getAssignee()).isEqualTo(entity.getAssignee());
        assertThat(restored.getCreatedAt()).isEqualTo(entity.getCreatedAt());
        assertThat(restored.toDomain()).isEqualTo(entity.toDomain());
    }

    @Test
    void roundTripWithNullAssignee() {
        TaskEntity entity = new TaskEntity("Задача", Urgency.LOW, null, NOW);

        TaskEntity restored = TaskEntity.fromDomain(entity.toDomain());

        assertThat(restored.getAssignee()).isNull();
        assertThat(restored.toDomain()).isEqualTo(entity.toDomain());
    }

    @Test
    void fromDomainReturnsNullForNullDomain() {
        assertThat(TaskEntity.fromDomain(null)).isNull();
    }

    @Test
    void fromDomainIgnoresAcknoledgedAndProcessFields() {
        // acknoledged — системное (ADR-003), process-поля — внешние
        // (ADR-007): из доменной модели в сущность не переносятся
        Task domain = new Task(UUID.randomUUID(), "Задача", Urgency.LOW, null,
                NOW, true, "sampleProcess",
                "9f8fad5b-0000-0000-0000-000000000000");

        TaskEntity entity = TaskEntity.fromDomain(domain);

        assertThat(entity.getId()).isEqualTo(domain.id());
        assertThat(entity.getName()).isEqualTo(domain.name());
        assertThat(entity.getUrgency()).isEqualTo(domain.urgency());
        assertThat(entity.getAssignee()).isEqualTo(domain.assignee());
        assertThat(entity.getCreatedAt()).isEqualTo(domain.createdAt());
        assertThat(entity.getProcessKey()).isNull();
        assertThat(entity.getProcessInstanceId()).isNull();
    }
}
