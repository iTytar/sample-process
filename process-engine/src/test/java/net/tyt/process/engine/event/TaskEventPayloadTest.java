package net.tyt.process.engine.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import net.tyt.process.common.event.TaskEventPayload;
import org.junit.jupiter.api.Test;

/**
 * Unit-тесты {@link TaskEventPayload} (TASK-010, DEC-005, ADR-011; ревизия
 * round-03 — DEC-015, ADR-014): обратная совместимость контракта события —
 * добавление поля {@code taskName} не ломает существующие вызовы (NFR-03);
 * поле {@code taskStatus} удалено.
 */
class TaskEventPayloadTest {

    private static final Instant NOW = Instant.parse("2026-12-06T00:00:00Z");

    @Test
    void sixArgConstructorDefaultsTaskNameToNull() {
        // Ревизия round-03 (ADR-014): 6-арг конструктор (без taskName) → taskName = null
        // (обратная совместимость, DEC-005/NFR-03) — существующие вызовы
        // (task-/process-уровень, тесты) компилируются.
        TaskEventPayload payload = new TaskEventPayload(
                "pi-1", null, "sampleTask", TaskEvent.STARTED.name(), NOW,
                "11111111-1111-1111-1111-111111111111");

        assertThat(payload.taskName()).isNull();
    }

    @Test
    void canonicalConstructorCarriesTaskName() {
        // Канонический 7-арг конструктор переносит taskName (node-level STARTED/COMPLETED).
        TaskEventPayload payload = new TaskEventPayload(
                "pi-1", null, "sampleTask", TaskEvent.STARTED.name(), NOW,
                "11111111-1111-1111-1111-111111111111",
                "Sample auto task (demo)");

        assertThat(payload.taskName()).isEqualTo("Sample auto task (demo)");
    }
}
