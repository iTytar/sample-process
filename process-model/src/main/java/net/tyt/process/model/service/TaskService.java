package net.tyt.process.model.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import net.tyt.process.model.config.TaskProperties;
import net.tyt.process.model.domain.Task;
import net.tyt.process.model.domain.TaskStateHistory;
import net.tyt.process.model.dto.TaskCreateRequest;
import net.tyt.process.model.dto.TaskHistoryResponse;
import net.tyt.process.model.dto.TaskStateEntryResponse;
import net.tyt.process.model.dto.TaskResponse;
import net.tyt.process.model.dto.TaskStateChangeRequest;
import net.tyt.process.model.dto.TaskStateResponse;
import net.tyt.process.model.exception.TaskNotFoundException;
import net.tyt.process.model.mapper.TaskMapper;
import net.tyt.process.model.repository.TaskRepository;
import net.tyt.process.model.repository.TaskStateHistoryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Сервис задач (design.md §9, §6.3). Публичный интерфейс — контракт
 * unit-тестов (§14.1). Системные времена — через инжектируемый {@link Clock}.
 */
@Service
public class TaskService {

    private final TaskRepository taskRepository;
    private final TaskStateHistoryRepository historyRepository;
    private final TaskProperties taskProperties;
    private final Clock clock;

    public TaskService(TaskRepository taskRepository,
                       TaskStateHistoryRepository historyRepository,
                       TaskProperties taskProperties,
                       Clock clock) {
        this.taskRepository = taskRepository;
        this.historyRepository = historyRepository;
        this.taskProperties = taskProperties;
        this.clock = clock;
    }

    /**
     * Создаёт задачу и её начальную запись истории (инвариант:
     * «СОЗДАНА» из {@link TaskProperties}, design.md §5.2/§6.3) — атомарно (AC-02).
     */
    @Transactional
    public TaskResponse createTask(TaskCreateRequest request) {
        Instant now = clock.instant();
        Task saved = taskRepository.save(TaskMapper.toEntity(request, now));
        historyRepository.save(new TaskStateHistory(
                saved.getId(), taskProperties.getTask().getInitialState(), now));
        return TaskMapper.toResponse(saved);
    }

    /** Возвращает задачу; при отсутствии — {@link TaskNotFoundException} (→ 404). */
    @Transactional(readOnly = true)
    public TaskResponse getTask(UUID id) {
        return taskRepository.findById(id)
                .map(TaskMapper::toResponse)
                .orElseThrow(() -> new TaskNotFoundException(id));
    }

    /** История состояний в хронологическом порядке (AC-03); 404 при отсутствии задачи. */
    @Transactional(readOnly = true)
    public TaskHistoryResponse getHistory(UUID id) {
        if (!taskRepository.existsById(id)) {
            throw new TaskNotFoundException(id);
        }
        List<TaskStateHistory> history = historyRepository.findByTaskIdOrderByStartedAtAscIdAsc(id);
        List<TaskStateEntryResponse> states = history.stream().map(TaskMapper::toEntry).toList();
        return new TaskHistoryResponse(id, states);
    }

    /**
     * Текущее состояние — последняя запись истории (FR-03, AC-04).
     * Пустая история при существующей задаче — нарушение инварианта
     * (design.md §9) → {@link IllegalStateException} (→ 500).
     */
    @Transactional(readOnly = true)
    public TaskStateResponse getCurrentState(UUID id) {
        if (!taskRepository.existsById(id)) {
            throw new TaskNotFoundException(id);
        }
        return historyRepository.findFirstByTaskIdOrderByStartedAtDescIdDesc(id)
                .map(TaskMapper::toState)
                .orElseThrow(() -> new IllegalStateException(
                        "История состояний задачи пуста: " + id));
    }

    /**
     * Добавляет запись в историю (append-only, без дедупликации — DEC-005);
     * возвращает новое текущее состояние. 404 при отсутствии задачи.
     */
    @Transactional
    public TaskStateResponse changeState(UUID id, TaskStateChangeRequest request) {
        if (!taskRepository.existsById(id)) {
            throw new TaskNotFoundException(id);
        }
        TaskStateHistory saved = historyRepository.save(
                new TaskStateHistory(id, request.state(), clock.instant()));
        return TaskMapper.toState(saved);
    }
}
