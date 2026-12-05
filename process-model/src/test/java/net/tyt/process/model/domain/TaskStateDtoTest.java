package net.tyt.process.model.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * Unit-тесты конвертации {@code toDto()}/{@code fromDto()} сущности
 * {@link TaskState} (ADR-008, design.md §14.1): без Spring-контекста.
 * DTO обозначаются FQCN (simple-name конфликтуют с сущностями пакета
 * {@code domain}, design.md §8).
 */
class TaskStateDtoTest {

    private static final Instant NOW = Instant.parse("2026-12-01T11:30:00Z");

    @Test
    void toDtoMapsAllFieldsIncludingSeq() {
        Task task = detachedTask();
        TaskState state = new TaskState(task, "В РАБОТЕ", NOW, 2L);

        net.tyt.process.model.dto.TaskState dto = state.toDto();

        assertThat(dto.id()).isEqualTo(state.getId());
        assertThat(dto.taskId()).isEqualTo(task.getId());
        assertThat(dto.state()).isEqualTo("В РАБОТЕ");
        assertThat(dto.startedAt()).isEqualTo(NOW);
        assertThat(dto.seq()).isEqualTo(2L);
    }

    @Test
    void toDtoDoesNotExposeSourceEventId() {
        // TASK-008/ADR-004, NFR-05: sourceEventId — внутреннее поле (дедупликация),
        // в DTO не выводится — публичный контракт задач без изменений.
        Task task = detachedTask();
        TaskState state = new TaskState(task, "TASK_CREATED", NOW, 2L, "evt-123");

        net.tyt.process.model.dto.TaskState dto = state.toDto();

        // DTO не содержит sourceEventId (в record его полей нет); проверяем,
        // что сущность его хранит, а маппинг/round-trip его теряет.
        assertThat(state.getSourceEventId()).isEqualTo("evt-123");
        assertThat(dto.state()).isEqualTo("TASK_CREATED");
    }

    @Test
    void fromDtoYieldsNullSourceEventId() {
        // fromDto зеркалит DTO (без sourceEventId) → поле = null (внутреннее).
        TaskState restored = TaskState.fromDto(
                new net.tyt.process.model.dto.TaskState(
                        UUID.randomUUID(), UUID.randomUUID(), "В РАБОТЕ", NOW, 1L));

        assertThat(restored.getSourceEventId()).isNull();
    }

    @Test
    void roundTripPreservesAllFieldsIncludingSeq() {
        TaskState state = new TaskState(detachedTask(), "В РАБОТЕ", NOW, 3L);

        TaskState restored = TaskState.fromDto(state.toDto());

        assertThat(restored.getId()).isEqualTo(state.getId());
        assertThat(restored.getTask().getId()).isEqualTo(state.getTask().getId());
        assertThat(restored.getState()).isEqualTo("В РАБОТЕ");
        assertThat(restored.getStartedAt()).isEqualTo(NOW);
        assertThat(restored.getSeq()).isEqualTo(3L);
        assertThat(restored.toDto()).isEqualTo(state.toDto());
    }

    @Test
    void fromDtoReturnsNullForNullDto() {
        assertThat(TaskState.fromDto(null)).isNull();
    }

    @Test
    void fromDtoBuildsDetachedTaskReferenceWithSameId() {
        UUID taskId = UUID.randomUUID();

        TaskState restored = TaskState.fromDto(
                new net.tyt.process.model.dto.TaskState(
                        UUID.randomUUID(), taskId, "В РАБОТЕ", NOW, 1L));

        assertThat(restored.getTask()).isNotNull();
        assertThat(restored.getTask().getId()).isEqualTo(taskId);
        // отсоединённая ссылка: задан только id, остальные поля не заполнены
        assertThat(restored.getTask().getName()).isNull();
        assertThat(restored.getTask().getUrgency()).isNull();
        assertThat(restored.getTask().getAssignee()).isNull();
        assertThat(restored.getTask().getCreatedAt()).isNull();
    }

    @Test
    void toDtoOutputsTaskIdWithoutInitializingReference() {
        UUID taskId = UUID.randomUUID();
        TaskState state = TaskState.fromDto(
                new net.tyt.process.model.dto.TaskState(
                        UUID.randomUUID(), taskId, "СОЗДАНА", NOW, 1L));

        // ссылка Task — отсоединённая: toDto выводит taskId,
        // не инициализируя её (нет обращения к полям задачи)
        assertThat(state.toDto().taskId()).isEqualTo(taskId);
    }

    /** Отсоединённая (detached) сущность Task с заданным id — для тестов. */
    private static Task detachedTask() {
        return Task.fromDto(
                new net.tyt.process.model.dto.Task(UUID.randomUUID(), "Задача", Urgency.LOW, null, NOW,
                        false, null, null));
    }
}
