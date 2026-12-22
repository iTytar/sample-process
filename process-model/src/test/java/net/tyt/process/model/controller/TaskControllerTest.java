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
import net.tyt.process.model.domain.ProcessStep;
import net.tyt.process.model.domain.Task;
import net.tyt.process.model.domain.TaskProcessLink;
import net.tyt.process.model.domain.TaskState;
import net.tyt.process.model.exception.EngineResponseException;
import net.tyt.process.model.exception.EngineUnavailableException;
import net.tyt.process.model.exception.TaskAlreadyInProcessException;
import net.tyt.process.model.exception.TaskHasNoActiveStepException;
import net.tyt.process.model.exception.TaskNotFoundException;
import net.tyt.process.model.exception.TaskNotInProcessException;
import net.tyt.process.model.service.CompleteStepService;
import net.tyt.process.model.service.TaskService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Unit-тесты {@link TaskController} — тонкий контроллер (детализация T-16,
 * ADR-007, ревизия 2; TASK-013, ADR-003/ADR-006):
 * эндпоинт {@code POST /api/v1/tasks/{id}/process} делегирует в
 * {@link TaskService#associateProcess(UUID, TaskProcessLink)};
 * новый {@code POST /api/v1/tasks/{id}/complete-step} (без тела) делегирует
 * в {@link CompleteStepService#completeStep(UUID)}; {@code PUT /state} —
 * новое тело {@code {"state":{"id"?,"name"}}} (ADR-006 §6). Исключения
 * пробрасываются в {@code GlobalExceptionHandler}.
 */
@ExtendWith(MockitoExtension.class)
class TaskControllerTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    @Mock
    private TaskService taskService;

    @Mock
    private CompleteStepService completeStepService;

    private TaskController controller;

    @BeforeEach
    void setUp() {
        controller = new TaskController(taskService, completeStepService);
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

    // --- POST /{id}/complete-step (TASK-013, ADR-003) ---

    @Test
    void completeStepDelegatesWithoutBodyAndReturnsTask() {
        UUID id = UUID.randomUUID();
        Task dto = new Task(id, "Задача", Urgency.LOW, null, NOW, false,
                "sampleProcess", "pi-123");
        when(completeStepService.completeStep(id)).thenReturn(dto);

        Task response = controller.completeStep(id);

        verify(completeStepService).completeStep(id);
        assertThat(response).isEqualTo(dto);
    }

    @Test
    void completeStepPropagatesNotFound() {
        UUID id = UUID.randomUUID();
        when(completeStepService.completeStep(id))
                .thenThrow(new TaskNotFoundException(id));

        assertThatThrownBy(() -> controller.completeStep(id))
                .isInstanceOf(TaskNotFoundException.class);
    }

    @Test
    void completeStepPropagatesNotInProcess() {
        UUID id = UUID.randomUUID();
        when(completeStepService.completeStep(id))
                .thenThrow(new TaskNotInProcessException(id));

        assertThatThrownBy(() -> controller.completeStep(id))
                .isInstanceOf(TaskNotInProcessException.class);
    }

    @Test
    void completeStepPropagatesNoActiveStep() {
        UUID id = UUID.randomUUID();
        when(completeStepService.completeStep(id))
                .thenThrow(new TaskHasNoActiveStepException(id));

        assertThatThrownBy(() -> controller.completeStep(id))
                .isInstanceOf(TaskHasNoActiveStepException.class);
    }

    @Test
    void completeStepPropagatesEngineResponse() {
        UUID id = UUID.randomUUID();
        when(completeStepService.completeStep(id))
                .thenThrow(new EngineResponseException(500));

        assertThatThrownBy(() -> controller.completeStep(id))
                .isInstanceOf(EngineResponseException.class);
    }

    @Test
    void completeStepPropagatesEngineUnavailable() {
        UUID id = UUID.randomUUID();
        when(completeStepService.completeStep(id))
                .thenThrow(new EngineUnavailableException());

        assertThatThrownBy(() -> controller.completeStep(id))
                .isInstanceOf(EngineUnavailableException.class);
    }

    // --- PUT /{id}/state: новое тело {"state":{"id"?,"name"}} (ADR-006 §6) ---

    @Test
    void changeStateDelegatesNewBodyAndReturnsRecord() {
        UUID id = UUID.randomUUID();
        TaskState request = new TaskState(null, null,
                new ProcessStep("stepA", "Шаг А"), null, null);
        TaskState saved = new TaskState(UUID.randomUUID(), id,
                new ProcessStep("stepA", "Шаг А"), NOW, 2L);
        when(taskService.changeState(id, request)).thenReturn(saved);

        TaskState response = controller.changeState(id, request);

        verify(taskService).changeState(id, request);
        assertThat(response).isEqualTo(saved);
    }

    @Test
    void changeStateWithoutIdDelegatesNullId() {
        // id опционален (ADR-006 §6): {"state":{"name":"..."}} → id = null
        UUID id = UUID.randomUUID();
        TaskState request = new TaskState(null, null,
                new ProcessStep(null, "В РАБОТЕ"), null, null);
        TaskState saved = new TaskState(UUID.randomUUID(), id,
                new ProcessStep(null, "В РАБОТЕ"), NOW, 2L);
        when(taskService.changeState(id, request)).thenReturn(saved);

        TaskState response = controller.changeState(id, request);

        verify(taskService).changeState(id, request);
        assertThat(response.state().id()).isNull();
        assertThat(response.state().name()).isEqualTo("В РАБОТЕ");
    }

    @Test
    void changeStatePropagatesNotFound() {
        UUID id = UUID.randomUUID();
        TaskState request = new TaskState(null, null,
                new ProcessStep(null, "В РАБОТЕ"), null, null);
        when(taskService.changeState(id, request))
                .thenThrow(new TaskNotFoundException(id));

        assertThatThrownBy(() -> controller.changeState(id, request))
                .isInstanceOf(TaskNotFoundException.class);
    }
}
