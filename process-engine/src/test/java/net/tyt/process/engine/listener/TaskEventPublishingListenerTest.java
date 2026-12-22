package net.tyt.process.engine.listener;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import net.tyt.process.engine.event.TaskEvent;
import net.tyt.process.common.event.TaskEventPayload;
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
 * Unit-тесты {@link TaskEventPublishingListener} (design.md §12.1, AC-03/AC-04 часть).
 * Без Spring-контекста: mock {@link DelegateExecution}, {@link TaskEventPublisher}.
 *
 * <p>Ревизия 6 (DEC-018): node-уровень всегда несёт {@code taskId = null} (и в
 * {@code STARTED}, и в {@code COMPLETED}); {@link TaskService} не используется и не
 * мокается, метод {@code resolveTaskId(...)} удалён.
 */
@ExtendWith(MockitoExtension.class)
class TaskEventPublishingListenerTest {

    private static final String PI_ID = "01a2b3c4-d5e6-4f78-9a1b-cdef01234567";
    private static final String TASK_KEY = "sampleTask";
    private static final String BUSINESS_KEY = "0f8fad5b-d9cb-469f-a165-70867728950e";
    private static final String TASK_NAME = "Sample auto task (demo)";

    @Mock
    private TaskEventPublisher publisher;

    private TaskEventPublishingListener listener;

    @BeforeEach
    void setUp() {
        listener = new TaskEventPublishingListener(publisher);
    }

    private DelegateExecution execution(String eventName) {
        DelegateExecution execution = mock(DelegateExecution.class);
        when(execution.getEventName()).thenReturn(eventName);
        // processInstanceId/activityId используются только для start/end;
        // для прочих событий (публикация не происходит) они могут быть не задействованы →
        // lenient, чтобы не падать по UnnecessaryStubbing (strictness Mockito).
        lenient().when(execution.getProcessInstanceId()).thenReturn(PI_ID);
        lenient().when(execution.getCurrentActivityId()).thenReturn(TASK_KEY);
        // TASK-010 (DEC-002): taskName = getCurrentActivityName() — имя узла (node-level)
        lenient().when(execution.getCurrentActivityName()).thenReturn(TASK_NAME);
        // TASK-008/ADR-002: businessKey = processVariable "taskId" (== id задачи)
        lenient().when(execution.getVariable("taskId")).thenReturn(BUSINESS_KEY);
        return execution;
    }

    @Test
    void startEventPublishesStartedWithNullTaskId() {
        DelegateExecution execution = execution(ExecutionListener.EVENTNAME_START);

        listener.notify(execution);

        ArgumentCaptor<TaskEvent> eventCaptor = ArgumentCaptor.forClass(TaskEvent.class);
        ArgumentCaptor<TaskEventPayload> payloadCaptor =
                ArgumentCaptor.forClass(TaskEventPayload.class);
        verify(publisher).publish(eventCaptor.capture(), payloadCaptor.capture());
        assertThat(eventCaptor.getValue()).isEqualTo(TaskEvent.STARTED);
        TaskEventPayload payload = payloadCaptor.getValue();
        assertThat(payload.processInstanceId()).isEqualTo(PI_ID);
        assertThat(payload.taskDefinitionKey()).isEqualTo(TASK_KEY);
        // node-уровень: taskId = null всегда (не через TaskService) — DEC-018
        assertThat(payload.taskId()).isNull();
        assertThat(payload.eventType()).isEqualTo(TaskEvent.STARTED.name());
        assertThat(payload.timestamp()).isNotNull();
        // TASK-008/ADR-002: businessKey = id задачи (из переменной taskId)
        assertThat(payload.businessKey()).isEqualTo(BUSINESS_KEY);
        // TASK-010 (DEC-002): node-level STARTED несёт имя узла (из getCurrentActivityName)
        assertThat(payload.taskName()).isEqualTo(TASK_NAME);
    }
    @Test
    void endEventPublishesCompletedWithNullTaskId() {
        DelegateExecution execution = execution(ExecutionListener.EVENTNAME_END);

        listener.notify(execution);

        ArgumentCaptor<TaskEvent> eventCaptor = ArgumentCaptor.forClass(TaskEvent.class);
        ArgumentCaptor<TaskEventPayload> payloadCaptor =
                ArgumentCaptor.forClass(TaskEventPayload.class);
        verify(publisher).publish(eventCaptor.capture(), payloadCaptor.capture());
        assertThat(eventCaptor.getValue()).isEqualTo(TaskEvent.COMPLETED);
        TaskEventPayload payload = payloadCaptor.getValue();
        // node-уровень: taskId = null всегда (не через TaskService) — DEC-018
        assertThat(payload.taskId()).isNull();
        assertThat(payload.processInstanceId()).isEqualTo(PI_ID);
        assertThat(payload.taskDefinitionKey()).isEqualTo(TASK_KEY);
        assertThat(payload.eventType()).isEqualTo(TaskEvent.COMPLETED.name());
        assertThat(payload.timestamp()).isNotNull();
        // TASK-008/ADR-002: businessKey = id задачи (из переменной taskId)
        assertThat(payload.businessKey()).isEqualTo(BUSINESS_KEY);
        // TASK-010 (DEC-002): node-level COMPLETED несёт имя узла (из getCurrentActivityName)
        assertThat(payload.taskName()).isEqualTo(TASK_NAME);
    }
    @Test
    void differentEventDoesNotPublish() {
        DelegateExecution execution = execution("close");

        listener.notify(execution);

        verifyNoInteractions(publisher);
    }

    @Test
    void startEventPublishesNullBusinessKeyWhenTaskVariableAbsent() {
        // Процесс запущен без задачи (variable "taskId" не установлена): businessKey = null
        DelegateExecution execution = mock(DelegateExecution.class);
        when(execution.getEventName()).thenReturn(ExecutionListener.EVENTNAME_START);
        lenient().when(execution.getProcessInstanceId()).thenReturn(PI_ID);
        lenient().when(execution.getCurrentActivityId()).thenReturn(TASK_KEY);

        listener.notify(execution);

        ArgumentCaptor<TaskEventPayload> payloadCaptor =
                ArgumentCaptor.forClass(TaskEventPayload.class);
        verify(publisher).publish(any(TaskEvent.class), payloadCaptor.capture());
        assertThat(payloadCaptor.getValue().businessKey()).isNull();
    }

    @Test
    void startEventFallsBackToActivityIdWhenActivityNameNull() {
        // TASK-010 (DEC-002): getCurrentActivityName() == null → taskName = getCurrentActivityId()
        DelegateExecution execution = mock(DelegateExecution.class);
        when(execution.getEventName()).thenReturn(ExecutionListener.EVENTNAME_START);
        lenient().when(execution.getProcessInstanceId()).thenReturn(PI_ID);
        lenient().when(execution.getCurrentActivityId()).thenReturn(TASK_KEY);
        lenient().when(execution.getCurrentActivityName()).thenReturn(null);

        listener.notify(execution);

        ArgumentCaptor<TaskEventPayload> payloadCaptor =
                ArgumentCaptor.forClass(TaskEventPayload.class);
        verify(publisher).publish(any(TaskEvent.class), payloadCaptor.capture());
        assertThat(payloadCaptor.getValue().taskName()).isEqualTo(TASK_KEY);
    }

    @Test
    void startEventFallsBackToActivityIdWhenActivityNameBlank() {
        // TASK-010 (DEC-002): getCurrentActivityName() == blank → taskName = getCurrentActivityId()
        DelegateExecution execution = mock(DelegateExecution.class);
        when(execution.getEventName()).thenReturn(ExecutionListener.EVENTNAME_START);
        lenient().when(execution.getProcessInstanceId()).thenReturn(PI_ID);
        lenient().when(execution.getCurrentActivityId()).thenReturn(TASK_KEY);
        lenient().when(execution.getCurrentActivityName()).thenReturn("   ");

        listener.notify(execution);

        ArgumentCaptor<TaskEventPayload> payloadCaptor =
                ArgumentCaptor.forClass(TaskEventPayload.class);
        verify(publisher).publish(any(TaskEvent.class), payloadCaptor.capture());
        assertThat(payloadCaptor.getValue().taskName()).isEqualTo(TASK_KEY);
    }
}
