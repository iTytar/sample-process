package net.tyt.process.engine.listener;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import net.tyt.process.engine.event.TaskEvent;
import net.tyt.process.engine.event.TaskEventPayload;
import net.tyt.process.engine.service.TaskEventPublisher;
import org.camunda.bpm.engine.TaskService;
import org.camunda.bpm.engine.delegate.DelegateExecution;
import org.camunda.bpm.engine.delegate.ExecutionListener;
import org.camunda.bpm.engine.task.Task;
import org.camunda.bpm.engine.task.TaskQuery;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Unit-тесты {@link TaskEventPublishingListener} (design.md §12.1, AC-03/AC-04 часть).
 * Без Spring-контекста: mock {@link DelegateExecution}, {@link TaskService},
 * {@link TaskEventPublisher}.
 */
@ExtendWith(MockitoExtension.class)
class TaskEventPublishingListenerTest {

    private static final String PI_ID = "01a2b3c4-d5e6-4f78-9a1b-cdef01234567";
    private static final String TASK_KEY = "sampleTask";
    private static final String TASK_ID = "5c8e9f0a-b1c2-4d3e-a5f6-718293445566";

    @Mock
    private TaskEventPublisher publisher;

    @Mock
    private TaskService taskService;

    private TaskEventPublishingListener listener;

    @BeforeEach
    void setUp() {
        listener = new TaskEventPublishingListener(publisher, taskService);
    }

    private DelegateExecution execution(String eventName) {
        DelegateExecution execution = mock(DelegateExecution.class);
        when(execution.getEventName()).thenReturn(eventName);
        // processInstanceId/activityId используются только для start/end;
        // для прочих событий (публикация не происходит) они могут быть не задействованы →
        // lenient, чтобы не падать по UnnecessaryStubbing (strictness Mockito).
        lenient().when(execution.getProcessInstanceId()).thenReturn(PI_ID);
        lenient().when(execution.getCurrentActivityId()).thenReturn(TASK_KEY);
        return execution;
    }

    private void stubTaskQuery(String taskId) {
        TaskQuery query = mock(TaskQuery.class);
        when(taskService.createTaskQuery()).thenReturn(query);
        when(query.processInstanceId(PI_ID)).thenReturn(query);
        when(query.taskDefinitionKey(TASK_KEY)).thenReturn(query);
        if (taskId == null) {
            when(query.list()).thenReturn(List.of());
        } else {
            Task task = mock(Task.class);
            when(task.getId()).thenReturn(taskId);
            when(query.list()).thenReturn(List.of(task));
        }
    }

    @Test
    void startEventPublishesStarted() {
        stubTaskQuery(TASK_ID);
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
        assertThat(payload.taskId()).isEqualTo(TASK_ID); // в STARTED — не-null
        assertThat(payload.eventType()).isEqualTo(TaskEvent.STARTED);
        assertThat(payload.timestamp()).isNotNull();
    }

    @Test
    void endEventPublishesCompleted() {
        // задача к моменту завершения узла может быть снята → taskId = null (DEC-012)
        stubTaskQuery(null);
        DelegateExecution execution = execution(ExecutionListener.EVENTNAME_END);

        listener.notify(execution);

        ArgumentCaptor<TaskEvent> eventCaptor = ArgumentCaptor.forClass(TaskEvent.class);
        ArgumentCaptor<TaskEventPayload> payloadCaptor =
                ArgumentCaptor.forClass(TaskEventPayload.class);
        verify(publisher).publish(eventCaptor.capture(), payloadCaptor.capture());
        assertThat(eventCaptor.getValue()).isEqualTo(TaskEvent.COMPLETED);
        assertThat(payloadCaptor.getValue().taskId()).isNull();
        assertThat(payloadCaptor.getValue().eventType()).isEqualTo(TaskEvent.COMPLETED);
    }

    @Test
    void differentEventDoesNotPublish() {
        DelegateExecution execution = execution("close");

        listener.notify(execution);

        verifyNoInteractions(publisher);
    }

    @Test
    void completedWhenTaskStillPresentResolvesTaskId() {
        stubTaskQuery(TASK_ID);
        DelegateExecution execution = execution(ExecutionListener.EVENTNAME_END);

        listener.notify(execution);

        ArgumentCaptor<TaskEventPayload> payloadCaptor =
                ArgumentCaptor.forClass(TaskEventPayload.class);
        verify(publisher).publish(org.mockito.ArgumentMatchers.any(), payloadCaptor.capture());
        assertThat(payloadCaptor.getValue().taskId()).isEqualTo(TASK_ID);
    }
}
