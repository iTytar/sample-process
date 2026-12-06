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
import org.camunda.bpm.engine.delegate.DelegateTask;
import org.camunda.bpm.engine.delegate.TaskListener;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Unit-тесты {@link TaskEventPublishingTaskListener} (design.md §12.1, AC-03/AC-04
 * часть; добавлен в ревизии 6, DEC-018 — task-уровень). Без Spring-контекста:
 * mock {@link DelegateTask}, {@link TaskEventPublisher}.
 *
 * <p>Task-уровень несёт {@code taskId = delegateTask.getId()} — <b>не-null</b> и в
 * {@code TASK_CREATED}, и в {@code TASK_COMPLETED} (ресурс Camunda {@code Task}
 * существует в момент события).
 */
@ExtendWith(MockitoExtension.class)
class TaskEventPublishingTaskListenerTest {

    private static final String PI_ID = "01a2b3c4-d5e6-4f78-9a1b-cdef01234567";
    private static final String TASK_KEY = "sampleTask";
    private static final String TASK_ID = "5c8e9f0a-b1c2-4d3e-a5f6-718293445566";
    private static final String BUSINESS_KEY = "0f8fad5b-d9cb-469f-a165-70867728950e";
    private static final String TASK_STATUS = "На согласовании";

    @Mock
    private TaskEventPublisher publisher;

    private TaskEventPublishingTaskListener listener;

    @BeforeEach
    void setUp() {
        listener = new TaskEventPublishingTaskListener(publisher);
    }

    private DelegateTask task(String eventName) {
        DelegateTask task = mock(DelegateTask.class);
        when(task.getEventName()).thenReturn(eventName);
        // processInstanceId/taskDefinitionKey/taskId используются только для
        // create/complete; для прочих событий — lenient (strictness Mockito).
        lenient().when(task.getProcessInstanceId()).thenReturn(PI_ID);
        lenient().when(task.getTaskDefinitionKey()).thenReturn(TASK_KEY);
        lenient().when(task.getId()).thenReturn(TASK_ID);
        // TASK-008/ADR-002: businessKey = processVariable "taskId" (== id задачи)
        lenient().when(task.getVariable("taskId")).thenReturn(BUSINESS_KEY);
        // TASK-008/ADR-009 (ревизия 3, DEC-012): taskStatus = processVariable "taskStatus"
        lenient().when(task.getVariable("taskStatus")).thenReturn(TASK_STATUS);
        return task;
    }

    @Test
    void createEventPublishesTaskCreatedWithNonNullTaskId() {
        DelegateTask task = task(TaskListener.EVENTNAME_CREATE);

        listener.notify(task);

        ArgumentCaptor<TaskEvent> eventCaptor = ArgumentCaptor.forClass(TaskEvent.class);
        ArgumentCaptor<TaskEventPayload> payloadCaptor =
                ArgumentCaptor.forClass(TaskEventPayload.class);
        verify(publisher).publish(eventCaptor.capture(), payloadCaptor.capture());
        assertThat(eventCaptor.getValue()).isEqualTo(TaskEvent.TASK_CREATED);
        TaskEventPayload payload = payloadCaptor.getValue();
        assertThat(payload.processInstanceId()).isEqualTo(PI_ID);
        assertThat(payload.taskDefinitionKey()).isEqualTo(TASK_KEY);
        // task-уровень: taskId = delegateTask.getId() — не-null (DEC-018)
        assertThat(payload.taskId()).isEqualTo(TASK_ID).isNotNull().isNotBlank();
        assertThat(payload.eventType()).isEqualTo(TaskEvent.TASK_CREATED);
        assertThat(payload.timestamp()).isNotNull();
        // TASK-008/ADR-002: businessKey = id задачи (из переменной taskId)
        assertThat(payload.businessKey()).isEqualTo(BUSINESS_KEY);
        assertThat(payload.taskStatus()).isEqualTo(TASK_STATUS);
    }

    @Test
    void completeEventPublishesTaskCompletedWithNonNullTaskId() {
        DelegateTask task = task(TaskListener.EVENTNAME_COMPLETE);

        listener.notify(task);

        ArgumentCaptor<TaskEvent> eventCaptor = ArgumentCaptor.forClass(TaskEvent.class);
        ArgumentCaptor<TaskEventPayload> payloadCaptor =
                ArgumentCaptor.forClass(TaskEventPayload.class);
        verify(publisher).publish(eventCaptor.capture(), payloadCaptor.capture());
        assertThat(eventCaptor.getValue()).isEqualTo(TaskEvent.TASK_COMPLETED);
        TaskEventPayload payload = payloadCaptor.getValue();
        assertThat(payload.processInstanceId()).isEqualTo(PI_ID);
        assertThat(payload.taskDefinitionKey()).isEqualTo(TASK_KEY);
        // task-уровень: taskId = delegateTask.getId() — не-null (DEC-018)
        assertThat(payload.taskId()).isEqualTo(TASK_ID).isNotNull().isNotBlank();
        assertThat(payload.eventType()).isEqualTo(TaskEvent.TASK_COMPLETED);
        assertThat(payload.timestamp()).isNotNull();
        // TASK-008/ADR-002: businessKey = id задачи (из переменной taskId)
        assertThat(payload.businessKey()).isEqualTo(BUSINESS_KEY);
        assertThat(payload.taskStatus()).isEqualTo(TASK_STATUS);
    }

    @Test
    void differentEventDoesNotPublish() {
        DelegateTask task = task(TaskListener.EVENTNAME_DELETE);

        listener.notify(task);

        verifyNoInteractions(publisher);
    }

    @Test
    void createEventPublishesNullBusinessKeyWhenTaskVariableAbsent() {
        // Процесс запущен без задачи (variable "taskId" не установлена): businessKey = null
        DelegateTask task = mock(DelegateTask.class);
        when(task.getEventName()).thenReturn(TaskListener.EVENTNAME_CREATE);
        lenient().when(task.getProcessInstanceId()).thenReturn(PI_ID);
        lenient().when(task.getTaskDefinitionKey()).thenReturn(TASK_KEY);
        lenient().when(task.getId()).thenReturn(TASK_ID);

        listener.notify(task);

        ArgumentCaptor<TaskEventPayload> payloadCaptor =
                ArgumentCaptor.forClass(TaskEventPayload.class);
        verify(publisher).publish(any(TaskEvent.class), payloadCaptor.capture());
        assertThat(payloadCaptor.getValue().businessKey()).isNull();
    }
}
