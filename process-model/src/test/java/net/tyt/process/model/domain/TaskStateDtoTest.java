package net.tyt.process.model.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * Unit-тесты конвертации {@code toDto()}/{@code fromDto()} сущности
 * {@link TaskState} (ADR-008, design.md §14.1; TASK-013, ADR-006:
 * {@code state} — {@code ProcessStep{id, name}}, колонка
 * {@code state_id}): без Spring-контекста. DTO обозначаются FQCN
 * (simple-name конфликтуют с сущностями пакета {@code domain}, design.md §8).
 */
class TaskStateDtoTest {

    private static final Instant NOW = Instant.parse("2026-12-01T11:30:00Z");

    @Test
    void toDtoMapsAllFieldsIncludingSeqAndProcessStep() {
        Task task = detachedTask();
        TaskState state = new TaskState(task, "stepA", "Шаг А", NOW, 2L);

        net.tyt.process.model.dto.TaskState dto = state.toDto();

        assertThat(dto.id()).isEqualTo(state.getId());
        assertThat(dto.taskId()).isEqualTo(task.getId());
        assertThat(dto.state().id()).isEqualTo("stepA");
        assertThat(dto.state().name()).isEqualTo("Шаг А");
        assertThat(dto.startedAt()).isEqualTo(NOW);
        assertThat(dto.seq()).isEqualTo(2L);
    }

    @Test
    void toDtoMapsSystemStateId() {
        // не-шаговое состояние: системный id + текущее имя (ADR-006 §1)
        Task task = detachedTask();
        TaskState state = new TaskState(
                task, "initial", "СОЗДАНА", NOW, 1L);

        net.tyt.process.model.dto.TaskState dto = state.toDto();

        assertThat(dto.state().id()).isEqualTo("initial");
        assertThat(dto.state().name()).isEqualTo("СОЗДАНА");
    }

    @Test
    void toDtoKeepsNullStateIdForLegacyRecords() {
        // legacy-записи (без колонки state_id): id = null → не кликабельны (R12)
        Task task = detachedTask();
        TaskState state = new TaskState(task, null, "СОЗДАНА", NOW, 1L);

        net.tyt.process.model.dto.TaskState dto = state.toDto();

        assertThat(dto.state().id()).isNull();
        assertThat(dto.state().name()).isEqualTo("СОЗДАНА");
    }

    @Test
    void toDtoDoesNotExposeSourceEventId() {
        // TASK-008/ADR-004, NFR-05: sourceEventId — внутреннее поле (дедупликация),
        // в DTO не выводится — публичный контракт задач без изменений.
        Task task = detachedTask();
        TaskState state = new TaskState(
                task, "unknown", "! TASK_CREATED", NOW, 2L, "evt-123");

        net.tyt.process.model.dto.TaskState dto = state.toDto();

        // DTO не содержит sourceEventId (в record его полей нет); проверяем,
        // что сущность его хранит, а маппинг/round-trip его теряет.
        assertThat(state.getSourceEventId()).isEqualTo("evt-123");
        assertThat(dto.state().name()).isEqualTo("! TASK_CREATED");
    }

    @Test
    void fromDtoYieldsNullSourceEventId() {
        // fromDto зеркалит DTO (без sourceEventId) → поле = null (внутреннее).
        TaskState restored = TaskState.fromDto(
                new net.tyt.process.model.dto.TaskState(
                        UUID.randomUUID(), UUID.randomUUID(),
                        new net.tyt.process.model.dto.ProcessStep("stepA", "Шаг А"),
                        NOW, 1L));

        assertThat(restored.getSourceEventId()).isNull();
    }

    @Test
    void roundTripPreservesAllFieldsIncludingSeq() {
        TaskState state = new TaskState(detachedTask(), "stepB", "Ветка B", NOW, 3L);

        TaskState restored = TaskState.fromDto(state.toDto());

        assertThat(restored.getId()).isEqualTo(state.getId());
        assertThat(restored.getTask().getId()).isEqualTo(state.getTask().getId());
        assertThat(restored.getStateId()).isEqualTo("stepB");
        assertThat(restored.getState()).isEqualTo("Ветка B");
        assertThat(restored.getStartedAt()).isEqualTo(NOW);
        assertThat(restored.getSeq()).isEqualTo(3L);
        assertThat(restored.toDto()).isEqualTo(state.toDto());
    }

    @Test
    void roundTripPreservesNullStateId() {
        // ручная смена PUT /state без id → state_id = null (legacy-форма)
        TaskState state = new TaskState(detachedTask(), null, "В РАБОТЕ", NOW, 3L);

        TaskState restored = TaskState.fromDto(state.toDto());

        assertThat(restored.getStateId()).isNull();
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
                        UUID.randomUUID(), taskId,
                        new net.tyt.process.model.dto.ProcessStep("stepA", "Шаг А"),
                        NOW, 1L));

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
                        UUID.randomUUID(), taskId,
                        new net.tyt.process.model.dto.ProcessStep("initial", "СОЗДАНА"),
                        NOW, 1L));

        // ссылка Task — отсоединённая: toDto выводит taskId,
        // не инициализируя её (нет обращения к полям задачи)
        assertThat(state.toDto().taskId()).isEqualTo(taskId);
    }

    /** Отсоединённая (detached) сущность Task с заданным id — для тестов. */
    private static Task detachedTask() {
        return Task.fromDto(
                new net.tyt.process.model.dto.Task(UUID.randomUUID(), "Задача",
                        Urgency.LOW, null, NOW, false, null, null));
    }
}
