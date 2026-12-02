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
 * <p>Проверяет CloudEvents-контракт: {@code specversion="1.0"}, {@code id} — UUID,
 * {@code source="process-engine"}, {@code type} = {@code net.tyt.process.task.started}
 * / {@code .completed} (префикс {@code net.tyt.process.task} — DEC-014),
 * {@code subject} = {@code processInstanceId:taskDefinitionKey},
 * {@code datacontenttype=application/json}, зеркальный {@code data}.
 */
class CloudEventTest {

    private static final Instant NOW = Instant.parse("2026-12-02T10:15:30.123Z");
    private static final String PI_ID = "01a2b3c4-d5e6-4f78-9a1b-cdef01234567";
    private static final String TASK_ID = "5c8e9f0a-b1c2-4d3e-a5f6-718293445566";
    private static final String TASK_KEY = "sampleTask";

    private EngineProperties props;
    private TaskEventPayload payload;

    @BeforeEach
    void setUp() {
        props = new EngineProperties();
        payload = new TaskEventPayload(PI_ID, TASK_ID, TASK_KEY, TaskEvent.STARTED, NOW);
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
    }

    @Test
    void completedEventUsesCompletedTypeSuffix() {
        CloudEvent completed = CloudEvent.of(TaskEvent.COMPLETED,
                new TaskEventPayload(PI_ID, null, TASK_KEY, TaskEvent.COMPLETED, NOW), props);

        assertThat(completed.type()).isEqualTo("net.tyt.process.task.completed");
        assertThat(completed.data().eventType()).isEqualTo(TaskEvent.COMPLETED);
        assertThat(completed.data().taskId()).isNull(); // допускается null (DEC-012)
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
