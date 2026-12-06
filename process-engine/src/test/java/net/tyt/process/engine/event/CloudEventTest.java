package net.tyt.process.engine.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import net.tyt.process.engine.EngineProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Unit-тесты {@link CloudEvent#of(TaskEvent, TaskEventPayload, EngineProperties)}
 * (design.md §12.1, FR-03, AC-05). Без Spring-контекста.
 *
 * <p>Проверяет CloudEvents-контракт и расширенный набор из **четырёх** типов события
 * (ревизия 6, DEC-018): {@code specversion="1.0"}, {@code id} — UUID,
 * {@code source="process-engine"}, {@code type} =
 * {@code net.tyt.process.task.started} / {@code .completed} /
 * {@code .task-created} / {@code .task-completed} (префикс {@code net.tyt.process.task} —
 * DEC-014), {@code subject} = {@code processInstanceId:taskDefinitionKey},
 * {@code datacontenttype=application/json}, зеркальный {@code data}.
 */
class CloudEventTest {

    private static final Instant NOW = Instant.parse("2026-12-02T10:15:30.123Z");
    private static final String PI_ID = "01a2b3c4-d5e6-4f78-9a1b-cdef01234567";
    private static final String TASK_ID = "5c8e9f0a-b1c2-4d3e-a5f6-718293445566";
    private static final String TASK_KEY = "sampleTask";
    private static final String BUSINESS_KEY = "0f8fad5b-d9cb-469f-a165-70867728950e";
    private static final String TASK_STATUS = "На согласовании";

    private EngineProperties props;
    private TaskEventPayload payload;

    @BeforeEach
    void setUp() {
        props = new EngineProperties();
        payload = new TaskEventPayload(PI_ID, TASK_ID, TASK_KEY, TaskEvent.STARTED,
                NOW, BUSINESS_KEY, TASK_STATUS);
    }

    @Test
    void startedEventProducesExpectedCloudEvent() {
        CloudEvent ce = CloudEvent.of(TaskEvent.STARTED, payload, props);

        assertThat(ce.specversion()).isEqualTo("1.0");
        assertThat(ce.id()).isNotNull().isNotBlank();
        assertThat(UUID.fromString(ce.id())).isNotNull(); // корректный UUID
        assertThat(ce.source()).isEqualTo("process-engine");
        assertThat(ce.type()).isEqualTo("net.tyt.process.task.started");
        assertThat(ce.subject()).isEqualTo(PI_ID + ":" + TASK_KEY);
        assertThat(ce.time()).isEqualTo(NOW);
        assertThat(ce.datacontenttype()).isEqualTo("application/json");
        assertThat(ce.data()).isSameAs(payload);
        assertThat(ce.data().eventType()).isEqualTo(TaskEvent.STARTED);
        assertThat(ce.data().processInstanceId()).isEqualTo(PI_ID);
        assertThat(ce.data().taskId()).isEqualTo(TASK_ID);
        assertThat(ce.data().taskDefinitionKey()).isEqualTo(TASK_KEY);
        // ADR-009 (ревизия 3, DEC-012): taskStatus переносится в data как есть
        assertThat(ce.data().taskStatus()).isEqualTo(TASK_STATUS);
    }

    @Test
    void completedEventUsesCompletedTypeSuffix() {
        CloudEvent completed = CloudEvent.of(TaskEvent.COMPLETED,
                new TaskEventPayload(PI_ID, null, TASK_KEY, TaskEvent.COMPLETED, NOW,
                        BUSINESS_KEY, TASK_STATUS), props);

        assertThat(completed.type()).isEqualTo("net.tyt.process.task.completed");
        assertThat(completed.data().eventType()).isEqualTo(TaskEvent.COMPLETED);
        assertThat(completed.data().taskId()).isNull(); // node-уровень: taskId = null (DEC-018)
    }

    @Test
    void taskCreatedEventUsesTaskCreatedTypeSuffix() {
        CloudEvent taskCreated = CloudEvent.of(TaskEvent.TASK_CREATED,
                new TaskEventPayload(PI_ID, TASK_ID, TASK_KEY, TaskEvent.TASK_CREATED, NOW,
                        BUSINESS_KEY, TASK_STATUS), props);

        assertThat(taskCreated.type()).isEqualTo("net.tyt.process.task.task-created");
        assertThat(taskCreated.data().eventType()).isEqualTo(TaskEvent.TASK_CREATED);
        assertThat(taskCreated.data().taskId()).isEqualTo(TASK_ID); // task-уровень: не-null
    }

    @Test
    void taskCompletedEventUsesTaskCompletedTypeSuffix() {
        CloudEvent taskCompleted = CloudEvent.of(TaskEvent.TASK_COMPLETED,
                new TaskEventPayload(PI_ID, TASK_ID, TASK_KEY, TaskEvent.TASK_COMPLETED, NOW,
                        BUSINESS_KEY, TASK_STATUS), props);

        assertThat(taskCompleted.type()).isEqualTo("net.tyt.process.task.task-completed");
        assertThat(taskCompleted.data().eventType()).isEqualTo(TaskEvent.TASK_COMPLETED);
        assertThat(taskCompleted.data().taskId()).isEqualTo(TASK_ID); // task-уровень: не-null
    }

    @Test
    void allFourEventTypesProduceDistinctCloudEventsTypes() {
        assertThat(CloudEvent.of(TaskEvent.STARTED, payload, props).type())
                .isEqualTo("net.tyt.process.task.started");
        assertThat(CloudEvent.of(TaskEvent.COMPLETED, payload, props).type())
                .isEqualTo("net.tyt.process.task.completed");
        assertThat(CloudEvent.of(TaskEvent.TASK_CREATED, payload, props).type())
                .isEqualTo("net.tyt.process.task.task-created");
        assertThat(CloudEvent.of(TaskEvent.TASK_COMPLETED, payload, props).type())
                .isEqualTo("net.tyt.process.task.task-completed");
    }

    @Test
    void typePrefixIsDrivenByEngineProperties() {
        props.getKafka().setTypePrefix("net.tyt.process.task");

        assertThat(CloudEvent.of(TaskEvent.STARTED, payload, props).type())
                .startsWith("net.tyt.process.task.")
                .isEqualTo("net.tyt.process.task.started");
    }

    @Test
    void idIsRandomUuidPerEvent() {
        CloudEvent a = CloudEvent.of(TaskEvent.STARTED, payload, props);
        CloudEvent b = CloudEvent.of(TaskEvent.STARTED, payload, props);
        assertThat(a.id()).isNotEqualTo(b.id());
    }
}
