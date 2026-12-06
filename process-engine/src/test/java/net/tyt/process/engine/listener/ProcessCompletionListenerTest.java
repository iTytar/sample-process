package net.tyt.process.engine.listener;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import net.tyt.process.engine.event.TaskEvent;
import net.tyt.process.engine.event.TaskEventPayload;
import net.tyt.process.engine.service.TaskEventPublisher;
import org.camunda.bpm.engine.delegate.DelegateExecution;
import org.camunda.bpm.engine.delegate.ExecutionListener;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Unit-тесты {@link ProcessCompletionListener} (TASK-008, ADR-003): process-level
 * {@code end} → единственное событие {@code PROCESS_COMPLETED} с бизнес-ключом.
 * Без Spring-контекста: mock {@link DelegateExecution}, {@link TaskEventPublisher}.
 */
@ExtendWith(MockitoExtension.class)
class ProcessCompletionListenerTest {

    private static final String PI_ID = "01a2b3c4-d5e6-4f78-9a1b-cdef01234567";
    private static final String BUSINESS_KEY = "0f8fad5b-d9cb-469f-a165-70867728950e";
    private static final String TASK_STATUS = "На согласовании";

    @Mock
    private TaskEventPublisher publisher;

    private ProcessCompletionListener listener;

    @BeforeEach
    void setUp() {
        listener = new ProcessCompletionListener(publisher);
    }

    @Test
    void endEventPublishesProcessCompletedWithBusinessKey() {
        DelegateExecution execution = mock(DelegateExecution.class);
        when(execution.getEventName()).thenReturn(ExecutionListener.EVENTNAME_END);
        when(execution.getProcessInstanceId()).thenReturn(PI_ID);
        when(execution.getVariable("taskId")).thenReturn(BUSINESS_KEY);
        lenient().when(execution.getVariable("taskStatus")).thenReturn(TASK_STATUS);

        listener.notify(execution);

        ArgumentCaptor<TaskEvent> eventCaptor = ArgumentCaptor.forClass(TaskEvent.class);
        ArgumentCaptor<TaskEventPayload> payloadCaptor =
                ArgumentCaptor.forClass(TaskEventPayload.class);
        verify(publisher).publish(eventCaptor.capture(), payloadCaptor.capture());
        assertThat(eventCaptor.getValue()).isEqualTo(TaskEvent.PROCESS_COMPLETED);
        TaskEventPayload payload = payloadCaptor.getValue();
        assertThat(payload.processInstanceId()).isEqualTo(PI_ID);
        // событие уровня процесса: taskId/taskDefinitionKey = null (ADR-003)
        assertThat(payload.taskId()).isNull();
        assertThat(payload.taskDefinitionKey()).isNull();
        assertThat(payload.eventType()).isEqualTo(TaskEvent.PROCESS_COMPLETED);
        assertThat(payload.businessKey()).isEqualTo(BUSINESS_KEY);
        // ADR-009 (ревизия 3, DEC-012): taskStatus переносится и на process-событие
        assertThat(payload.taskStatus()).isEqualTo(TASK_STATUS);
        assertThat(payload.timestamp()).isNotNull();
    }

    @Test
    void endEventPublishesNullBusinessKeyWhenTaskVariableAbsent() {
        DelegateExecution execution = mock(DelegateExecution.class);
        when(execution.getEventName()).thenReturn(ExecutionListener.EVENTNAME_END);
        when(execution.getProcessInstanceId()).thenReturn(PI_ID);
        // getVariable("taskId") не стаббим → null (процесс запущен без задачи)
        lenient().when(execution.getVariable("taskId")).thenReturn(null);

        listener.notify(execution);

        ArgumentCaptor<TaskEventPayload> payloadCaptor =
                ArgumentCaptor.forClass(TaskEventPayload.class);
        verify(publisher).publish(any(TaskEvent.class), payloadCaptor.capture());
        assertThat(payloadCaptor.getValue().businessKey()).isNull();
    }

    @Test
    void nonEndEventDoesNotPublish() {
        DelegateExecution execution = mock(DelegateExecution.class);
        when(execution.getEventName()).thenReturn(ExecutionListener.EVENTNAME_START);

        listener.notify(execution);

        verifyNoInteractions(publisher);
    }
}
