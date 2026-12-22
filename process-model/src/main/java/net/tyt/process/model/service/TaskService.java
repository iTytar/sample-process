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
import net.tyt.process.model.domain.Task;
import net.tyt.process.model.domain.TaskPage;
import net.tyt.process.model.domain.TaskProcessLink;
import net.tyt.process.model.domain.TaskState;
import net.tyt.process.model.exception.TaskAlreadyInProcessException;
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
 * <p>Конвенция импортов (TASK-014, design.md §7.2): публичный контракт —
 * simple-name классов доменной модели {@code domain.*}; сущности
 * {@code jpa.*Entity} в этом классе обозначаются полностью
 * квалифицированными именами, конвертация на границе —
 * {@code toDomain()}/{@code fromDomain()} (FR-06).
 *
 * <p><b>TASK-013 (ADR-006):</b> состояние задачи — {@code ProcessStep{id, name}}
 * (новая колонка {@code task_state.state_id}); флаг задачи
 * {@code acknoledged} (переименован из {@code launchable}, DEC-006) —
 * вычисляется по {@code state.id == "initial" && processInstanceId == null}
 * (ADR-006 §4).
 */
@Service
public class TaskService {

    /** Лимит длины name состояния (колонка {@code task_state.state}, length=100). */
    private static final int STATE_NAME_LENGTH = 100;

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
     * Создаёт задачу и её начальную запись состояния (TASK-013, ADR-006 §1:
     * {@code {initial, <process-model.task.initial-state>}}, {@code seq = 1},
     * design.md §5.2/§6.3) — атомарно (AC-02). Системные поля
     * {@code id}/{@code createdAt} из тела запроса игнорируются (§7.2).
     */
    @Transactional
    public Task createTask(Task request) {
        Instant now = clock.instant();
        net.tyt.process.model.jpa.TaskEntity saved = taskRepository.save(
                new net.tyt.process.model.jpa.TaskEntity(
                        request.name(), request.urgency(), request.assignee(), now));
        stateRepository.save(new net.tyt.process.model.jpa.TaskStateEntity(
                saved, TaskProperties.STATE_ID_INITIAL,
                taskProperties.getTask().getInitialState(), now, 1L));
        // новая задача: состояние {initial, …}, processInstanceId == null →
        // acknoledged = true (ADR-006 §4)
        return saved.toDomain().withAcknoledged(true);
    }

    /** Возвращает задачу; при отсутствии — {@link TaskNotFoundException} (→ 404). */
    @Transactional(readOnly = true)
    public Task getTask(UUID id) {
        net.tyt.process.model.jpa.TaskEntity task = taskRepository.findById(id)
                .orElseThrow(() -> new TaskNotFoundException(id));
        return task.toDomain().withAcknoledged(isAcknoledged(currentStateOf(task).getStateId(),
                task.getProcessInstanceId()));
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
                .map(net.tyt.process.model.jpa.TaskStateEntity::toDomain)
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
                .map(net.tyt.process.model.jpa.TaskStateEntity::toDomain)
                .orElseThrow(() -> new IllegalStateException(
                        "История состояний задачи пуста: " + id));
    }

    /**
     * Добавляет запись состояния в историю (append-only, без дедупликации —
     * DEC-005); новое тело (TASK-013, ADR-006 §6):
     * {@code {"state": {"id"?,"name"}}} → запись
     * {@code {id, name}} (id опционален — {@code null} допустим, legacy-форма);
     * {@code seq = max(seq) + 1} (ADR-006); тримминг name до 100
     * (колонка {@code state}); трекер активных шагов <b>не изменяется</b>.
     * Системные поля {@code id}/{@code taskId}/{@code startedAt}/{@code seq}
     * из тела запроса игнорируются (§7.2). Возвращает новую запись.
     * Конфликт {@code UNIQUE (task_id, seq)} (параллельные вызовы) —
     * {@code DataIntegrityViolationException} → 500 (design.md §6.3, §17).
     */
    @Transactional
    public TaskState changeState(UUID id, TaskState request) {
        net.tyt.process.model.jpa.TaskEntity task = taskRepository.findById(id)
                .orElseThrow(() -> new TaskNotFoundException(id));
        Long nextSeq = stateRepository.findFirstByTaskIdOrderBySeqDesc(id)
                .map(net.tyt.process.model.jpa.TaskStateEntity::getSeq)
                .orElse(0L) + 1L;
        Instant now = clock.instant();
        net.tyt.process.model.jpa.TaskStateEntity saved = stateRepository.save(
                new net.tyt.process.model.jpa.TaskStateEntity(task,
                        request.state().id(),
                        truncateStateName(request.state().name()), now, nextSeq));
        return saved.toDomain();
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
     * Каждая задача транзакционно создаётся с начальной записью
     * {@code {initial, <initial-state>}} ({@code seq=1}), поэтому в карте
     * «последних состояний» всегда есть запись на задачу. Если записи нет —
     * нарушение инварианта → {@link IllegalStateException} (→ 500, как
     * {@code getCurrentState} §9).
     */
    @Transactional(readOnly = true)
    public TaskPage listTasks(int page, int size) {
        Page<net.tyt.process.model.jpa.TaskEntity> pageResult =
                taskRepository.findAll(PageRequest.of(page, size,
                        Sort.by("createdAt").descending()));
        List<UUID> ids = pageResult.getContent().stream()
                .map(net.tyt.process.model.jpa.TaskEntity::getId)
                .toList();
        Map<UUID, net.tyt.process.model.jpa.TaskStateEntity> latest =
                ids.isEmpty() ? Map.of() : stateRepository.findLatestByTaskIdIn(ids).stream()
                        .collect(Collectors.toMap(
                                s -> s.getTask().getId(),
                                Function.identity()));
        List<net.tyt.process.model.domain.TaskEntry> content = new ArrayList<>();
        for (net.tyt.process.model.jpa.TaskEntity t : pageResult.getContent()) {
            net.tyt.process.model.jpa.TaskStateEntity st = latest.get(t.getId());
            if (st == null) {
                throw new IllegalStateException("Отсутствует состояние задачи: " + t.getId());
            }
            content.add(new net.tyt.process.model.domain.TaskEntry(
                    t.toDomain().withAcknoledged(isAcknoledged(st.getStateId(),
                            t.getProcessInstanceId())),
                    st.toDomain()));
        }
        return new TaskPage(content, pageResult.getNumber(), pageResult.getSize(),
                pageResult.getTotalElements(), pageResult.getTotalPages());
    }

    /**
     * Признак {@code acknoledged} задачи (переименован из «launchable» —
     * DEC-006, TASK-013; логика вычисления без изменений — ADR-006 §4):
     * текущее состояние задачи — начальное ({@code state.id == "initial",
     * TASK-013/ADR-006 §1; ранее — сравнение имени с
     * {@code process-model.task.initial-state}, DEC-005) <b>и</b>
     * {@code processInstanceId == null} (задача ещё не запускалась — защита
     * от повторного запуска, ADR-007/DEC-010, AC-08).
     *
     * @param stateId           id текущего состояния задачи (запись с
     *                          {@code max(seq)}; nullable — legacy)
     * @param processInstanceId идентификатор запущенного инстанса (nullable)
     */
    private boolean isAcknoledged(String stateId, String processInstanceId) {
        return stateId != null
                && stateId.equals(TaskProperties.STATE_ID_INITIAL)
                && processInstanceId == null;
    }

    /**
     * Обратная связь: привязывает задачу к запущенному процессу (ADR-007,
     * ревизия 2, DEC-010) — синхронный эндпоинт {@code POST /api/v1/tasks/{id}/process}
     * (вызывается UI сразу после {@code 202} от {@code startProcess}).
     *
     * <p>В одной транзакции: проверка задачи + guard {@code processInstanceId==null}
     * (иначе 409 — защита от повторного запуска, AC-08) + установка
     * {@code processInstanceId}/{@code processKey}. <b>Запись состояния не
     * добавляется</b> (ревизия 3, DEC-012/DEC-015): состояние задачи до прихода
     * первого события движка остаётся предыдущим («СОЗДАНА»); постоянное
     * «НЕ ОПРЕДЕЛЕНО» снято.
     *
     * @param id   id задачи
     * @param link вход DTO ({@code processKey}, {@code processInstanceId})
     * @return DTO задачи (после привязки {@code acknoledged=false})
     * @throws TaskNotFoundException       если задача не найдена (→ 404)
     * @throws TaskAlreadyInProcessException если уже привязана (→ 409)
     */
    @Transactional
    public Task associateProcess(UUID id, TaskProcessLink link) {
        net.tyt.process.model.jpa.TaskEntity task = taskRepository.findById(id)
                .orElseThrow(() -> new TaskNotFoundException(id));
        if (task.getProcessInstanceId() != null) {
            throw new TaskAlreadyInProcessException(id);
        }
        task.setProcessInstanceId(link.processInstanceId());
        task.setProcessKey(link.processKey());
        return task.toDomain().withAcknoledged(isAcknoledged(currentStateOf(task).getStateId(),
                task.getProcessInstanceId()));
    }

    /** Текущая запись состояния задачи — с {@code max(seq)} (инвариант: непустая). */
    private net.tyt.process.model.jpa.TaskStateEntity currentStateOf(
            net.tyt.process.model.jpa.TaskEntity task) {
        return stateRepository.findFirstByTaskIdOrderBySeqDesc(task.getId())
                .orElseThrow(() -> new IllegalStateException(
                        "История состояний задачи пуста: " + task.getId()));
    }

    /** Ограничение длины name состояния (колонка {@code state}, length=100). */
    private String truncateStateName(String stateName) {
        return stateName.length() > STATE_NAME_LENGTH
                ? stateName.substring(0, STATE_NAME_LENGTH) : stateName;
    }
}
