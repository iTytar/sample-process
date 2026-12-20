package net.tyt.process.model.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * Unit-тесты конвертации {@code toDto()}/{@code fromDto()} сущности
 * {@link Task} (ADR-008, design.md §14.1): без Spring-контекста.
 * DTO обозначаются FQCN (simple-name конфликтуют с сущностями пакета
 * {@code domain}, design.md §8).
 *
 * <p>{@code acknoledged} (переименован из {@code launchable} — DEC-006,
 * TASK-013: чистое переименование, логика без изменений, ADR-006 §4) —
 * внешне вычисляемое поле, в сущности не хранится и передаётся в
 * {@code toDto} аргументом; {@code fromDto} его игнорирует (системное, §7.2).
 */
class TaskDtoTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    @Test
    void toDtoMapsAllFields() {
        Task task = new Task("Мигрировать сервис", Urgency.HIGH, "ivan.petrov", NOW);

        net.tyt.process.model.dto.Task dto = task.toDto(true);

        assertThat(dto.id()).isEqualTo(task.getId());
        assertThat(dto.name()).isEqualTo("Мигрировать сервис");
        assertThat(dto.urgency()).isEqualTo(Urgency.HIGH);
        assertThat(dto.assignee()).isEqualTo("ivan.petrov");
        assertThat(dto.createdAt()).isEqualTo(NOW);
        assertThat(dto.acknoledged()).isTrue();
    }

    @Test
    void toDtoCarriesAcknoledgedAsPassed() {
        Task task = new Task("Задача", Urgency.LOW, null, NOW);

        assertThat(task.toDto(true).acknoledged()).isTrue();
        assertThat(task.toDto(false).acknoledged()).isFalse();
    }

    @Test
    void toDtoKeepsNullAssignee() {
        Task task = new Task("Задача без исполнителя", Urgency.LOW, null, NOW);

        assertThat(task.toDto(true).assignee()).isNull();
    }

    @Test
    void toDtoCoversAllUrgencyValues() {
        for (Urgency urgency : Urgency.values()) {
            Task task = new Task("Задача", urgency, null, NOW);

            assertThat(task.toDto(false).urgency()).isEqualTo(urgency);
        }
    }

    @Test
    void roundTripPreservesAllFields() {
        Task task = new Task("Мигрировать сервис", Urgency.MEDIUM, "ivan.petrov", NOW);

        Task restored = Task.fromDto(task.toDto(true));

        assertThat(restored.getId()).isEqualTo(task.getId());
        assertThat(restored.getName()).isEqualTo(task.getName());
        assertThat(restored.getUrgency()).isEqualTo(task.getUrgency());
        assertThat(restored.getAssignee()).isEqualTo(task.getAssignee());
        assertThat(restored.getCreatedAt()).isEqualTo(task.getCreatedAt());
        assertThat(restored.toDto(true)).isEqualTo(task.toDto(true));
    }

    @Test
    void roundTripWithNullAssignee() {
        Task task = new Task("Задача", Urgency.LOW, null, NOW);

        Task restored = Task.fromDto(task.toDto(false));

        assertThat(restored.getAssignee()).isNull();
        assertThat(restored.toDto(false)).isEqualTo(task.toDto(false));
    }

    @Test
    void fromDtoReturnsNullForNullDto() {
        assertThat(Task.fromDto(null)).isNull();
    }

    @Test
    void dtoAcceptsNullAcknoledged() {
        // DEC-009 (DEF-001): acknoledged — boxed Boolean; при создании
        // задачи без поля acknoledged Jackson отдаёт null, и это не должно
        // приводить к 400.
        net.tyt.process.model.dto.Task dto = new net.tyt.process.model.dto.Task(
                UUID.randomUUID(), "Задача", Urgency.LOW, null, NOW, null, null, null);

        assertThat(dto.acknoledged()).isNull();
        // fromDto не переносит acknoledged в сущность (системное, §7.2) —
        // null не мешает
        Task entity = Task.fromDto(dto);
        assertThat(entity.getAssignee()).isNull();
        assertThat(entity.getId()).isEqualTo(dto.id());
    }

    @Test
    void fromDtoIgnoresAcknoledged() {
        // acknoledged — системное/выводимое (ADR-006 §4): из тела запроса не
        // берётся, сущность его не хранит (§7.2)
        net.tyt.process.model.dto.Task dto = new net.tyt.process.model.dto.Task(
                UUID.randomUUID(), "Задача", Urgency.LOW, null, NOW, true, null, null);

        Task entity = Task.fromDto(dto);

        assertThat(entity.getId()).isEqualTo(dto.id());
        assertThat(entity.getName()).isEqualTo(dto.name());
        assertThat(entity.getUrgency()).isEqualTo(dto.urgency());
        assertThat(entity.getAssignee()).isEqualTo(dto.assignee());
        assertThat(entity.getCreatedAt()).isEqualTo(dto.createdAt());
    }

    @Test
    void toDtoCarriesProcessFields() {
        // ADR-007 (ревизия 2): processKey/processInstanceId — процессы, nullable;
        // в сущности хранятся и попадают в ответ (AC-08/AC-10).
        Task task = new Task("Задача", Urgency.LOW, null, NOW);
        task.setProcessKey("sampleProcess");
        task.setProcessInstanceId("9f8fad5b-0000-0000-0000-000000000000");

        net.tyt.process.model.dto.Task dto = task.toDto(false);

        assertThat(dto.processKey()).isEqualTo("sampleProcess");
        assertThat(dto.processInstanceId()).isEqualTo("9f8fad5b-0000-0000-0000-000000000000");
    }

    @Test
    void toDtoKeepsProcessFieldsNullWhenNotAssociated() {
        // до запуска (до обратной связи) processKey/processInstanceId — null (AC-08)
        Task task = new Task("Задача", Urgency.LOW, null, NOW);

        net.tyt.process.model.dto.Task dto = task.toDto(true);

        assertThat(dto.processKey()).isNull();
        assertThat(dto.processInstanceId()).isNull();
    }

    @Test
    void fromDtoIgnoresProcessFields() {
        // processKey/processInstanceId — системные/внешние (ADR-007 §7.2):
        // из тела POST /api/v1/tasks не берутся, сущность их не хранит из DTO.
        net.tyt.process.model.dto.Task dto = new net.tyt.process.model.dto.Task(
                UUID.randomUUID(), "Задача", Urgency.LOW, null, NOW, true,
                "sampleProcess", "9f8fad5b-0000-0000-0000-000000000000");

        Task entity = Task.fromDto(dto);

        assertThat(entity.getProcessKey()).isNull();
        assertThat(entity.getProcessInstanceId()).isNull();
        assertThat(entity.getId()).isEqualTo(dto.id());
    }
}
