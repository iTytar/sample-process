package net.tyt.process.common.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * Unit-тесты общей фабрики {@link CloudEvent#of(String, String, TaskEventPayload)}
 * (TASK-014, ADR-002): правило конструирования CloudEvents-конверта
 * ({@code specversion}, {@code id}, {@code subject}, {@code time},
 * {@code datacontenttype}) зафиксировано в одном месте. Без Spring-контекста.
 */
class CloudEventTest {

    private static final Instant NOW = Instant.parse("2026-12-22T10:15:30.123Z");
    private static final String PI_ID = "01a2b3c4-d5e6-4f78-9a1b-cdef01234567";
    private static final String TASK_KEY = "sampleTask";

    @Test
    void ofBuildsExpectedEnvelope() {
        TaskEventPayload payload = new TaskEventPayload(
                PI_ID, null, TASK_KEY, "STARTED", NOW,
                "11111111-1111-1111-1111-111111111111");

        CloudEvent ce = CloudEvent.of("process-engine",
                "net.tyt.process.task.started", payload);

        assertThat(ce.specversion()).isEqualTo("1.0");
        assertThat(ce.id()).isNotNull().isNotBlank();
        assertThat(UUID.fromString(ce.id())).isNotNull(); // корректный UUID
        assertThat(ce.source()).isEqualTo("process-engine");
        assertThat(ce.type()).isEqualTo("net.tyt.process.task.started"); // pass-through
        assertThat(ce.subject()).isEqualTo(PI_ID + ":" + TASK_KEY);
        assertThat(ce.time()).isEqualTo(NOW);
        assertThat(ce.datacontenttype()).isEqualTo("application/json");
        assertThat(ce.data()).isSameAs(payload);
    }

    @Test
    void ofBuildsSubjectWithNullTaskDefinitionKeyAsLiteralNull() {
        // process-level событие: taskDefinitionKey = null →
        // subject = "<pi>:null" (Java-конкатенация, как в engine-фабрике до рефакторинга)
        TaskEventPayload payload = new TaskEventPayload(
                PI_ID, null, null, "PROCESS_COMPLETED", NOW, null);

        CloudEvent ce = CloudEvent.of("process-engine",
                "net.tyt.process.task.process-completed", payload);

        assertThat(ce.subject()).isEqualTo(PI_ID + ":null");
    }

    @Test
    void ofGeneratesRandomUuidPerEvent() {
        TaskEventPayload payload = new TaskEventPayload(
                PI_ID, null, TASK_KEY, "STARTED", NOW, null);

        CloudEvent a = CloudEvent.of("process-engine",
                "net.tyt.process.task.started", payload);
        CloudEvent b = CloudEvent.of("process-engine",
                "net.tyt.process.task.started", payload);

        assertThat(a.id()).isNotEqualTo(b.id());
    }
}
