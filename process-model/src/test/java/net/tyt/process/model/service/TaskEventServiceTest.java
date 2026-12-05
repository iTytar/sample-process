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
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import net.tyt.process.model.TaskProperties;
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
 * Unit-тесты {@link TaskEventService} (TASK-008, ADR-004/005): маппинг
 * события→состояния, дедупликация по {@code sourceEventId}, {@code seq = max+1},
 * 404 при отсутствии задачи. Без Spring-контекста, фиксированный {@link Clock}.
 */
@ExtendWith(MockitoExtension.class)
class TaskEventServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final String EVENT_ID = "b2c1e9f0-a1b2-4c3d-e5f6-718293445566";

    @Mock
    private TaskRepository taskRepository;

    @Mock
    private TaskStateRepository stateRepository;

    private TaskProperties properties;
    private TaskEventService service;

    @BeforeEach
    void setUp() {
        properties = new TaskProperties();
        service = new TaskEventService(taskRepository, stateRepository,
                properties, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static net.tyt.process.model.domain.Task task(UUID id) {
        return net.tyt.process.model.domain.Task.fromDto(
                new Task(id, "Задача", Urgency.LOW, null, NOW, false));
    }

    private static net.tyt.process.model.domain.TaskState state(
            net.tyt.process.model.domain.Task task, String state, long seq) {
        return new net.tyt.process.model.domain.TaskState(task, state, NOW, seq);
    }

    @Test
    void applyProcessEventMapsToStateDefaultEventTypeAndAppendsSeqMaxPlusOne() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.domain.Task task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, "СОЗДАНА", 1L)));
        when(stateRepository.save(any(net.tyt.process.model.domain.TaskState.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        net.tyt.process.model.dto.TaskState dto =
                service.applyProcessEvent(id, "TASK_CREATED", EVENT_ID);

        ArgumentCaptor<net.tyt.process.model.domain.TaskState> captor =
                ArgumentCaptor.forClass(net.tyt.process.model.domain.TaskState.class);
        verify(stateRepository).save(captor.capture());
        net.tyt.process.model.domain.TaskState saved = captor.getValue();
        // ADR-005: default = имя eventType
        assertThat(saved.getState()).isEqualTo("TASK_CREATED");
        assertThat(saved.getStartedAt()).isEqualTo(NOW);
        assertThat(saved.getSeq()).isEqualTo(2L);
        assertThat(saved.getSourceEventId()).isEqualTo(EVENT_ID);
        assertThat(saved.getTask().getId()).isEqualTo(id);
        assertThat(dto.state()).isEqualTo("TASK_CREATED");
        assertThat(dto.seq()).isEqualTo(2L);
    }

    @Test
    void applyProcessEventUsesConfiguredMapping() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.domain.Task task = task(id);
        Map<String, String> mapping = new LinkedHashMap<>();
        mapping.put("PROCESS_COMPLETED", "ЗАВЕРШЕНА");
        properties.getTask().setEventStateMapping(mapping);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(false);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, "TASK_CREATED", 2L)));
        when(stateRepository.save(any(net.tyt.process.model.domain.TaskState.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        service.applyProcessEvent(id, "PROCESS_COMPLETED", EVENT_ID);

        ArgumentCaptor<net.tyt.process.model.domain.TaskState> captor =
                ArgumentCaptor.forClass(net.tyt.process.model.domain.TaskState.class);
        verify(stateRepository).save(captor.capture());
        assertThat(captor.getValue().getState()).isEqualTo("ЗАВЕРШЕНА");
        assertThat(captor.getValue().getSeq()).isEqualTo(3L);
    }

    @Test
    void applyProcessEventDeduplicatesBySourceEventId() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.domain.Task task = task(id);
        net.tyt.process.model.domain.TaskState existing = state(task, "TASK_CREATED", 2L);
        // дедупликация: запись с таким (task_id, sourceEventId) уже есть → idempotent skip
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.existsByTaskIdAndSourceEventId(id, EVENT_ID)).thenReturn(true);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(existing));

        net.tyt.process.model.dto.TaskState dto =
                service.applyProcessEvent(id, "PROCESS_COMPLETED", EVENT_ID);

        // повторная обработка события не сохраняет дубль
        verify(stateRepository, never()).save(any(net.tyt.process.model.domain.TaskState.class));
        assertThat(dto.seq()).isEqualTo(2L);
        assertThat(dto.state()).isEqualTo("TASK_CREATED");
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

        service.applyProcessEvent(id, "STARTED", EVENT_ID);

        ArgumentCaptor<net.tyt.process.model.domain.TaskState> captor =
                ArgumentCaptor.forClass(net.tyt.process.model.domain.TaskState.class);
        verify(stateRepository).save(captor.capture());
        assertThat(captor.getValue().getSeq()).isEqualTo(1L);
    }

    @Test
    void applyProcessEventThrowsWhenTaskNotFound() {
        UUID id = UUID.randomUUID();
        when(taskRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.applyProcessEvent(id, "STARTED", EVENT_ID))
                .isInstanceOf(TaskNotFoundException.class)
                .hasMessage("Задача не найдена: " + id);
    }
}
