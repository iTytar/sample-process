package net.tyt.process.model.jpa;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import net.tyt.process.model.domain.ProcessStepTracker;
import org.junit.jupiter.api.Test;

/**
 * Unit-тесты конвертации {@code toDomain()}/{@code fromDomain(...)}
 * сущности {@link ProcessStepEntity} (TASK-014, FR-02, ADR-003;
 * round-trip — AC-02): без Spring-контекста. Все 7 полей — 1:1 с
 * доменным record {@link ProcessStepTracker}.
 */
class ProcessStepEntityTest {

    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final String PI = "pi-123";
    private static final String STEP_ID = "stepA";

    @Test
    void toDomainMapsAllSevenFields() {
        ProcessStepEntity entity = new ProcessStepEntity(PI, STEP_ID, "Шаг А", NOW);

        ProcessStepTracker domain = entity.toDomain();

        assertThat(domain.id()).isEqualTo(entity.getId());
        assertThat(domain.processInstanceId()).isEqualTo(PI);
        assertThat(domain.stepId()).isEqualTo(STEP_ID);
        assertThat(domain.stepName()).isEqualTo("Шаг А");
        assertThat(domain.activeCount()).isEqualTo(1);
        assertThat(domain.startedAt()).isEqualTo(NOW);
        assertThat(domain.updatedAt()).isEqualTo(NOW);
    }

    @Test
    void toDomainKeepsNullStepName() {
        // узел без label: stepName = null (R8)
        ProcessStepEntity entity = new ProcessStepEntity(PI, STEP_ID, null, NOW);

        ProcessStepTracker domain = entity.toDomain();

        assertThat(domain.stepName()).isNull();
    }

    @Test
    void roundTripPreservesAllDomainFields() {
        ProcessStepTracker domain = new ProcessStepTracker(
                UUID.randomUUID(), PI, STEP_ID, "Ветка B", 3,
                NOW, NOW.plusSeconds(7));

        // round-trip: domain → entity → domain (AC-02)
        ProcessStepEntity entity = ProcessStepEntity.fromDomain(domain);
        ProcessStepTracker restored = entity.toDomain();

        assertThat(restored).isEqualTo(domain);
    }

    @Test
    void fromDomainReturnsNullForNullDomain() {
        assertThat(ProcessStepEntity.fromDomain(null)).isNull();
    }

    @Test
    void fromDomainMirrorsAllSevenFields() {
        ProcessStepTracker domain = new ProcessStepTracker(
                UUID.randomUUID(), PI, STEP_ID, "Ветка B", 2,
                NOW, NOW.plusSeconds(7));

        ProcessStepEntity entity = ProcessStepEntity.fromDomain(domain);

        assertThat(entity.getId()).isEqualTo(domain.id());
        assertThat(entity.getProcessInstanceId()).isEqualTo(PI);
        assertThat(entity.getStepId()).isEqualTo(STEP_ID);
        assertThat(entity.getStepName()).isEqualTo("Ветка B");
        assertThat(entity.getActiveCount()).isEqualTo(2);
        assertThat(entity.getStartedAt()).isEqualTo(NOW);
        assertThat(entity.getUpdatedAt()).isEqualTo(NOW.plusSeconds(7));
    }
}
