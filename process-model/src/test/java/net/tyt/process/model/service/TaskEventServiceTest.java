package net.tyt.process.model.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import net.tyt.process.model.TaskProperties;
import net.tyt.process.model.domain.Urgency;
import net.tyt.process.model.domain.Task;
import net.tyt.process.model.exception.TaskNotFoundException;
import net.tyt.process.model.repository.TaskRepository;
import net.tyt.process.model.repository.TaskStateRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Unit-тесты {@link TaskEventService} — новая state-машина
 * {@code ProcessStep{id, name}} (TASK-013, ADR-006 §3, DEC-005) + трекер
 * активных шагов (ADR-002):
 * <ul>
 *   <li>{@code STARTED} → {@code {key, taskName ?? "! " + key}} (+
 *       {@code recordStarted});</li>
 *   <li>{@code COMPLETED} → первый остаточный активный шаг
 *       {@code {stepId, stepName ?? "! " + stepId}} (DEC-005 — новая
 *       семантика) либо {@code {undefined, «НЕ ОПРЕДЕЛЕНО»}};</li>
 *   <li>{@code PROCESS_COMPLETED} → {@code {completed, «ЗАВЕРШЕНО»}}
 *       (+ {@code clearProcess});</li>
 *   <li>{@code TASK_*}/прочие → {@code {unknown, "! " + key}}, трекер не
 *       трогает;</li>
 *   <li>дедупликация по {@code sourceEventId} → early return: трекер и
 *       история не повторяются (NFR-06);</li>
 *   <li>защита терминального состояния (round-02, DEC-009):
 *       {@code COMPLETED}/повторный {@code PROCESS_COMPLETED} после
 *       {@code PROCESS_COMPLETED} (последнее состояние —
 *       {@code stateId == "completed"}) → no-op: «ЗАВЕРШЕНО» не затирается
 *       «НЕ ОПРЕДЕЛЕНО»; при НЕЗАВЕРШЁННОМ процессе одиночная цепочка
 *       по-прежнему → append {@code {undefined, «НЕ ОПРЕДЕЛЕНО»}};</li>
 *   <li>blank {@code pi} → трекер не трогает.</li>
 * </ul>
 * {@code seq = max+1}, 404 при отсутствии задачи. Без Spring-контекста,
 * фиксированный {@link Clock}.
 */
@ExtendWith(MockitoExtension.class)
class TaskEventServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final String EVENT_ID = "b2c1e9f0-a1b2-4c3d-e5f6-718293445566";
    private static final String TASK_KEY = "sampleTask";
    private static final String TASK_NAME = "Sample auto task (demo)";

    @Mock
    private TaskRepository taskRepository;

    @Mock
    private TaskStateRepository stateRepository;

    @Mock
    private ProcessStepService processStepService;

    private TaskEventService service;

    @BeforeEach
    void setUp() {
        service = new TaskEventService(taskRepository, stateRepository,
                processStepService, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static net.tyt.process.model.jpa.TaskEntity task(UUID id) {
        return net.tyt.process.model.jpa.TaskEntity.fromDomain(
                new Task(id, "Задача", Urgency.LOW, null, NOW, false, null, null));
    }

    private static net.tyt.process.model.jpa.TaskStateEntity state(
            net.tyt.process.model.jpa.TaskEntity task, String stateId, String state,
            long seq) {
        return new net.tyt.process.model.jpa.TaskStateEntity(
                task, stateId, state, NOW, seq);
    }

    private static net.tyt.process.model.domain.ProcessStepTracker step(
            String stepId, String stepName) {
        return new net.tyt.process.model.domain.ProcessStepTracker(
                java.util.UUID.randomUUID(), "pi-1", stepId, stepName, 1, NOW, NOW);
    }

    // --- STARTED → {key, name} (ADR-006 §3) ---

    @Test
    void startedMapsToStepWithTaskNameAndRecordsTracker() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, "initial", "СОЗДАНА", 1L)));
        when(stateRepository.save(any(net.tyt.process.model.jpa.TaskStateEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        net.tyt.process.model.domain.TaskState dto = service.applyProcessEvent(
                id, "STARTED", EVENT_ID, "pi-1", TASK_KEY, TASK_NAME);

        // трекер: recordStarted(pi, key, taskName, now) — ДО append (ADR-002)
        verify(processStepService).recordStarted("pi-1", TASK_KEY, TASK_NAME, NOW);
        ArgumentCaptor<net.tyt.process.model.jpa.TaskStateEntity> captor =
                ArgumentCaptor.forClass(net.tyt.process.model.jpa.TaskStateEntity.class);
        verify(stateRepository).save(captor.capture());
        net.tyt.process.model.jpa.TaskStateEntity saved = captor.getValue();
        assertThat(saved.getStateId()).isEqualTo(TASK_KEY);
        assertThat(saved.getState()).isEqualTo(TASK_NAME);
        assertThat(saved.getStartedAt()).isEqualTo(NOW);
        assertThat(saved.getSeq()).isEqualTo(2L);
        assertThat(saved.getSourceEventId()).isEqualTo(EVENT_ID);
        assertThat(saved.getTask().getId()).isEqualTo(id);
        assertThat(dto.state().id()).isEqualTo(TASK_KEY);
        assertThat(dto.state().name()).isEqualTo(TASK_NAME);
        assertThat(dto.seq()).isEqualTo(2L);
    }

    @Test
    void startedWithoutNameFallsBackToDefinitionKey() {
        // STARTED без имени (taskName null) → {key, "! <key>"} (ADR-006 §3)
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, "initial", "СОЗДАНА", 1L)));
        when(stateRepository.save(any(net.tyt.process.model.jpa.TaskStateEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        net.tyt.process.model.domain.TaskState dto = service.applyProcessEvent(
                id, "STARTED", EVENT_ID, "pi-1", TASK_KEY, null);

        // трекер: имя не передано (null) — fallback-отображение "! <key>"
        verify(processStepService).recordStarted("pi-1", TASK_KEY, null, NOW);
        ArgumentCaptor<net.tyt.process.model.jpa.TaskStateEntity> captor =
                ArgumentCaptor.forClass(net.tyt.process.model.jpa.TaskStateEntity.class);
        verify(stateRepository).save(captor.capture());
        assertThat(captor.getValue().getStateId()).isEqualTo(TASK_KEY);
        assertThat(captor.getValue().getState()).isEqualTo("! " + TASK_KEY);
        assertThat(dto.state().id()).isEqualTo(TASK_KEY);
        assertThat(dto.state().name()).isEqualTo("! " + TASK_KEY);
    }

    @Test
    void startedWithBlankNameUsesFallbackAndTrackerNameNull() {
        // STARTED + blank taskName → {key, "! <key>"}, трекер — null-имя (R8)
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, "initial", "СОЗДАНА", 1L)));
        when(stateRepository.save(any(net.tyt.process.model.jpa.TaskStateEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        service.applyProcessEvent(id, "STARTED", EVENT_ID, "pi-1", TASK_KEY, "   ");

        verify(processStepService).recordStarted("pi-1", TASK_KEY, "   ", NOW);
        ArgumentCaptor<net.tyt.process.model.jpa.TaskStateEntity> captor =
                ArgumentCaptor.forClass(net.tyt.process.model.jpa.TaskStateEntity.class);
        verify(stateRepository).save(captor.capture());
        assertThat(captor.getValue().getStateId()).isEqualTo(TASK_KEY);
        assertThat(captor.getValue().getState()).isEqualTo("! " + TASK_KEY);
    }

    @Test
    void startedTruncatesTaskNameToStateLength100() {
        // name > 100 символов → обрезается до лимита колонки state (DEC-005)
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        String longName = "x".repeat(150);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, "initial", "СОЗДАНА", 1L)));
        when(stateRepository.save(any(net.tyt.process.model.jpa.TaskStateEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        service.applyProcessEvent(id, "STARTED", EVENT_ID, "pi-1", TASK_KEY, longName);

        ArgumentCaptor<net.tyt.process.model.jpa.TaskStateEntity> captor =
                ArgumentCaptor.forClass(net.tyt.process.model.jpa.TaskStateEntity.class);
        verify(stateRepository).save(captor.capture());
        assertThat(captor.getValue().getState()).isEqualTo("x".repeat(100));
        assertThat(captor.getValue().getState()).hasSize(100);
    }

    // --- COMPLETED → остаточный шаг / «НЕ ОПРЕДЕЛЕНО» (ADR-006 §3, DEC-005) ---

    @Test
    void completedWithoutRemainingMapsToUndefined() {
        // одиночная цепочка: остаточных активных шагов нет →
        // {undefined, «НЕ ОПРЕДЕЛЕНО»} (как в TASK-008, DEC-020)
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, TASK_KEY, TASK_NAME, 2L)));
        when(processStepService.firstActiveStep("pi-1")).thenReturn(Optional.empty());
        when(stateRepository.save(any(net.tyt.process.model.jpa.TaskStateEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        net.tyt.process.model.domain.TaskState dto = service.applyProcessEvent(
                id, "COMPLETED", EVENT_ID, "pi-1", TASK_KEY, TASK_NAME);

        verify(processStepService).recordCompleted("pi-1", TASK_KEY);
        ArgumentCaptor<net.tyt.process.model.jpa.TaskStateEntity> captor =
                ArgumentCaptor.forClass(net.tyt.process.model.jpa.TaskStateEntity.class);
        verify(stateRepository).save(captor.capture());
        assertThat(captor.getValue().getStateId()).isEqualTo(TaskProperties.STATE_ID_UNDEFINED);
        assertThat(captor.getValue().getState()).isEqualTo("НЕ ОПРЕДЕЛЕНО");
        assertThat(dto.state().id()).isEqualTo(TaskProperties.STATE_ID_UNDEFINED);
        assertThat(dto.state().name()).isEqualTo("НЕ ОПРЕДЕЛЕНО");
    }

    @Test
    void completedWithRemainingMapsToRemainingStep() {
        // DEC-005 (новая семантика): параллельные ветки — состояние =
        // первый остаточный активный шаг, а не «НЕ ОПРЕДЕЛЕНО»
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, "stepB", "Ветка B", 3L)));
        net.tyt.process.model.domain.ProcessStepTracker remaining = step("stepB", "Ветка B");
        when(processStepService.firstActiveStep("pi-1"))
                .thenReturn(Optional.of(remaining));
        when(stateRepository.save(any(net.tyt.process.model.jpa.TaskStateEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        net.tyt.process.model.domain.TaskState dto = service.applyProcessEvent(
                id, "COMPLETED", EVENT_ID, "pi-1", "stepA", "Ветка A");

        // порядок ADR-002: сначала recordCompleted(stepA), затем чтение остаточного
        org.mockito.InOrder inOrder = org.mockito.Mockito.inOrder(processStepService);
        inOrder.verify(processStepService).recordCompleted("pi-1", "stepA");
        inOrder.verify(processStepService).firstActiveStep("pi-1");
        ArgumentCaptor<net.tyt.process.model.jpa.TaskStateEntity> captor =
                ArgumentCaptor.forClass(net.tyt.process.model.jpa.TaskStateEntity.class);
        verify(stateRepository).save(captor.capture());
        assertThat(captor.getValue().getStateId()).isEqualTo("stepB");
        assertThat(captor.getValue().getState()).isEqualTo("Ветка B");
        assertThat(dto.state().id()).isEqualTo("stepB");
        assertThat(dto.state().name()).isEqualTo("Ветка B");
    }

    @Test
    void completedRemainingWithoutNameFallsBackToKey() {
        // остаточный шаг без имени (stepName null) → {stepId, "! <stepId>"} (R8)
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, "stepA", "Ветка A", 2L)));
        net.tyt.process.model.domain.ProcessStepTracker remaining = step("stepC", null);
        when(processStepService.firstActiveStep("pi-1"))
                .thenReturn(Optional.of(remaining));
        when(stateRepository.save(any(net.tyt.process.model.jpa.TaskStateEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        service.applyProcessEvent(id, "COMPLETED", EVENT_ID, "pi-1", "stepA", "Ветка A");

        ArgumentCaptor<net.tyt.process.model.jpa.TaskStateEntity> captor =
                ArgumentCaptor.forClass(net.tyt.process.model.jpa.TaskStateEntity.class);
        verify(stateRepository).save(captor.capture());
        assertThat(captor.getValue().getStateId()).isEqualTo("stepC");
        assertThat(captor.getValue().getState()).isEqualTo("! stepC");
    }

    // --- PROCESS_COMPLETED → {completed, «ЗАВЕРШЕНО»} + трекер чист ---

    @Test
    void processCompletedMapsToDoneAndClearsTracker() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, TASK_KEY, TASK_NAME, 2L)));
        when(stateRepository.save(any(net.tyt.process.model.jpa.TaskStateEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        net.tyt.process.model.domain.TaskState dto = service.applyProcessEvent(
                id, "PROCESS_COMPLETED", EVENT_ID, "pi-1", null, null);

        verify(processStepService).clearProcess("pi-1");
        ArgumentCaptor<net.tyt.process.model.jpa.TaskStateEntity> captor =
                ArgumentCaptor.forClass(net.tyt.process.model.jpa.TaskStateEntity.class);
        verify(stateRepository).save(captor.capture());
        assertThat(captor.getValue().getStateId()).isEqualTo(TaskProperties.STATE_ID_COMPLETED);
        assertThat(captor.getValue().getState()).isEqualTo("ЗАВЕРШЕНО");
        assertThat(dto.state().id()).isEqualTo(TaskProperties.STATE_ID_COMPLETED);
        assertThat(dto.state().name()).isEqualTo("ЗАВЕРШЕНО");
    }

    // --- TASK-013 round-02 (DEC-009): защита терминального состояния —
    // COMPLETED / повторный PROCESS_COMPLETED ПОСЛЕ PROCESS_COMPLETED → no-op ---

    @Test
    void completedAfterProcessCompletedIsNoOpAndKeepsDone() {
        // Reorder/ретрансляция: COMPLETED последнего шага пришёл ПОСЛЕ
        // PROCESS_COMPLETED. Процесс уже завершён (последнее состояние —
        // {completed, «ЗАВЕРШЕНО»}), остаточного активного шага нет
        // (clearProcess(pi) очистил трекер) → no-op: без записи в трекер и
        // без append в историю, «ЗАВЕРШЕНО» не затирается «НЕ ОПРЕДЕЛЕНО»
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        net.tyt.process.model.jpa.TaskStateEntity done = state(
                task, TaskProperties.STATE_ID_COMPLETED, "ЗАВЕРШЕНО", 4L);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(done));

        net.tyt.process.model.domain.TaskState dto = service.applyProcessEvent(
                id, "COMPLETED", EVENT_ID, "pi-1", TASK_KEY, TASK_NAME);

        verifyNoInteractions(processStepService);
        verify(stateRepository, never()).save(any(net.tyt.process.model.jpa.TaskStateEntity.class));
        assertThat(dto.state().id()).isEqualTo(TaskProperties.STATE_ID_COMPLETED);
        assertThat(dto.state().name()).isEqualTo("ЗАВЕРШЕНО");
        assertThat(dto.seq()).isEqualTo(4L);
    }

    @Test
    void completedWithoutKeyAfterProcessCompletedIsNoOp() {
        // COMPLETED без taskDefinitionKey (третий вариант §5.3) после
        // завершения — тоже no-op: «НЕ ОПРЕДЕЛЕНО» поверх «ЗАВЕРШЕНО» не
        // записывается
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        net.tyt.process.model.jpa.TaskStateEntity done = state(
                task, TaskProperties.STATE_ID_COMPLETED, "ЗАВЕРШЕНО", 5L);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(done));

        net.tyt.process.model.domain.TaskState dto = service.applyProcessEvent(
                id, "COMPLETED", EVENT_ID, "pi-1", null, null);

        verifyNoInteractions(processStepService);
        verify(stateRepository, never()).save(any(net.tyt.process.model.jpa.TaskStateEntity.class));
        assertThat(dto.state().id()).isEqualTo(TaskProperties.STATE_ID_COMPLETED);
        assertThat(dto.state().name()).isEqualTo("ЗАВЕРШЕНО");
        assertThat(dto.seq()).isEqualTo(5L);
    }

    @Test
    void processCompletedRedeliveryWithNewEventIdIsNoOp() {
        // Повторная доставка PROCESS_COMPLETED с НОВЫМ sourceEventId
        // (at-least-once): дедупликация по eventId не срабатывает, но процесс
        // уже завершён → no-op: терминальное состояние не дублируется в
        // истории, clearProcess повторно не вызывается
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        net.tyt.process.model.jpa.TaskStateEntity done = state(
                task, TaskProperties.STATE_ID_COMPLETED, "ЗАВЕРШЕНО", 4L);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(
                id, "new-event-id-on-redelivery")).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(done));

        net.tyt.process.model.domain.TaskState dto = service.applyProcessEvent(
                id, "PROCESS_COMPLETED", "new-event-id-on-redelivery", "pi-1", null, null);

        verifyNoInteractions(processStepService);
        verify(stateRepository, never()).save(any(net.tyt.process.model.jpa.TaskStateEntity.class));
        assertThat(dto.state().id()).isEqualTo(TaskProperties.STATE_ID_COMPLETED);
        assertThat(dto.state().name()).isEqualTo("ЗАВЕРШЕНО");
        assertThat(dto.seq()).isEqualTo(4L);
    }

    @Test
    void completedWithoutRemainingStillAppendsUndefinedWhenProcessNotDone() {
        // Негативная граница правила: процесс НЕ завершён (последнее состояние —
        // активный шаг), остаточных активных шагов нет → поведение по-прежнему
        // append {undefined, «НЕ ОПРЕДЕЛЕНО»} (одиночная цепочка, как в TASK-008)
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, TASK_KEY, TASK_NAME, 2L)));
        when(processStepService.firstActiveStep("pi-1")).thenReturn(Optional.empty());
        when(stateRepository.save(any(net.tyt.process.model.jpa.TaskStateEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        net.tyt.process.model.domain.TaskState dto = service.applyProcessEvent(
                id, "COMPLETED", EVENT_ID, "pi-1", TASK_KEY, TASK_NAME);

        verify(processStepService).recordCompleted("pi-1", TASK_KEY);
        ArgumentCaptor<net.tyt.process.model.jpa.TaskStateEntity> captor =
                ArgumentCaptor.forClass(net.tyt.process.model.jpa.TaskStateEntity.class);
        verify(stateRepository).save(captor.capture());
        assertThat(captor.getValue().getStateId()).isEqualTo(TaskProperties.STATE_ID_UNDEFINED);
        assertThat(captor.getValue().getState()).isEqualTo("НЕ ОПРЕДЕЛЕНО");
        assertThat(dto.state().id()).isEqualTo(TaskProperties.STATE_ID_UNDEFINED);
        assertThat(dto.state().name()).isEqualTo("НЕ ОПРЕДЕЛЕНО");
    }

    // --- TASK_* и прочие → {unknown, "! <key>"}, трекер не трогает ---

    @Test
    void taskCreatedMapsToUnknownAndDoesNotTouchTracker() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, "initial", "СОЗДАНА", 1L)));
        when(stateRepository.save(any(net.tyt.process.model.jpa.TaskStateEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        net.tyt.process.model.domain.TaskState dto = service.applyProcessEvent(
                id, "TASK_CREATED", EVENT_ID, "pi-1", TASK_KEY, null);

        verifyNoInteractions(processStepService);
        ArgumentCaptor<net.tyt.process.model.jpa.TaskStateEntity> captor =
                ArgumentCaptor.forClass(net.tyt.process.model.jpa.TaskStateEntity.class);
        verify(stateRepository).save(captor.capture());
        assertThat(captor.getValue().getStateId()).isEqualTo(TaskProperties.STATE_ID_UNKNOWN);
        assertThat(captor.getValue().getState()).isEqualTo("! " + TASK_KEY);
        assertThat(dto.state().id()).isEqualTo(TaskProperties.STATE_ID_UNKNOWN);
        assertThat(dto.state().name()).isEqualTo("! " + TASK_KEY);
    }

    // --- pi = null/blank → трекер не трогает (guard) ---

    @Test
    void startedWithNullPiDoesNotTouchTracker() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, "initial", "СОЗДАНА", 1L)));
        when(stateRepository.save(any(net.tyt.process.model.jpa.TaskStateEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        service.applyProcessEvent(id, "STARTED", EVENT_ID, null, TASK_KEY, TASK_NAME);

        verifyNoInteractions(processStepService);
        ArgumentCaptor<net.tyt.process.model.jpa.TaskStateEntity> captor =
                ArgumentCaptor.forClass(net.tyt.process.model.jpa.TaskStateEntity.class);
        verify(stateRepository).save(captor.capture());
        // состояние всё равно записывается: {key, name}
        assertThat(captor.getValue().getStateId()).isEqualTo(TASK_KEY);
        assertThat(captor.getValue().getState()).isEqualTo(TASK_NAME);
    }

    @Test
    void completedWithBlankPiMapsToUndefinedWithoutTracker() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, "initial", "СОЗДАНА", 1L)));
        when(stateRepository.save(any(net.tyt.process.model.jpa.TaskStateEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        service.applyProcessEvent(id, "COMPLETED", EVENT_ID, "  ", TASK_KEY, TASK_NAME);

        verifyNoInteractions(processStepService);
        ArgumentCaptor<net.tyt.process.model.jpa.TaskStateEntity> captor =
                ArgumentCaptor.forClass(net.tyt.process.model.jpa.TaskStateEntity.class);
        verify(stateRepository).save(captor.capture());
        assertThat(captor.getValue().getStateId()).isEqualTo(TaskProperties.STATE_ID_UNDEFINED);
        assertThat(captor.getValue().getState()).isEqualTo("НЕ ОПРЕДЕЛЕНО");
    }

    @Test
    void processCompletedWithNullPiDoesNotTouchTracker() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, TASK_KEY, TASK_NAME, 2L)));
        when(stateRepository.save(any(net.tyt.process.model.jpa.TaskStateEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        service.applyProcessEvent(id, "PROCESS_COMPLETED", EVENT_ID, null, null, null);

        verifyNoInteractions(processStepService);
        ArgumentCaptor<net.tyt.process.model.jpa.TaskStateEntity> captor =
                ArgumentCaptor.forClass(net.tyt.process.model.jpa.TaskStateEntity.class);
        verify(stateRepository).save(captor.capture());
        assertThat(captor.getValue().getStateId()).isEqualTo(TaskProperties.STATE_ID_COMPLETED);
    }

    // --- Дедупликация: трекер и история НЕ повторяются (NFR-06, ADR-002) ---

    @Test
    void deduplicationSkipsTrackerAndHistory() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        net.tyt.process.model.jpa.TaskStateEntity existing =
                state(task, TASK_KEY, TASK_NAME, 2L);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(true);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(existing));

        net.tyt.process.model.domain.TaskState dto = service.applyProcessEvent(
                id, "STARTED", EVENT_ID, "pi-1", TASK_KEY, TASK_NAME);

        // повторная доставка: ни трекер, ни история не повторяются
        verifyNoInteractions(processStepService);
        verify(stateRepository, never()).save(any(net.tyt.process.model.jpa.TaskStateEntity.class));
        assertThat(dto.seq()).isEqualTo(2L);
        assertThat(dto.state().id()).isEqualTo(TASK_KEY);
        assertThat(dto.state().name()).isEqualTo(TASK_NAME);
    }

    // --- seq / 404 / резервная запись pi (без изменений) ---

    @Test
    void applyProcessEventStartsSeqFromOneWhenNoHistory() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id)).thenReturn(Optional.empty());
        when(stateRepository.save(any(net.tyt.process.model.jpa.TaskStateEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        service.applyProcessEvent(id, "STARTED", EVENT_ID, null, TASK_KEY, null);

        ArgumentCaptor<net.tyt.process.model.jpa.TaskStateEntity> captor =
                ArgumentCaptor.forClass(net.tyt.process.model.jpa.TaskStateEntity.class);
        verify(stateRepository).save(captor.capture());
        assertThat(captor.getValue().getSeq()).isEqualTo(1L);
    }

    @Test
    void applyProcessEventThrowsWhenTaskNotFound() {
        UUID id = UUID.randomUUID();
        when(taskRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.applyProcessEvent(
                id, "STARTED", EVENT_ID, null, TASK_KEY, null))
                .isInstanceOf(TaskNotFoundException.class)
                .hasMessage("Задача не найдена: " + id);
    }

    // --- Резервная запись processInstanceId (ADR-007, AC-08) ---

    @Test
    void applyProcessEventWritesProcessInstanceIdWhenNull() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, "initial", "СОЗДАНА", 1L)));
        when(stateRepository.save(any(net.tyt.process.model.jpa.TaskStateEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        service.applyProcessEvent(id, "STARTED", EVENT_ID, "pi-123", TASK_KEY, null);

        assertThat(task.getProcessInstanceId()).isEqualTo("pi-123");
        assertThat(task.getProcessKey()).isNull();
    }

    @Test
    void applyProcessEventKeepsExistingProcessInstanceId() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        task.setProcessInstanceId("pi-existing");
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, "initial", "СОЗДАНА", 1L)));
        when(stateRepository.save(any(net.tyt.process.model.jpa.TaskStateEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        service.applyProcessEvent(id, "STARTED", EVENT_ID, "pi-123", TASK_KEY, null);

        assertThat(task.getProcessInstanceId()).isEqualTo("pi-existing");
    }

    @Test
    void applyProcessEventDoesNotWriteBlankProcessInstanceId() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, "initial", "СОЗДАНА", 1L)));
        when(stateRepository.save(any(net.tyt.process.model.jpa.TaskStateEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        service.applyProcessEvent(id, "STARTED", EVENT_ID, "  ", TASK_KEY, null);

        assertThat(task.getProcessInstanceId()).isNull();
    }

    // --- Обратная совместимость: 5-арг вызов → taskName = null ---

    @Test
    void fiveArgOverloadDelegatesWithNullTaskName() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, "initial", "СОЗДАНА", 1L)));
        when(stateRepository.save(any(net.tyt.process.model.jpa.TaskStateEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        net.tyt.process.model.domain.TaskState dto = service.applyProcessEvent(
                id, "STARTED", EVENT_ID, "pi-1", TASK_KEY);

        verify(processStepService).recordStarted("pi-1", TASK_KEY, null, NOW);
        ArgumentCaptor<net.tyt.process.model.jpa.TaskStateEntity> captor =
                ArgumentCaptor.forClass(net.tyt.process.model.jpa.TaskStateEntity.class);
        verify(stateRepository).save(captor.capture());
        assertThat(captor.getValue().getStateId()).isEqualTo(TASK_KEY);
        assertThat(captor.getValue().getState()).isEqualTo("! " + TASK_KEY);
        assertThat(dto.state().id()).isEqualTo(TASK_KEY);
        assertThat(dto.state().name()).isEqualTo("! " + TASK_KEY);
    }
}
