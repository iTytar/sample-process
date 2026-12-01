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
import net.tyt.process.model.domain.Task;
import net.tyt.process.model.domain.TaskStateHistory;
import net.tyt.process.model.domain.Urgency;
import net.tyt.process.model.dto.TaskCreateRequest;
import net.tyt.process.model.dto.TaskHistoryResponse;
import net.tyt.process.model.dto.TaskResponse;
import net.tyt.process.model.dto.TaskStateChangeRequest;
import net.tyt.process.model.dto.TaskStateEntryResponse;
import net.tyt.process.model.dto.TaskStateResponse;
import net.tyt.process.model.exception.TaskNotFoundException;
import net.tyt.process.model.repository.TaskRepository;
import net.tyt.process.model.repository.TaskStateHistoryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Unit-тесты {@link TaskService} (design.md §14.1): без Spring-контекста,
 * фиксированный {@link Clock}, Mockito + AssertJ.
 */
@ExtendWith(MockitoExtension.class)
class TaskServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    @Mock
    private TaskRepository taskRepository;

    @Mock
    private TaskStateHistoryRepository historyRepository;

    private TaskProperties properties;
    private TaskService service;

    @BeforeEach
    void setUp() {
        properties = new TaskProperties();
        service = new TaskService(taskRepository, historyRepository,
                properties, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    // --- createTask (AC-01, AC-02) ---

    @Test
    void createTaskSavesTaskWithSystemCreatedAtAndSingleInitialHistoryRecord() {
        when(taskRepository.save(any(Task.class))).thenAnswer(inv -> inv.getArgument(0));
        when(historyRepository.save(any(TaskStateHistory.class))).thenAnswer(inv -> inv.getArgument(0));

        TaskResponse response =
                service.createTask(new TaskCreateRequest("Мигрировать сервис", Urgency.HIGH, "ivan.petrov"));

        ArgumentCaptor<Task> taskCaptor = ArgumentCaptor.forClass(Task.class);
        verify(taskRepository).save(taskCaptor.capture());
        Task savedTask = taskCaptor.getValue();
        assertThat(savedTask.getId()).isNotNull();
        assertThat(savedTask.getName()).isEqualTo("Мигрировать сервис");
        assertThat(savedTask.getUrgency()).isEqualTo(Urgency.HIGH);
        assertThat(savedTask.getAssignee()).isEqualTo("ivan.petrov");
        assertThat(savedTask.getCreatedAt()).isEqualTo(NOW);

        // ровно одна начальная запись истории (state = initialState, startedAt = now)
        ArgumentCaptor<TaskStateHistory> historyCaptor = ArgumentCaptor.forClass(TaskStateHistory.class);
        verify(historyRepository).save(historyCaptor.capture());
        TaskStateHistory initial = historyCaptor.getValue();
        assertThat(initial.getTaskId()).isEqualTo(savedTask.getId());
        assertThat(initial.getState()).isEqualTo("СОЗДАНА");
        assertThat(initial.getStartedAt()).isEqualTo(NOW);

        assertThat(response.id()).isEqualTo(savedTask.getId());
        assertThat(response.name()).isEqualTo("Мигрировать сервис");
        assertThat(response.createdAt()).isEqualTo(NOW);
        verifyNoMoreInteractions(taskRepository, historyRepository);
    }

    @Test
    void createTaskUsesInitialStateFromTaskProperties() {
        properties.getTask().setInitialState("НОВАЯ");
        when(taskRepository.save(any(Task.class))).thenAnswer(inv -> inv.getArgument(0));
        when(historyRepository.save(any(TaskStateHistory.class))).thenAnswer(inv -> inv.getArgument(0));

        service.createTask(new TaskCreateRequest("Задача", Urgency.LOW, null));

        ArgumentCaptor<TaskStateHistory> historyCaptor = ArgumentCaptor.forClass(TaskStateHistory.class);
        verify(historyRepository).save(historyCaptor.capture());
        assertThat(historyCaptor.getValue().getState()).isEqualTo("НОВАЯ");
    }

    // --- getTask ---

    @Test
    void getTaskReturnsDtoWhenFound() {
        Task task = new Task("Задача", Urgency.LOW, null, NOW);
        when(taskRepository.findById(task.getId())).thenReturn(Optional.of(task));

        TaskResponse response = service.getTask(task.getId());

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
    void getHistoryReturnsRecordsInRepositoryOrder() {
        UUID id = UUID.randomUUID();
        when(taskRepository.existsById(id)).thenReturn(true);
        when(historyRepository.findByTaskIdOrderByStartedAtAscIdAsc(id)).thenReturn(List.of(
                new TaskStateHistory(id, "СОЗДАНА", NOW),
                new TaskStateHistory(id, "В РАБОТЕ", NOW.plusSeconds(1)),
                new TaskStateHistory(id, "ГОТОВА", NOW.plusSeconds(2))));

        TaskHistoryResponse response = service.getHistory(id);

        assertThat(response.taskId()).isEqualTo(id);
        assertThat(response.states())
                .extracting(TaskStateEntryResponse::state)
                .containsExactly("СОЗДАНА", "В РАБОТЕ", "ГОТОВА");
        assertThat(response.states())
                .extracting(TaskStateEntryResponse::startedAt)
                .containsExactly(NOW, NOW.plusSeconds(1), NOW.plusSeconds(2));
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
    void getCurrentStateReturnsLastHistoryRecord() {
        UUID id = UUID.randomUUID();
        when(taskRepository.existsById(id)).thenReturn(true);
        when(historyRepository.findFirstByTaskIdOrderByStartedAtDescIdDesc(id))
                .thenReturn(Optional.of(new TaskStateHistory(id, "В РАБОТЕ", NOW.plusSeconds(5))));

        TaskStateResponse response = service.getCurrentState(id);

        assertThat(response.state()).isEqualTo("В РАБОТЕ");
        assertThat(response.startedAt()).isEqualTo(NOW.plusSeconds(5));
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
        when(historyRepository.findFirstByTaskIdOrderByStartedAtDescIdDesc(id))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getCurrentState(id))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(id.toString());
    }

    // --- changeState (AC-03) ---

    @Test
    void changeStateAddsHistoryRecordWithCurrentTime() {
        UUID id = UUID.randomUUID();
        when(taskRepository.existsById(id)).thenReturn(true);
        when(historyRepository.save(any(TaskStateHistory.class))).thenAnswer(inv -> inv.getArgument(0));

        TaskStateResponse response = service.changeState(id, new TaskStateChangeRequest("В РАБОТЕ"));

        ArgumentCaptor<TaskStateHistory> historyCaptor = ArgumentCaptor.forClass(TaskStateHistory.class);
        verify(historyRepository).save(historyCaptor.capture());
        TaskStateHistory added = historyCaptor.getValue();
        assertThat(added.getTaskId()).isEqualTo(id);
        assertThat(added.getState()).isEqualTo("В РАБОТЕ");
        assertThat(added.getStartedAt()).isEqualTo(NOW);
        assertThat(response.state()).isEqualTo("В РАБОТЕ");
        assertThat(response.startedAt()).isEqualTo(NOW);
    }

    @Test
    void changeStateThrowsWhenTaskNotFound() {
        UUID id = UUID.randomUUID();
        when(taskRepository.existsById(id)).thenReturn(false);

        assertThatThrownBy(() -> service.changeState(id, new TaskStateChangeRequest("В РАБОТЕ")))
                .isInstanceOf(TaskNotFoundException.class);
    }

    @Test
    void changeStateDoesNotDeduplicateRepeats() {
        UUID id = UUID.randomUUID();
        when(taskRepository.existsById(id)).thenReturn(true);
        when(historyRepository.save(any(TaskStateHistory.class))).thenAnswer(inv -> inv.getArgument(0));

        service.changeState(id, new TaskStateChangeRequest("В РАБОТЕ"));
        service.changeState(id, new TaskStateChangeRequest("В РАБОТЕ"));

        // append-only: повтор того же состояния — ещё одна запись
        verify(historyRepository, times(2)).save(any(TaskStateHistory.class));
    }
}
