package net.tyt.process.model.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import net.tyt.process.model.config.TaskProperties;
import net.tyt.process.model.domain.Urgency;
import net.tyt.process.model.dto.Task;
import net.tyt.process.model.dto.TaskState;
import net.tyt.process.model.exception.TaskNotFoundException;
import net.tyt.process.model.repository.TaskRepository;
import net.tyt.process.model.repository.TaskStateRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Unit-тесты {@link TaskService} (design.md §14.1): без Spring-контекста,
 * фиксированный {@link Clock}, Mockito + AssertJ.
 *
 * <p>Конвенция импортов (design.md §8): simple-name {@code dto.*};
 * сущности {@code domain.*} — полностью квалифицированные имена.
 */
@ExtendWith(MockitoExtension.class)
class TaskServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    @Mock
    private TaskRepository taskRepository;

    @Mock
    private TaskStateRepository stateRepository;

    private TaskProperties properties;
    private TaskService service;

    @BeforeEach
    void setUp() {
        properties = new TaskProperties();
        service = new TaskService(taskRepository, stateRepository,
                properties, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static net.tyt.process.model.domain.TaskState state(
            net.tyt.process.model.domain.Task task, String state,
            Instant startedAt, long seq) {
        return new net.tyt.process.model.domain.TaskState(task, state, startedAt, seq);
    }

    // --- createTask (AC-01, AC-02) ---

    @Test
    void createTaskSavesTaskWithSystemCreatedAtAndInitialRecordSeqOne() {
        when(taskRepository.save(any(net.tyt.process.model.domain.Task.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(stateRepository.save(any(net.tyt.process.model.domain.TaskState.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        // id/createdAt — системные поля, на входе могут отсутствовать (§7.2)
        Task response = service.createTask(
                new Task(null, "Мигрировать сервис", Urgency.HIGH, "ivan.petrov", null));

        ArgumentCaptor<net.tyt.process.model.domain.Task> taskCaptor =
                ArgumentCaptor.forClass(net.tyt.process.model.domain.Task.class);
        verify(taskRepository).save(taskCaptor.capture());
        net.tyt.process.model.domain.Task savedTask = taskCaptor.getValue();
        assertThat(savedTask.getId()).isNotNull();
        assertThat(savedTask.getName()).isEqualTo("Мигрировать сервис");
        assertThat(savedTask.getUrgency()).isEqualTo(Urgency.HIGH);
        assertThat(savedTask.getAssignee()).isEqualTo("ivan.petrov");
        assertThat(savedTask.getCreatedAt()).isEqualTo(NOW);

        // ровно одна начальная запись: state = initialState, startedAt = now, seq = 1 (AC-02)
        ArgumentCaptor<net.tyt.process.model.domain.TaskState> stateCaptor =
                ArgumentCaptor.forClass(net.tyt.process.model.domain.TaskState.class);
        verify(stateRepository).save(stateCaptor.capture());
        net.tyt.process.model.domain.TaskState initial = stateCaptor.getValue();
        assertThat(initial.getTask().getId()).isEqualTo(savedTask.getId());
        assertThat(initial.getState()).isEqualTo("СОЗДАНА");
        assertThat(initial.getStartedAt()).isEqualTo(NOW);
        assertThat(initial.getSeq()).isEqualTo(1L);

        assertThat(response.id()).isEqualTo(savedTask.getId());
        assertThat(response.name()).isEqualTo("Мигрировать сервис");
        assertThat(response.createdAt()).isEqualTo(NOW);
        verifyNoMoreInteractions(taskRepository, stateRepository);
    }

    @Test
    void createTaskIgnoresSystemFieldsFromRequest() {
        UUID requestedId = UUID.randomUUID();
        Instant requestedCreatedAt = NOW.plusSeconds(42);
        when(taskRepository.save(any(net.tyt.process.model.domain.Task.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(stateRepository.save(any(net.tyt.process.model.domain.TaskState.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        service.createTask(new Task(requestedId, "Задача", Urgency.LOW, null, requestedCreatedAt));

        ArgumentCaptor<net.tyt.process.model.domain.Task> taskCaptor =
                ArgumentCaptor.forClass(net.tyt.process.model.domain.Task.class);
        verify(taskRepository).save(taskCaptor.capture());
        net.tyt.process.model.domain.Task savedTask = taskCaptor.getValue();
        // id — системный (генерируется доменом), createdAt — из Clock
        assertThat(savedTask.getId()).isNotEqualTo(requestedId);
        assertThat(savedTask.getCreatedAt()).isEqualTo(NOW).isNotEqualTo(requestedCreatedAt);

        ArgumentCaptor<net.tyt.process.model.domain.TaskState> stateCaptor =
                ArgumentCaptor.forClass(net.tyt.process.model.domain.TaskState.class);
        verify(stateRepository).save(stateCaptor.capture());
        assertThat(stateCaptor.getValue().getTask().getId()).isEqualTo(savedTask.getId());
    }

    @Test
    void createTaskUsesInitialStateFromTaskProperties() {
        properties.getTask().setInitialState("НОВАЯ");
        when(taskRepository.save(any(net.tyt.process.model.domain.Task.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(stateRepository.save(any(net.tyt.process.model.domain.TaskState.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        service.createTask(new Task(null, "Задача", Urgency.LOW, null, null));

        ArgumentCaptor<net.tyt.process.model.domain.TaskState> stateCaptor =
                ArgumentCaptor.forClass(net.tyt.process.model.domain.TaskState.class);
        verify(stateRepository).save(stateCaptor.capture());
        assertThat(stateCaptor.getValue().getState()).isEqualTo("НОВАЯ");
    }

    // --- getTask ---

    @Test
    void getTaskReturnsDtoWhenFound() {
        net.tyt.process.model.domain.Task task =
                new net.tyt.process.model.domain.Task("Задача", Urgency.LOW, null, NOW);
        when(taskRepository.findById(task.getId())).thenReturn(Optional.of(task));

        Task response = service.getTask(task.getId());

        assertThat(response.id()).isEqualTo(task.getId());
        assertThat(response.name()).isEqualTo("Задача");
        assertThat(response.urgency()).isEqualTo(Urgency.LOW);
        assertThat(response.assignee()).isNull();
        assertThat(response.createdAt()).isEqualTo(NOW);
    }

    @Test
    void getTaskThrowsWhenNotFound() {
        UUID id = UUID.randomUUID();
        when(taskRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getTask(id))
                .isInstanceOf(TaskNotFoundException.class)
                .hasMessage("Задача не найдена: " + id);
    }

    // --- getHistory (AC-03) ---

    @Test
    void getHistoryReturnsRecordsInSeqAscOrder() {
        UUID id = UUID.randomUUID();
        when(taskRepository.existsById(id)).thenReturn(true);
        // репозиторий возвращает записи по seq ASC (derived query)
        when(stateRepository.findByTaskIdOrderBySeqAsc(id)).thenReturn(List.of(
                state(task(id), "СОЗДАНА", NOW, 1L),
                state(task(id), "В РАБОТЕ", NOW.plusSeconds(1), 2L),
                state(task(id), "ГОТОВА", NOW.plusSeconds(2), 3L)));

        List<TaskState> history = service.getHistory(id);

        assertThat(history)
                .extracting(TaskState::seq)
                .containsExactly(1L, 2L, 3L);
        assertThat(history)
                .extracting(TaskState::state)
                .containsExactly("СОЗДАНА", "В РАБОТЕ", "ГОТОВА");
        assertThat(history)
                .extracting(TaskState::startedAt)
                .containsExactly(NOW, NOW.plusSeconds(1), NOW.plusSeconds(2));
        assertThat(history)
                .allSatisfy(s -> assertThat(s.taskId()).isEqualTo(id));
    }

    @Test
    void getHistoryThrowsWhenTaskNotFound() {
        UUID id = UUID.randomUUID();
        when(taskRepository.existsById(id)).thenReturn(false);

        assertThatThrownBy(() -> service.getHistory(id))
                .isInstanceOf(TaskNotFoundException.class);
    }

    // --- getCurrentState (AC-04) ---

    @Test
    void getCurrentStateReturnsMaxSeqRecord() {
        UUID id = UUID.randomUUID();
        when(taskRepository.existsById(id)).thenReturn(true);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task(id), "В РАБОТЕ", NOW.plusSeconds(5), 3L)));

        TaskState response = service.getCurrentState(id);

        assertThat(response.state()).isEqualTo("В РАБОТЕ");
        assertThat(response.startedAt()).isEqualTo(NOW.plusSeconds(5));
        assertThat(response.seq()).isEqualTo(3L);
        assertThat(response.taskId()).isEqualTo(id);
    }

    @Test
    void getCurrentStateThrowsWhenTaskNotFound() {
        UUID id = UUID.randomUUID();
        when(taskRepository.existsById(id)).thenReturn(false);

        assertThatThrownBy(() -> service.getCurrentState(id))
                .isInstanceOf(TaskNotFoundException.class);
    }

    @Test
    void getCurrentStateThrowsOnEmptyHistory() {
        UUID id = UUID.randomUUID();
        when(taskRepository.existsById(id)).thenReturn(true);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getCurrentState(id))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(id.toString());
    }

    // --- changeState (AC-03) ---

    @Test
    void changeStateAddsRecordWithSeqMaxPlusOne() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.domain.Task task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, "СОЗДАНА", NOW, 1L)));
        when(stateRepository.save(any(net.tyt.process.model.domain.TaskState.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        TaskState response = service.changeState(id, new TaskState(null, null, "В РАБОТЕ", null, null));

        ArgumentCaptor<net.tyt.process.model.domain.TaskState> stateCaptor =
                ArgumentCaptor.forClass(net.tyt.process.model.domain.TaskState.class);
        verify(stateRepository).save(stateCaptor.capture());
        net.tyt.process.model.domain.TaskState added = stateCaptor.getValue();
        assertThat(added.getTask().getId()).isEqualTo(id);
        assertThat(added.getId()).isNotNull();
        assertThat(added.getState()).isEqualTo("В РАБОТЕ");
        assertThat(added.getStartedAt()).isEqualTo(NOW);
        assertThat(added.getSeq()).isEqualTo(2L);

        assertThat(response.state()).isEqualTo("В РАБОТЕ");
        assertThat(response.startedAt()).isEqualTo(NOW);
        assertThat(response.seq()).isEqualTo(2L);
        assertThat(response.taskId()).isEqualTo(id);
    }

    @Test
    void changeStateIgnoresSystemFieldsFromRequest() {
        UUID id = UUID.randomUUID();
        UUID requestedStateId = UUID.randomUUID();
        Instant requestedStartedAt = NOW.plusSeconds(42);
        net.tyt.process.model.domain.Task task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, "СОЗДАНА", NOW, 1L)));
        when(stateRepository.save(any(net.tyt.process.model.domain.TaskState.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        service.changeState(id,
                new TaskState(requestedStateId, id, "В РАБОТЕ", requestedStartedAt, 99L));

        ArgumentCaptor<net.tyt.process.model.domain.TaskState> stateCaptor =
                ArgumentCaptor.forClass(net.tyt.process.model.domain.TaskState.class);
        verify(stateRepository).save(stateCaptor.capture());
        net.tyt.process.model.domain.TaskState added = stateCaptor.getValue();
        // id — системный (новый UUID), startedAt — из Clock, seq — max + 1
        assertThat(added.getId()).isNotEqualTo(requestedStateId);
        assertThat(added.getStartedAt()).isEqualTo(NOW).isNotEqualTo(requestedStartedAt);
        assertThat(added.getSeq()).isEqualTo(2L);
        assertThat(added.getTask().getId()).isEqualTo(id);
    }

    @Test
    void changeStateThrowsWhenTaskNotFound() {
        UUID id = UUID.randomUUID();
        when(taskRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.changeState(id, new TaskState(null, id, "В РАБОТЕ", null, null)))
                .isInstanceOf(TaskNotFoundException.class);
    }

    @Test
    void changeStateDoesNotDeduplicateRepeats() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.domain.Task task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, "СОЗДАНА", NOW, 1L)));
        when(stateRepository.save(any(net.tyt.process.model.domain.TaskState.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        service.changeState(id, new TaskState(null, id, "В РАБОТЕ", null, null));
        service.changeState(id, new TaskState(null, id, "В РАБОТЕ", null, null));

        // append-only: повтор того же состояния — ещё одна запись
        verify(stateRepository, times(2)).save(any(net.tyt.process.model.domain.TaskState.class));
    }

    @Test
    void changeStatePropagatesSeqUniqueConstraintConflict() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.domain.Task task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, "СОЗДАНА", NOW, 1L)));
        when(stateRepository.save(any(net.tyt.process.model.domain.TaskState.class)))
                .thenThrow(new DataIntegrityViolationException(
                        "Violation of UNIQUE or PRIMARY KEY constraint: uq_task_state_task_seq"));

        // конфликт UNIQUE (task_id, seq) при параллельных changeState —
        // пробрасывается наверх (→ 500, design.md §6.3/§17)
        assertThatThrownBy(() -> service.changeState(id, new TaskState(null, id, "В РАБОТЕ", null, null)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_task_state_task_seq");
    }

    /** Отсоединённая (детached) сущность Task с заданным id — для мок-сценариев. */
    private static net.tyt.process.model.domain.Task task(UUID id) {
        return net.tyt.process.model.domain.Task.fromDto(
                new Task(id, "Задача", Urgency.LOW, null, NOW));
    }
}
