package net.tyt.process.common.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Test;

/**
 * Unit-тесты {@link TaskEventPayload} (TASK-014, ADR-002/004): обратная
 * совместимость — 6-аргументный конструктор (без {@code taskName}) сохраняется
 * для исторических вызовов; канонический — 7-аргументный.
 */
class TaskEventPayloadTest {

    private static final Instant NOW = Instant.parse("2026-12-06T00:00:00Z");

    @Test
    void sixArgConstructorDefaultsTaskNameToNull() {
        TaskEventPayload payload = new TaskEventPayload(
                "pi-1", null, "sampleTask", "STARTED", NOW,
                "11111111-1111-1111-1111-111111111111");

        assertThat(payload.taskName()).isNull();
    }

    @Test
    void canonicalConstructorCarriesAllSevenFields() {
        TaskEventPayload payload = new TaskEventPayload(
                "pi-1", "5c8e9f0a-b1c2-4d3e-a5f6-718293445566", "sampleTask",
                "STARTED", NOW, "11111111-1111-1111-1111-111111111111",
                "Sample auto task (demo)");

        assertThat(payload.processInstanceId()).isEqualTo("pi-1");
        assertThat(payload.taskId()).isEqualTo("5c8e9f0a-b1c2-4d3e-a5f6-718293445566");
        assertThat(payload.taskDefinitionKey()).isEqualTo("sampleTask");
        assertThat(payload.eventType()).isEqualTo("STARTED");
        assertThat(payload.timestamp()).isEqualTo(NOW);
        assertThat(payload.businessKey()).isEqualTo("11111111-1111-1111-1111-111111111111");
        assertThat(payload.taskName()).isEqualTo("Sample auto task (demo)");
    }
}
