package net.tyt.process.model.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import net.tyt.process.model.domain.Task;
import net.tyt.process.model.domain.TaskStateHistory;
import net.tyt.process.model.domain.Urgency;
import net.tyt.process.model.dto.TaskCreateRequest;
import net.tyt.process.model.dto.TaskResponse;
import net.tyt.process.model.dto.TaskStateEntryResponse;
import net.tyt.process.model.dto.TaskStateResponse;
import org.junit.jupiter.api.Test;

/**
 * Unit-тесты {@link TaskMapper} (design.md §14.1): построчный маппинг.
 */
class TaskMapperTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    @Test
    void toResponseMapsAllFields() {
        Task task = new Task("Мигрировать сервис", Urgency.HIGH, "ivan.petrov", NOW);

        TaskResponse response = TaskMapper.toResponse(task);

        assertThat(response.id()).isEqualTo(task.getId());
        assertThat(response.name()).isEqualTo("Мигрировать сервис");
        assertThat(response.urgency()).isEqualTo(Urgency.HIGH);
        assertThat(response.assignee()).isEqualTo("ivan.petrov");
        assertThat(response.createdAt()).isEqualTo(NOW);
    }

    @Test
    void toResponseKeepsNullAssignee() {
        Task task = new Task("Задача без исполнителя", Urgency.LOW, null, NOW);

        TaskResponse response = TaskMapper.toResponse(task);

        assertThat(response.assignee()).isNull();
    }

    @Test
    void toEntityMapsRequestAndUsesSystemFields() {
        TaskCreateRequest request = new TaskCreateRequest("Задача", Urgency.MEDIUM, null);

        Task entity = TaskMapper.toEntity(request, NOW);

        // id генерируется приложением (система)
        assertThat(entity.getId()).isNotNull();
        assertThat(entity.getName()).isEqualTo("Задача");
        assertThat(entity.getUrgency()).isEqualTo(Urgency.MEDIUM);
        assertThat(entity.getAssignee()).isNull();
        // createdAt — системное время, переданное сервисом
        assertThat(entity.getCreatedAt()).isEqualTo(NOW);
    }

    @Test
    void toEntityGeneratesDistinctIds() {
        TaskCreateRequest request = new TaskCreateRequest("Задача", Urgency.LOW, null);

        Task first = TaskMapper.toEntity(request, NOW);
        Task second = TaskMapper.toEntity(request, NOW);

        assertThat(first.getId()).isNotEqualTo(second.getId());
    }

    @Test
    void toEntryMapsHistoryRecord() {
        UUID taskId = UUID.randomUUID();
        TaskStateHistory history = new TaskStateHistory(taskId, "СОЗДАНА", NOW);

        TaskStateEntryResponse entry = TaskMapper.toEntry(history);

        assertThat(entry.state()).isEqualTo("СОЗДАНА");
        assertThat(entry.startedAt()).isEqualTo(NOW);
    }

    @Test
    void toStateMapsHistoryRecord() {
        UUID taskId = UUID.randomUUID();
        TaskStateHistory history = new TaskStateHistory(taskId, "В РАБОТЕ", NOW);

        TaskStateResponse state = TaskMapper.toState(history);

        assertThat(state.state()).isEqualTo("В РАБОТЕ");
        assertThat(state.startedAt()).isEqualTo(NOW);
    }
}
