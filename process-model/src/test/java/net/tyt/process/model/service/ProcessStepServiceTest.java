package net.tyt.process.model.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import net.tyt.process.model.jpa.ProcessStepEntity;
import net.tyt.process.model.repository.ProcessStepRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Unit-тесты {@link ProcessStepService} (TASK-013, T-02, ADR-002 рев. 2):
 * insert/инкремент/декремент/удаление, no-op для отсутствующей строки,
 * blank-guards (pi/stepId), unique-конфликт при параллельном insert →
 * инкремент. Мок репозитория, фиксированный {@link Clock}, без
 * Spring-контекста.
 */
@ExtendWith(MockitoExtension.class)
class ProcessStepServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final String PI = "pi-123";
    private static final String STEP_ID = "stepA";

    @Mock
    private ProcessStepRepository repository;

    private ProcessStepService service;

    @BeforeEach
    void setUp() {
        service = new ProcessStepService(repository,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static ProcessStepEntity row(String pi, String stepId, int activeCount) {
        ProcessStepEntity row = org.mockito.Mockito.mock(ProcessStepEntity.class);
        // lenient: не все getter используются в каждом кейсе (strict stubs)
        org.mockito.Mockito.lenient().when(row.getProcessInstanceId()).thenReturn(pi);
        org.mockito.Mockito.lenient().when(row.getStepId()).thenReturn(stepId);
        org.mockito.Mockito.lenient().when(row.getActiveCount()).thenReturn(activeCount);
        return row;
    }

    // --- recordStarted ---

    @Test
    void recordStartedInsertsRowWhenAbsent() {
        when(repository.findByProcessInstanceIdAndStepId(PI, STEP_ID))
                .thenReturn(Optional.empty());

        service.recordStarted(PI, STEP_ID, "Шаг А", NOW);

        ArgumentCaptor<ProcessStepEntity> captor = ArgumentCaptor.forClass(ProcessStepEntity.class);
        verify(repository).save(captor.capture());
        ProcessStepEntity saved = captor.getValue();
        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getProcessInstanceId()).isEqualTo(PI);
        assertThat(saved.getStepId()).isEqualTo(STEP_ID);
        assertThat(saved.getStepName()).isEqualTo("Шаг А");
        assertThat(saved.getActiveCount()).isEqualTo(1);
        assertThat(saved.getStartedAt()).isEqualTo(NOW);
        assertThat(saved.getUpdatedAt()).isEqualTo(NOW);
        verify(repository, never()).incrementActiveCount(any(), any(), any(), any());
    }

    @Test
    void recordStartedIncrementsRowWhenPresent() {
        ProcessStepEntity existing = row(PI, STEP_ID, 1);
        when(repository.findByProcessInstanceIdAndStepId(PI, STEP_ID))
                .thenReturn(Optional.of(existing));

        service.recordStarted(PI, STEP_ID, "Шаг А (v2)", NOW);

        verify(repository).incrementActiveCount(PI, STEP_ID, "Шаг А (v2)", NOW);
        verify(repository, never()).save(any(ProcessStepEntity.class));
    }

    @Test
    void recordStartedStoresNullNameWhenBlank() {
        // узел без label: stepName blank → null в трекере (ADR-002; R8)
        when(repository.findByProcessInstanceIdAndStepId(PI, STEP_ID))
                .thenReturn(Optional.empty());

        service.recordStarted(PI, STEP_ID, "   ", NOW);

        ArgumentCaptor<ProcessStepEntity> captor = ArgumentCaptor.forClass(ProcessStepEntity.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getStepName()).isNull();
    }

    @Test
    void recordStartedIsNoOpWhenPiBlank() {
        service.recordStarted("  ", STEP_ID, "Шаг А", NOW);

        verifyNoInteractions(repository);
    }

    @Test
    void recordStartedIsNoOpWhenStepIdBlank() {
        service.recordStarted(PI, null, "Шаг А", NOW);

        verifyNoInteractions(repository);
    }

    @Test
    void recordStartedRetriesAsIncrementOnUniqueConflict() {
        // ADR-002: unique-конфликт при параллельном insert → повтор как инкремент
        when(repository.findByProcessInstanceIdAndStepId(PI, STEP_ID))
                .thenReturn(Optional.empty());
        when(repository.save(any(ProcessStepEntity.class)))
                .thenThrow(new DataIntegrityViolationException(
                        "Violation of unique constraint: uq_process_step_pi_step"));

        service.recordStarted(PI, STEP_ID, "Шаг А", NOW);

        verify(repository).incrementActiveCount(PI, STEP_ID, "Шаг А", NOW);
    }

    // --- recordCompleted ---

    @Test
    void recordCompletedDecrementsWithoutDeleteWhenCountGreaterThanOne() {
        // multi-instance: count 2 → 1, строка остаётся (ADR-002)
        ProcessStepEntity before = row(PI, STEP_ID, 2);
        ProcessStepEntity after = row(PI, STEP_ID, 1);
        when(repository.findByProcessInstanceIdAndStepId(PI, STEP_ID))
                .thenReturn(Optional.of(before), Optional.of(after));

        service.recordCompleted(PI, STEP_ID);

        verify(repository).decrementActiveCount(PI, STEP_ID, NOW);
        verify(repository, never()).deleteByProcessInstanceIdAndStepId(any(), any());
    }

    @Test
    void recordCompletedDeletesRowWhenCountReachesZero() {
        // count 1 → 0 → строка удаляется (ADR-002)
        ProcessStepEntity before = row(PI, STEP_ID, 1);
        ProcessStepEntity after = row(PI, STEP_ID, 0);
        when(repository.findByProcessInstanceIdAndStepId(PI, STEP_ID))
                .thenReturn(Optional.of(before), Optional.of(after));

        service.recordCompleted(PI, STEP_ID);

        verify(repository).decrementActiveCount(PI, STEP_ID, NOW);
        verify(repository).deleteByProcessInstanceIdAndStepId(PI, STEP_ID);
    }

    @Test
    void recordCompletedIsNoOpWhenRowAbsent() {
        // out-of-order «COMPLETED раньше STARTED» (риск R3) → no-op + DEBUG
        when(repository.findByProcessInstanceIdAndStepId(PI, STEP_ID))
                .thenReturn(Optional.empty());

        service.recordCompleted(PI, STEP_ID);

        verify(repository, never()).decrementActiveCount(any(), any(), any());
        verify(repository, never()).deleteByProcessInstanceIdAndStepId(any(), any());
    }

    @Test
    void recordCompletedIsNoOpWhenPiBlank() {
        service.recordCompleted("", STEP_ID);

        verifyNoInteractions(repository);
    }

    @Test
    void recordCompletedIsNoOpWhenStepIdBlank() {
        service.recordCompleted(PI, "  ");

        verifyNoInteractions(repository);
    }

    // --- clearProcess / removeStep ---

    @Test
    void clearProcessDeletesAllRowsOfInstance() {
        service.clearProcess(PI);

        verify(repository).deleteAllByProcessInstanceId(PI);
    }

    @Test
    void clearProcessIsNoOpWhenPiBlank() {
        service.clearProcess(null);

        verifyNoInteractions(repository);
    }

    @Test
    void removeStepDeletesSingleRow() {
        service.removeStep(PI, STEP_ID);

        verify(repository).deleteByProcessInstanceIdAndStepId(PI, STEP_ID);
    }

    @Test
    void removeStepIsNoOpWhenStepIdBlank() {
        service.removeStep(PI, null);

        verifyNoInteractions(repository);
    }

    // --- firstActiveStep ---

    @Test
    void firstActiveStepDelegatesToRepositoryAndMapsToDomain() {
        // граница entity→domain (TASK-014, FR-06): репозиторий отдаёт
        // сущность, сервис возвращает доменный ProcessStepTracker
        ProcessStepEntity entity = new ProcessStepEntity(PI, STEP_ID, "Шаг А", NOW);
        when(repository.findFirstByProcessInstanceIdOrderByStartedAtAscIdAsc(PI))
                .thenReturn(Optional.of(entity));

        Optional<net.tyt.process.model.domain.ProcessStepTracker> result =
                service.firstActiveStep(PI);

        assertThat(result).contains(entity.toDomain());
    }

    @Test
    void firstActiveStepIsEmptyWhenPiBlank() {
        assertThat(service.firstActiveStep(" ")).isEmpty();
        verifyNoInteractions(repository);
    }
}
