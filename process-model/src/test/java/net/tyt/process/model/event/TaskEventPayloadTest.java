package net.tyt.process.model.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Test;

/**
 * Unit-тесты {@link TaskEventPayload} (TASK-010, DEC-005, ADR-011 — зеркало
 * контракта движка; ревизия round-03 — DEC-015, ADR-014): обратная совместимость —
 * добавление поля {@code taskName} не ломает существующие вызовы (NFR-03); поле
 * {@code taskStatus} удалено (старые события с ним читаются — Jackson игнорирует
 * неизвестный ключ).
 */
class TaskEventPayloadTest {

    private static final Instant NOW = Instant.parse("2026-12-06T00:00:00Z");

    @Test
    void sixArgConstructorDefaultsTaskNameToNull() {
        // TASK-010 (T-04): 6-арг конструктор (без taskName) → taskName = null (DEC-003/NFR-03);
        // taskStatus в контракте отсутствует (ADR-014).
        TaskEventPayload payload = new TaskEventPayload(
                "pi-1", null, "sampleTask", "STARTED", NOW,
                "11111111-1111-1111-1111-111111111111");

        assertThat(payload.taskName()).isNull();
    }

    @Test
    void canonicalConstructorCarriesTaskName() {
        TaskEventPayload payload = new TaskEventPayload(
                "pi-1", null, "sampleTask", "STARTED", NOW,
                "11111111-1111-1111-1111-111111111111",
                "Sample auto task (demo)");

        assertThat(payload.taskName()).isEqualTo("Sample auto task (demo)");
    }
}
