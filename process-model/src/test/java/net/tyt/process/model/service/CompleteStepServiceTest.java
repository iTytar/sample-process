package net.tyt.process.model.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import net.tyt.process.model.client.EngineOutcome;
import net.tyt.process.model.client.ProcessEngineClient;
import net.tyt.process.model.domain.Urgency;
import net.tyt.process.model.exception.EngineResponseException;
import net.tyt.process.model.exception.EngineUnavailableException;
import net.tyt.process.model.exception.TaskHasNoActiveStepException;
import net.tyt.process.model.exception.TaskNotFoundException;
import net.tyt.process.model.exception.TaskNotInProcessException;
import net.tyt.process.model.repository.TaskRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Unit-тесты {@link CompleteStepService} (TASK-013, T-04, ADR-003/ADR-005):
 * 200 (OK), 404 (задача), 409×3 (нет процесса / нет активного шага /
 * самоисцеление по 404 «нет инстанса» / «нет шага с id»), 502 (ошибка
 * движка), 503 (движок недоступен), передача цели клика (первый активный
 * шаг, ADR-005) и self-healing-вызовы трекера. Мок-сервисы, без
 * Spring-контекста.
 */
@ExtendWith(MockitoExtension.class)
class CompleteStepServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final String PI = "pi-123";
    private static final String STEP_ID = "stepA";
    private static final String STEP_NAME = "Шаг А";

    @Mock
    private TaskRepository taskRepository;

    @Mock
    private ProcessStepService processStepService;

    @Mock
    private ProcessEngineClient processEngineClient;

    private CompleteStepService service;

    @BeforeEach
    void setUp() {
        service = new CompleteStepService(taskRepository, processStepService,
                processEngineClient);
    }

    private static net.tyt.process.model.domain.Task task(UUID id, String pi) {
        // fromDto зеркалит id (process-поля из DTO не переносятся) →
        // processInstanceId устанавливаем явно
        net.tyt.process.model.domain.Task task =
                net.tyt.process.model.domain.Task.fromDto(
                        new net.tyt.process.model.dto.Task(id, "Задача", Urgency.LOW,
                                null, NOW, false, null, null));
        task.setProcessInstanceId(pi);
        return task;
    }

    private static net.tyt.process.model.domain.ProcessStep step() {
        net.tyt.process.model.domain.ProcessStep step =
                org.mockito.Mockito.mock(net.tyt.process.model.domain.ProcessStep.class);
        when(step.getStepId()).thenReturn(STEP_ID);
        when(step.getStepName()).thenReturn(STEP_NAME);
        return step;
    }

    @Test
    void okReturnsTaskWithFirstActiveStep() {
        UUID id = UUID.randomUUID();
        when(taskRepository.findById(id)).thenReturn(Optional.of(task(id, PI)));
        net.tyt.process.model.domain.ProcessStep target = step();
        when(processStepService.firstActiveStep(PI)).thenReturn(Optional.of(target));
        when(processEngineClient.completeStep(PI, STEP_ID, STEP_NAME))
                .thenReturn(EngineOutcome.ok());

        net.tyt.process.model.dto.Task result = service.completeStep(id);

        // цель клика — шаг из трекера (первый по startedAt ASC, ADR-005),
        // id/имя передаются движку (FR-02/AC-02)
        verify(processEngineClient).completeStep(PI, STEP_ID, STEP_NAME);
        verifyNoMoreInteractions(taskRepository);
        // 200 + Task; pi != null → acknoledged = false (ADR-006 §4)
        assertThat(result.id()).isEqualTo(id);
        assertThat(result.processInstanceId()).isEqualTo(PI);
        assertThat(result.acknoledged()).isFalse();
    }

    @Test
    void taskNotFoundThrows404() {
        UUID id = UUID.randomUUID();
        when(taskRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.completeStep(id))
                .isInstanceOf(TaskNotFoundException.class)
                .hasMessage("Задача не найдена: " + id);
        verifyNoInteractions(processStepService, processEngineClient);
    }

    @Test
    void taskWithoutProcessThrows409NotInProcess() {
        UUID id = UUID.randomUUID();
        when(taskRepository.findById(id)).thenReturn(Optional.of(task(id, null)));

        assertThatThrownBy(() -> service.completeStep(id))
                .isInstanceOf(TaskNotInProcessException.class)
                .hasMessage("У задачи нет запущенного процесса");
        verifyNoInteractions(processStepService, processEngineClient);
    }

    @Test
    void emptyTrackerThrows409NoActiveStep() {
        UUID id = UUID.randomUUID();
        when(taskRepository.findById(id)).thenReturn(Optional.of(task(id, PI)));
        when(processStepService.firstActiveStep(PI)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.completeStep(id))
                .isInstanceOf(TaskHasNoActiveStepException.class)
                .hasMessage("Активный (ожидающий) шаг не найден: задача " + id);
        verifyNoInteractions(processEngineClient);
        // трекер не изменяется (он уже пуст)
        verify(processStepService).firstActiveStep(PI);
        verifyNoMoreInteractions(processStepService);
    }

    @Test
    void instanceNotFoundSelfHealsWholeTrackerAndThrows409() {
        // 404 «нет инстанса» → deleteAllByProcessInstanceId + 409 (design §8)
        UUID id = UUID.randomUUID();
        when(taskRepository.findById(id)).thenReturn(Optional.of(task(id, PI)));
        net.tyt.process.model.domain.ProcessStep target = step();
        when(processStepService.firstActiveStep(PI)).thenReturn(Optional.of(target));
        when(processEngineClient.completeStep(PI, STEP_ID, STEP_NAME))
                .thenReturn(EngineOutcome.instanceNotFound());

        assertThatThrownBy(() -> service.completeStep(id))
                .isInstanceOf(TaskHasNoActiveStepException.class)
                .hasMessage("Процесс уже завершён или удалён: " + PI);

        verify(processStepService).clearProcess(PI);
        verifyNoMoreInteractions(processStepService);
    }

    @Test
    void stepNotFoundSelfHealsSingleRowAndThrows409() {
        // 404 «нет шага с id» → deleteByProcessInstanceIdAndStepId + 409 (design §8,
        // R10 — то же поведение для нераспознанного 404)
        UUID id = UUID.randomUUID();
        when(taskRepository.findById(id)).thenReturn(Optional.of(task(id, PI)));
        net.tyt.process.model.domain.ProcessStep target = step();
        when(processStepService.firstActiveStep(PI)).thenReturn(Optional.of(target));
        when(processEngineClient.completeStep(PI, STEP_ID, STEP_NAME))
                .thenReturn(EngineOutcome.stepNotFound());

        assertThatThrownBy(() -> service.completeStep(id))
                .isInstanceOf(TaskHasNoActiveStepException.class)
                .hasMessage("Шаг уже завершён: " + PI);

        verify(processStepService).removeStep(PI, STEP_ID);
        verifyNoMoreInteractions(processStepService);
    }

    @Test
    void engineErrorThrows502() {
        UUID id = UUID.randomUUID();
        when(taskRepository.findById(id)).thenReturn(Optional.of(task(id, PI)));
        net.tyt.process.model.domain.ProcessStep target = step();
        when(processStepService.firstActiveStep(PI)).thenReturn(Optional.of(target));
        when(processEngineClient.completeStep(PI, STEP_ID, STEP_NAME))
                .thenReturn(EngineOutcome.engineError(500));

        assertThatThrownBy(() -> service.completeStep(id))
                .isInstanceOf(EngineResponseException.class)
                .hasMessage("Движок процессов вернул ошибку (код 500)");
        // самоисцеления нет (движок ответил, но с ошибкой)
        verify(processStepService).firstActiveStep(PI);
        verifyNoMoreInteractions(processStepService);
    }

    @Test
    void engineErrorKeepsHttpStatus() {
        UUID id = UUID.randomUUID();
        when(taskRepository.findById(id)).thenReturn(Optional.of(task(id, PI)));
        net.tyt.process.model.domain.ProcessStep target = step();
        when(processStepService.firstActiveStep(PI)).thenReturn(Optional.of(target));
        when(processEngineClient.completeStep(PI, STEP_ID, STEP_NAME))
                .thenReturn(EngineOutcome.engineError(503));

        assertThatThrownBy(() -> service.completeStep(id))
                .isInstanceOf(EngineResponseException.class)
                .extracting(e -> ((EngineResponseException) e).getHttpStatus())
                .isEqualTo(503);
    }

    @Test
    void unavailableThrows503() {
        UUID id = UUID.randomUUID();
        when(taskRepository.findById(id)).thenReturn(Optional.of(task(id, PI)));
        net.tyt.process.model.domain.ProcessStep target = step();
        when(processStepService.firstActiveStep(PI)).thenReturn(Optional.of(target));
        when(processEngineClient.completeStep(PI, STEP_ID, STEP_NAME))
                .thenReturn(EngineOutcome.unavailable());

        assertThatThrownBy(() -> service.completeStep(id))
                .isInstanceOf(EngineUnavailableException.class)
                .hasMessage("Движок процессов временно недоступен");
        verifyNoMoreInteractions(processStepService);
    }

    @Test
    void stepNameNullIsForwardedToEngine() {
        // шаг без имени (R8): null-имя передаётся движку (завершение по id)
        UUID id = UUID.randomUUID();
        when(taskRepository.findById(id)).thenReturn(Optional.of(task(id, PI)));
        net.tyt.process.model.domain.ProcessStep noName =
                org.mockito.Mockito.mock(net.tyt.process.model.domain.ProcessStep.class);
        when(noName.getStepId()).thenReturn(STEP_ID);
        when(noName.getStepName()).thenReturn(null);
        when(processStepService.firstActiveStep(PI)).thenReturn(Optional.of(noName));
        when(processEngineClient.completeStep(PI, STEP_ID, null))
                .thenReturn(EngineOutcome.ok());

        service.completeStep(id);

        verify(processEngineClient).completeStep(PI, STEP_ID, null);
    }
}
