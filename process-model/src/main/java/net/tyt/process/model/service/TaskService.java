package net.tyt.process.model.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import net.tyt.process.model.TaskProperties;
import net.tyt.process.model.dto.Task;
import net.tyt.process.model.dto.TaskPage;
import net.tyt.process.model.dto.TaskState;
import net.tyt.process.model.exception.TaskNotFoundException;
import net.tyt.process.model.repository.TaskRepository;
import net.tyt.process.model.repository.TaskStateRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Сервис задач (design.md §9, §6.3). Публичный интерфейс — контракт
 * unit-тестов (§14.1). Системные времена — через инжектируемый {@link Clock}.
 *
 * <p>Конвенция импортов (design.md §8): публичный контракт — simple-name
 * классов {@code dto.*}; сущности {@code domain.*} в этом классе
 * обозначаются полностью квалифицированными именами.
 */
@Service
public class TaskService {

    private final TaskRepository taskRepository;
    private final TaskStateRepository stateRepository;
    private final TaskProperties taskProperties;
    private final Clock clock;

    public TaskService(TaskRepository taskRepository,
                       TaskStateRepository stateRepository,
                       TaskProperties taskProperties,
                       Clock clock) {
        this.taskRepository = taskRepository;
        this.stateRepository = stateRepository;
        this.taskProperties = taskProperties;
        this.clock = clock;
    }

    /**
     * Создаёт задачу и её начальную запись состояния (state —
     * {@code initialState} из {@link TaskProperties}, {@code seq = 1},
     * design.md §5.2/§6.3) — атомарно (AC-02). Системные поля
     * {@code id}/{@code createdAt} из тела запроса игнорируются (§7.2).
     */
    @Transactional
    public Task createTask(Task request) {
        Instant now = clock.instant();
        net.tyt.process.model.domain.Task saved = taskRepository.save(
                new net.tyt.process.model.domain.Task(
                        request.name(), request.urgency(), request.assignee(), now));
        stateRepository.save(new net.tyt.process.model.domain.TaskState(
                saved, taskProperties.getTask().getInitialState(), now, 1L));
        // новая задача находится в начальном состоянии → может быть запущена
        return saved.toDto(true);
    }

    /** Возвращает задачу; при отсутствии — {@link TaskNotFoundException} (→ 404). */
    @Transactional(readOnly = true)
    public Task getTask(UUID id) {
        net.tyt.process.model.domain.Task task = taskRepository.findById(id)
                .orElseThrow(() -> new TaskNotFoundException(id));
        return task.toDto(isLaunchable(currentStateOf(task).getState()));
    }

    /**
     * История состояний — по возрастанию {@code seq} (design.md §5.3, AC-03);
     * 404 при отсутствии задачи.
     */
    @Transactional(readOnly = true)
    public List<TaskState> getHistory(UUID id) {
        if (!taskRepository.existsById(id)) {
            throw new TaskNotFoundException(id);
        }
        return stateRepository.findByTaskIdOrderBySeqAsc(id).stream()
                .map(net.tyt.process.model.domain.TaskState::toDto)
                .toList();
    }

    /**
     * Текущее состояние — запись с {@code max(seq)} (FR-03, AC-04).
     * Пустая история при существующей задаче — нарушение инварианта
     * (design.md §9) → {@link IllegalStateException} (→ 500).
     */
    @Transactional(readOnly = true)
    public TaskState getCurrentState(UUID id) {
        if (!taskRepository.existsById(id)) {
            throw new TaskNotFoundException(id);
        }
        return stateRepository.findFirstByTaskIdOrderBySeqDesc(id)
                .map(net.tyt.process.model.domain.TaskState::toDto)
                .orElseThrow(() -> new IllegalStateException(
                        "История состояний задачи пуста: " + id));
    }

    /**
     * Добавляет запись состояния в историю (append-only, без дедупликации —
     * DEC-005); {@code seq = max(seq) + 1} (ADR-006); системные поля
     * {@code id}/{@code taskId}/{@code startedAt}/{@code seq} из тела
     * запроса игнорируются (§7.2). Возвращает новую запись.
     * Конфликт {@code UNIQUE (task_id, seq)} (параллельные вызовы) —
     * {@code DataIntegrityViolationException} → 500 (design.md §6.3, §17).
     */
    @Transactional
    public TaskState changeState(UUID id, TaskState request) {
        net.tyt.process.model.domain.Task task = taskRepository.findById(id)
                .orElseThrow(() -> new TaskNotFoundException(id));
        Long nextSeq = stateRepository.findFirstByTaskIdOrderBySeqDesc(id)
                .map(net.tyt.process.model.domain.TaskState::getSeq)
                .orElse(0L) + 1L;
        Instant now = clock.instant();
        net.tyt.process.model.domain.TaskState saved = stateRepository.save(
                new net.tyt.process.model.domain.TaskState(task, request.state(), now, nextSeq));
        return saved.toDto();
    }

    /**
     * Список задач с пагинацией (design.md §4–§6, ADR-001): по странице
     * (≤ 100) — ровно **два** запроса, без N+1:
     * <ol>
     *   <li>страница задач через Spring Data {@code Pageable}
     *       ({@code findAll(PageRequest)}, сортировка {@code createdAt DESC});</li>
     *   <li>один JPQL-запрос «последнее состояние по набору id»
     *       ({@code findLatestByTaskIdIn}).</li>
     * </ol>
     * Каждая задача транзакционно создаётся с начальной записью {@code СОЗДАНА}
     * ({@code seq=1}), поэтому в карте «последних состояний» всегда есть запись
     * на задачу. Если записи нет — нарушение инварианта →
     * {@link IllegalStateException} (→ 500, как {@code getCurrentState} §9).
     */
    @Transactional(readOnly = true)
    public TaskPage listTasks(int page, int size) {
        Page<net.tyt.process.model.domain.Task> pageResult =
                taskRepository.findAll(PageRequest.of(page, size,
                        Sort.by("createdAt").descending()));
        List<UUID> ids = pageResult.getContent().stream()
                .map(net.tyt.process.model.domain.Task::getId)
                .toList();
        Map<UUID, net.tyt.process.model.domain.TaskState> latest =
                ids.isEmpty() ? Map.of() : stateRepository.findLatestByTaskIdIn(ids).stream()
                        .collect(Collectors.toMap(
                                s -> s.getTask().getId(),
                                Function.identity()));
        List<net.tyt.process.model.dto.TaskEntry> content = new ArrayList<>();
        for (net.tyt.process.model.domain.Task t : pageResult.getContent()) {
            net.tyt.process.model.domain.TaskState st = latest.get(t.getId());
            if (st == null) {
                throw new IllegalStateException("Отсутствует состояние задачи: " + t.getId());
            }
            content.add(new net.tyt.process.model.dto.TaskEntry(
                    t.toDto(isLaunchable(st.getState())), st.toDto()));
        }
        return new TaskPage(content, pageResult.getNumber(), pageResult.getSize(),
                pageResult.getTotalElements(), pageResult.getTotalPages());
    }

    /**
     * Признак «задача может быть запущена в процесс» (DEC-008): текущее
     * состояние совпадает с {@code process-model.task.initial-state}
     * (конфигурируемо, DEC-005).
     */
    private boolean isLaunchable(String currentState) {
        return currentState != null
                && currentState.equals(taskProperties.getTask().getInitialState());
    }

    /** Текущая запись состояния задачи — с {@code max(seq)} (инвариант: непустая). */
    private net.tyt.process.model.domain.TaskState currentStateOf(
            net.tyt.process.model.domain.Task task) {
        return stateRepository.findFirstByTaskIdOrderBySeqDesc(task.getId())
                .orElseThrow(() -> new IllegalStateException(
                        "История состояний задачи пуста: " + task.getId()));
    }
}
