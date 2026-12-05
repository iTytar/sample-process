package net.tyt.process.model.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.UUID;

import net.tyt.process.model.domain.Urgency;
import net.tyt.process.model.dto.Task;
import net.tyt.process.model.dto.TaskProcessLink;
import net.tyt.process.model.exception.TaskAlreadyInProcessException;
import net.tyt.process.model.exception.TaskNotFoundException;
import net.tyt.process.model.service.TaskService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Unit-тесты {@link TaskController} — тонкий контроллер (детализация T-16,
 * ADR-007, ревизия 2): эндпоинт {@code POST /api/v1/tasks/{id}/process}
 * делегирует в {@link TaskService#associateProcess(UUID, TaskProcessLink)}
 * и пробрасывает исключения (404/409) в {@code GlobalExceptionHandler}.
 */
@ExtendWith(MockitoExtension.class)
class TaskControllerTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    @Mock
    private TaskService taskService;

    private TaskController controller;

    @BeforeEach
    void setUp() {
        controller = new TaskController(taskService);
    }

    @Test
    void associateProcessDelegatesAndReturnsTask() {
        UUID id = UUID.randomUUID();
        TaskProcessLink link = new TaskProcessLink("sampleProcess", "pi-123");
        Task dto = new Task(id, "Задача", Urgency.LOW, null, NOW, false,
                "sampleProcess", "pi-123");
        when(taskService.associateProcess(id, link)).thenReturn(dto);

        Task response = controller.associateProcess(id, link);

        verify(taskService).associateProcess(id, link);
        assertThat(response).isEqualTo(dto);
    }

    @Test
    void associateProcessPropagatesNotFound() {
        UUID id = UUID.randomUUID();
        TaskProcessLink link = new TaskProcessLink("sampleProcess", "pi-123");
        when(taskService.associateProcess(eq(id), any())).thenThrow(new TaskNotFoundException(id));

        assertThatThrownBy(() -> controller.associateProcess(id, link))
                .isInstanceOf(TaskNotFoundException.class);
    }

    @Test
    void associateProcessPropagatesAlreadyInProcess() {
        UUID id = UUID.randomUUID();
        TaskProcessLink link = new TaskProcessLink("sampleProcess", "pi-123");
        when(taskService.associateProcess(eq(id), any()))
                .thenThrow(new TaskAlreadyInProcessException(id));

        assertThatThrownBy(() -> controller.associateProcess(id, link))
                .isInstanceOf(TaskAlreadyInProcessException.class);
    }
}
