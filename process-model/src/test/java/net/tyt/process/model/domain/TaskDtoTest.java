package net.tyt.process.model.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Test;

/**
 * Unit-тесты конвертации {@code toDto()}/{@code fromDto()} сущности
 * {@link Task} (ADR-008, design.md §14.1): без Spring-контекста.
 * DTO обозначаются FQCN (simple-name конфликтуют с сущностями пакета
 * {@code domain}, design.md §8).
 */
class TaskDtoTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    @Test
    void toDtoMapsAllFields() {
        Task task = new Task("Мигрировать сервис", Urgency.HIGH, "ivan.petrov", NOW);

        net.tyt.process.model.dto.Task dto = task.toDto();

        assertThat(dto.id()).isEqualTo(task.getId());
        assertThat(dto.name()).isEqualTo("Мигрировать сервис");
        assertThat(dto.urgency()).isEqualTo(Urgency.HIGH);
        assertThat(dto.assignee()).isEqualTo("ivan.petrov");
        assertThat(dto.createdAt()).isEqualTo(NOW);
    }

    @Test
    void toDtoKeepsNullAssignee() {
        Task task = new Task("Задача без исполнителя", Urgency.LOW, null, NOW);

        assertThat(task.toDto().assignee()).isNull();
    }

    @Test
    void toDtoCoversAllUrgencyValues() {
        for (Urgency urgency : Urgency.values()) {
            Task task = new Task("Задача", urgency, null, NOW);

            assertThat(task.toDto().urgency()).isEqualTo(urgency);
        }
    }

    @Test
    void roundTripPreservesAllFields() {
        Task task = new Task("Мигрировать сервис", Urgency.MEDIUM, "ivan.petrov", NOW);

        Task restored = Task.fromDto(task.toDto());

        assertThat(restored.getId()).isEqualTo(task.getId());
        assertThat(restored.getName()).isEqualTo(task.getName());
        assertThat(restored.getUrgency()).isEqualTo(task.getUrgency());
        assertThat(restored.getAssignee()).isEqualTo(task.getAssignee());
        assertThat(restored.getCreatedAt()).isEqualTo(task.getCreatedAt());
        assertThat(restored.toDto()).isEqualTo(task.toDto());
    }

    @Test
    void roundTripWithNullAssignee() {
        Task task = new Task("Задача", Urgency.LOW, null, NOW);

        Task restored = Task.fromDto(task.toDto());

        assertThat(restored.getAssignee()).isNull();
        assertThat(restored.toDto()).isEqualTo(task.toDto());
    }

    @Test
    void fromDtoReturnsNullForNullDto() {
        assertThat(Task.fromDto(null)).isNull();
    }
}
