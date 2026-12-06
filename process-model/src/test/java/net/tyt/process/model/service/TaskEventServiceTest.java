package net.tyt.process.model.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import net.tyt.process.model.domain.Urgency;
import net.tyt.process.model.dto.Task;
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
 * Unit-тесты {@link TaskEventService} (TASK-008, ADR-004/009, ревизия 5):
 * <b>явный маппинг по типу события</b> (DEC-020/DEC-020-a):
 * {@code PROCESS_COMPLETED} → «ЗАВЕРШЕНО» (безусловно, DEC-019);
 * {@code COMPLETED} → «НЕ ОПРЕДЕЛЕНО» (DEC-020, без вложенного фолбэка
 * {@code ! <key>}); {@code STARTED}/{@code TASK_*} → {@code taskStatus},
 * при пустом/blank — {@code "! " + taskDefinitionKey} (DEC-020-a).
 * Дедупликация по {@code sourceEventId}, {@code seq = max+1}, 404 при
 * отсутствии задачи. Устаревшие «НЕ ОПРЕДЕЛЕНО»/eventStateMapping не
 * используются (DEC-015). Без Spring-контекста, фиксированный {@link Clock}.
 */
@ExtendWith(MockitoExtension.class)
class TaskEventServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final String EVENT_ID = "b2c1e9f0-a1b2-4c3d-e5f6-718293445566";
    private static final String TASK_STATUS = "На согласовании";
    private static final String TASK_KEY = "sampleTask";

    @Mock
    private TaskRepository taskRepository;

    @Mock
    private TaskStateRepository stateRepository;

    private TaskEventService service;

    @BeforeEach
    void setUp() {
        service = new TaskEventService(taskRepository, stateRepository,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static net.tyt.process.model.domain.Task task(UUID id) {
        return net.tyt.process.model.domain.Task.fromDto(
                new Task(id, "Задача", Urgency.LOW, null, NOW, false, null, null));
    }

    private static net.tyt.process.model.domain.TaskState state(
            net.tyt.process.model.domain.Task task, String state, long seq) {
        return new net.tyt.process.model.domain.TaskState(task, state, NOW, seq);
    }

    // --- Явный маппинг состояния по типу события (ADR-009, DEC-020/DEC-020-a) ---

    @Test
    void applyProcessEventUsesTaskStatusWhenPresent() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.domain.Task task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, "СОЗДАНА", 1L)));
        when(stateRepository.save(any(net.tyt.process.model.domain.TaskState.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        net.tyt.process.model.dto.TaskState dto = service.applyProcessEvent(
                id, "STARTED", EVENT_ID, null, TASK_STATUS, TASK_KEY);

        ArgumentCaptor<net.tyt.process.model.domain.TaskState> captor =
                ArgumentCaptor.forClass(net.tyt.process.model.domain.TaskState.class);
        verify(stateRepository).save(captor.capture());
        net.tyt.process.model.domain.TaskState saved = captor.getValue();
        // источник состояния — data.taskStatus (DEC-012), а не имя eventType
        assertThat(saved.getState()).isEqualTo(TASK_STATUS);
        assertThat(saved.getStartedAt()).isEqualTo(NOW);
        assertThat(saved.getSeq()).isEqualTo(2L);
        assertThat(saved.getSourceEventId()).isEqualTo(EVENT_ID);
        assertThat(saved.getTask().getId()).isEqualTo(id);
        assertThat(dto.state()).isEqualTo(TASK_STATUS);
        assertThat(dto.seq()).isEqualTo(2L);
    }

    @Test
    void applyProcessEventFallsBackToTaskDefinitionKeyOnStartedWhenTaskStatusBlank() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.domain.Task task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, "ТASK_CREATED", 2L)));
        when(stateRepository.save(any(net.tyt.process.model.domain.TaskState.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        // STARTED + пустой taskStatus → fallback "! <taskDefinitionKey>" (DEC-020-a)
        service.applyProcessEvent(id, "STARTED", EVENT_ID, null, "  ", TASK_KEY);

        ArgumentCaptor<net.tyt.process.model.domain.TaskState> captor =
                ArgumentCaptor.forClass(net.tyt.process.model.domain.TaskState.class);
        verify(stateRepository).save(captor.capture());
        assertThat(captor.getValue().getState()).isEqualTo("! " + TASK_KEY);
        assertThat(captor.getValue().getSeq()).isEqualTo(3L);
    }

    @Test
    void applyProcessEventMapsCompletedToUndefinedDespiteTaskStatus() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.domain.Task task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, "На согласовании", 1L)));
        when(stateRepository.save(any(net.tyt.process.model.domain.TaskState.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        // COMPLETED → «НЕ ОПРЕДЕЛЕНО» (DEC-020: даже при непустом taskStatus, без ! <key>)
        net.tyt.process.model.dto.TaskState dto = service.applyProcessEvent(
                id, "COMPLETED", EVENT_ID, null, TASK_STATUS, TASK_KEY);

        ArgumentCaptor<net.tyt.process.model.domain.TaskState> captor =
                ArgumentCaptor.forClass(net.tyt.process.model.domain.TaskState.class);
        verify(stateRepository).save(captor.capture());
        assertThat(captor.getValue().getState()).isEqualTo("НЕ ОПРЕДЕЛЕНО");
        assertThat(dto.state()).isEqualTo("НЕ ОПРЕДЕЛЕНО");
    }

    @Test
    void applyProcessEventMapsProcessCompletedToDoneDespiteTaskStatus() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.domain.Task task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, "На согласовании", 1L)));
        when(stateRepository.save(any(net.tyt.process.model.domain.TaskState.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        // PROCESS_COMPLETED → «ЗАВЕРШЕНО» безусловно (DEC-019/020), taskStatus игнорируется
        net.tyt.process.model.dto.TaskState dto = service.applyProcessEvent(
                id, "PROCESS_COMPLETED", EVENT_ID, null, TASK_STATUS, TASK_KEY);

        ArgumentCaptor<net.tyt.process.model.domain.TaskState> captor =
                ArgumentCaptor.forClass(net.tyt.process.model.domain.TaskState.class);
        verify(stateRepository).save(captor.capture());
        assertThat(captor.getValue().getState()).isEqualTo("ЗАВЕРШЕНО");
        assertThat(dto.state()).isEqualTo("ЗАВЕРШЕНО");
    }

    @Test
    void applyProcessEventUsesDoneWhenProcessCompletedAndBothBlank() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.domain.Task task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, "! sampleTask", 3L)));
        when(stateRepository.save(any(net.tyt.process.model.domain.TaskState.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        // PROCESS_COMPLETED: taskStatus и taskDefinitionKey пусты → «ЗАВЕРШЕНО» (DEC-019/020)
        net.tyt.process.model.dto.TaskState dto = service.applyProcessEvent(
                id, "PROCESS_COMPLETED", EVENT_ID, null, null, null);

        ArgumentCaptor<net.tyt.process.model.domain.TaskState> captor =
                ArgumentCaptor.forClass(net.tyt.process.model.domain.TaskState.class);
        verify(stateRepository).save(captor.capture());
        // не «! null» и не предыдущее значение (DEC-019/020)
        assertThat(captor.getValue().getState()).isEqualTo("ЗАВЕРШЕНО");
        assertThat(dto.state()).isEqualTo("ЗАВЕРШЕНО");
    }

    // --- Дедупликация / seq / 404 ---

    @Test
    void applyProcessEventDeduplicatesBySourceEventId() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.domain.Task task = task(id);
        net.tyt.process.model.domain.TaskState existing = state(task, "На согласовании", 2L);
        // дедупликация: запись с таким (task_id, sourceEventId) уже есть → idempotent skip
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(true);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(existing));

        net.tyt.process.model.dto.TaskState dto = service.applyProcessEvent(
                id, "PROCESS_COMPLETED", EVENT_ID, null, TASK_STATUS, TASK_KEY);

        // повторная обработка события не сохраняет дубль
        verify(stateRepository, never()).save(any(net.tyt.process.model.domain.TaskState.class));
        assertThat(dto.seq()).isEqualTo(2L);
        assertThat(dto.state()).isEqualTo("На согласовании");
    }

    @Test
    void applyProcessEventStartsSeqFromOneWhenNoHistory() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.domain.Task task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id)).thenReturn(Optional.empty());
        when(stateRepository.save(any(net.tyt.process.model.domain.TaskState.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        service.applyProcessEvent(id, "STARTED", EVENT_ID, null, TASK_STATUS, TASK_KEY);

        ArgumentCaptor<net.tyt.process.model.domain.TaskState> captor =
                ArgumentCaptor.forClass(net.tyt.process.model.domain.TaskState.class);
        verify(stateRepository).save(captor.capture());
        assertThat(captor.getValue().getSeq()).isEqualTo(1L);
    }

    @Test
    void applyProcessEventThrowsWhenTaskNotFound() {
        UUID id = UUID.randomUUID();
        when(taskRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.applyProcessEvent(
                id, "STARTED", EVENT_ID, null, TASK_STATUS, TASK_KEY))
                .isInstanceOf(TaskNotFoundException.class)
                .hasMessage("Задача не найдена: " + id);
    }

    // --- Резервная запись processInstanceId (ADR-007, AC-08) ---

    @Test
    void applyProcessEventWritesProcessInstanceIdWhenNull() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.domain.Task task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, "СОЗДАНА", 1L)));
        when(stateRepository.save(any(net.tyt.process.model.domain.TaskState.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        service.applyProcessEvent(id, "STARTED", EVENT_ID, "pi-123", TASK_STATUS, TASK_KEY);

        // событие пришло, а processInstanceId у задачи ещё null → резервная запись (AC-08)
        assertThat(task.getProcessInstanceId()).isEqualTo("pi-123");
        // processKey из события недоступен → остаётся null (ADR-007)
        assertThat(task.getProcessKey()).isNull();
    }

    @Test
    void applyProcessEventKeepsExistingProcessInstanceId() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.domain.Task task = task(id);
        task.setProcessInstanceId("pi-existing");
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, "СОЗДАНА", 1L)));
        when(stateRepository.save(any(net.tyt.process.model.domain.TaskState.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        service.applyProcessEvent(id, "STARTED", EVENT_ID, "pi-123", TASK_STATUS, TASK_KEY);

        // уже записанный идентификатор не перезаписывается (защита AC-08)
        assertThat(task.getProcessInstanceId()).isEqualTo("pi-existing");
    }

    @Test
    void applyProcessEventDoesNotWriteBlankProcessInstanceId() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.domain.Task task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, "СОЗДАНА", 1L)));
        when(stateRepository.save(any(net.tyt.process.model.domain.TaskState.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        service.applyProcessEvent(id, "STARTED", EVENT_ID, "  ", TASK_STATUS, TASK_KEY);

        assertThat(task.getProcessInstanceId()).isNull();
    }
}
