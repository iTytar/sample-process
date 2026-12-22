package net.tyt.process.model.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import net.tyt.process.model.TaskProperties;
import net.tyt.process.model.domain.Urgency;
import net.tyt.process.model.domain.ProcessStep;
import net.tyt.process.model.domain.Task;
import net.tyt.process.model.domain.TaskEntry;
import net.tyt.process.model.domain.TaskPage;
import net.tyt.process.model.domain.TaskProcessLink;
import net.tyt.process.model.domain.TaskState;
import net.tyt.process.model.exception.TaskAlreadyInProcessException;
import net.tyt.process.model.exception.TaskNotFoundException;
import net.tyt.process.model.repository.TaskRepository;
import net.tyt.process.model.repository.TaskStateRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Unit-тесты {@link TaskService} (design.md §14.1; TASK-013, ADR-006/
 * DEC-006): без Spring-контекста, фиксированный {@link Clock},
 * Mockito + AssertJ.
 *
 * <p>TASK-013: флаг {@code acknoledged} (переименован из {@code launchable},
 * чистое переименование) — вычисляется по {@code state.id == "initial" &&
 * processInstanceId == null} (ADR-006 §4); начальная запись создания —
 * {@code {initial, <process-model.task.initial-state>}};
 * {@code changeState} — новое тело {@code {"state":{"id"?,"name"}}}.
 *
 * <p>Конвенция импортов (design.md §8): simple-name {@code dto.*};
 * сущности {@code domain.*} — полностью квалифицированные имена.
 */
@ExtendWith(MockitoExtension.class)
class TaskServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    @Mock
    private TaskRepository taskRepository;

    @Mock
    private TaskStateRepository stateRepository;

    private TaskProperties properties;
    private TaskService service;

    @BeforeEach
    void setUp() {
        properties = new TaskProperties();
        service = new TaskService(taskRepository, stateRepository,
                properties, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static net.tyt.process.model.jpa.TaskStateEntity state(
            net.tyt.process.model.jpa.TaskEntity task, String stateId, String state,
            Instant startedAt, long seq) {
        return new net.tyt.process.model.jpa.TaskStateEntity(
                task, stateId, state, startedAt, seq);
    }

    // --- createTask (AC-01, AC-02; TASK-013: {initial, <initial-state>}) ---

    @Test
    void createTaskSavesTaskWithSystemCreatedAtAndInitialRecordSeqOne() {
        when(taskRepository.save(any(net.tyt.process.model.jpa.TaskEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(stateRepository.save(any(net.tyt.process.model.jpa.TaskStateEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        // id/createdAt — системные поля, на входе могут отсутствовать (§7.2)
        Task response = service.createTask(
                new Task(null, "Мигрировать сервис", Urgency.HIGH, "ivan.petrov", null,
                        false, null, null));

        ArgumentCaptor<net.tyt.process.model.jpa.TaskEntity> taskCaptor =
                ArgumentCaptor.forClass(net.tyt.process.model.jpa.TaskEntity.class);
        verify(taskRepository).save(taskCaptor.capture());
        net.tyt.process.model.jpa.TaskEntity savedTask = taskCaptor.getValue();
        assertThat(savedTask.getId()).isNotNull();
        assertThat(savedTask.getName()).isEqualTo("Мигрировать сервис");
        assertThat(savedTask.getUrgency()).isEqualTo(Urgency.HIGH);
        assertThat(savedTask.getAssignee()).isEqualTo("ivan.petrov");
        assertThat(savedTask.getCreatedAt()).isEqualTo(NOW);

        // ровно одна начальная запись: {initial, СОЗДАНА}, startedAt = now, seq = 1
        // (TASK-013, ADR-006 §1: id — системная константа, name — из конфига)
        ArgumentCaptor<net.tyt.process.model.jpa.TaskStateEntity> stateCaptor =
                ArgumentCaptor.forClass(net.tyt.process.model.jpa.TaskStateEntity.class);
        verify(stateRepository).save(stateCaptor.capture());
        net.tyt.process.model.jpa.TaskStateEntity initial = stateCaptor.getValue();
        assertThat(initial.getTask().getId()).isEqualTo(savedTask.getId());
        assertThat(initial.getStateId()).isEqualTo(TaskProperties.STATE_ID_INITIAL);
        assertThat(initial.getState()).isEqualTo("СОЗДАНА");
        assertThat(initial.getStartedAt()).isEqualTo(NOW);
        assertThat(initial.getSeq()).isEqualTo(1L);

        assertThat(response.id()).isEqualTo(savedTask.getId());
        assertThat(response.name()).isEqualTo("Мигрировать сервис");
        assertThat(response.createdAt()).isEqualTo(NOW);
        // новая задача — в начальном состоянии, процесс не запущен →
        // acknoledged = true (ADR-006 §4)
        assertThat(response.acknoledged()).isTrue();
        verifyNoMoreInteractions(taskRepository, stateRepository);
    }

    @Test
    void createTaskIgnoresSystemFieldsFromRequest() {
        UUID requestedId = UUID.randomUUID();
        Instant requestedCreatedAt = NOW.plusSeconds(42);
        when(taskRepository.save(any(net.tyt.process.model.jpa.TaskEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(stateRepository.save(any(net.tyt.process.model.jpa.TaskStateEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        service.createTask(new Task(requestedId, "Задача", Urgency.LOW, null, requestedCreatedAt,
                false, null, null));

        ArgumentCaptor<net.tyt.process.model.jpa.TaskEntity> taskCaptor =
                ArgumentCaptor.forClass(net.tyt.process.model.jpa.TaskEntity.class);
        verify(taskRepository).save(taskCaptor.capture());
        net.tyt.process.model.jpa.TaskEntity savedTask = taskCaptor.getValue();
        // id — системный (генерируется доменом), createdAt — из Clock
        assertThat(savedTask.getId()).isNotEqualTo(requestedId);
        assertThat(savedTask.getCreatedAt()).isEqualTo(NOW).isNotEqualTo(requestedCreatedAt);

        ArgumentCaptor<net.tyt.process.model.jpa.TaskStateEntity> stateCaptor =
                ArgumentCaptor.forClass(net.tyt.process.model.jpa.TaskStateEntity.class);
        verify(stateRepository).save(stateCaptor.capture());
        assertThat(stateCaptor.getValue().getTask().getId()).isEqualTo(savedTask.getId());
    }

    @Test
    void createTaskUsesInitialStateFromTaskProperties() {
        properties.getTask().setInitialState("НОВАЯ");
        when(taskRepository.save(any(net.tyt.process.model.jpa.TaskEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(stateRepository.save(any(net.tyt.process.model.jpa.TaskStateEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        Task response = service.createTask(
                new Task(null, "Задача", Urgency.LOW, null, null, false, null, null));

        ArgumentCaptor<net.tyt.process.model.jpa.TaskStateEntity> stateCaptor =
                ArgumentCaptor.forClass(net.tyt.process.model.jpa.TaskStateEntity.class);
        verify(stateRepository).save(stateCaptor.capture());
        // id — системный "initial", name — из конфига (ADR-006 §1)
        assertThat(stateCaptor.getValue().getStateId()).isEqualTo(TaskProperties.STATE_ID_INITIAL);
        assertThat(stateCaptor.getValue().getState()).isEqualTo("НОВАЯ");
        // acknoledged — по id, имя из конфига на расчёт не влияет
        assertThat(response.acknoledged()).isTrue();
    }

    // --- getTask ---

    @Test
    void getTaskReturnsDtoWhenFound() {
        net.tyt.process.model.jpa.TaskEntity task =
                new net.tyt.process.model.jpa.TaskEntity("Задача", Urgency.LOW, null, NOW);
        when(taskRepository.findById(task.getId())).thenReturn(Optional.of(task));
        // текущее состояние = {initial, СОЗДАНА}, processInstanceId = null
        // → acknoledged = true (ADR-006 §4)
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(task.getId()))
                .thenReturn(Optional.of(
                        state(task, TaskProperties.STATE_ID_INITIAL, "СОЗДАНА", NOW, 1L)));

        Task response = service.getTask(task.getId());

        assertThat(response.id()).isEqualTo(task.getId());
        assertThat(response.name()).isEqualTo("Задача");
        assertThat(response.urgency()).isEqualTo(Urgency.LOW);
        assertThat(response.assignee()).isNull();
        assertThat(response.createdAt()).isEqualTo(NOW);
        assertThat(response.acknoledged()).isTrue();
    }

    @Test
    void getTaskThrowsWhenNotFound() {
        UUID id = UUID.randomUUID();
        when(taskRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getTask(id))
                .isInstanceOf(TaskNotFoundException.class)
                .hasMessage("Задача не найдена: " + id);
    }

    // --- getHistory (AC-03) ---

    @Test
    void getHistoryReturnsRecordsInSeqAscOrder() {
        UUID id = UUID.randomUUID();
        when(taskRepository.existsById(id)).thenReturn(true);
        // репозиторий возвращает записи по seq ASC (derived query)
        when(stateRepository.findByTaskIdOrderBySeqAsc(id)).thenReturn(List.of(
                state(task(id), TaskProperties.STATE_ID_INITIAL, "СОЗДАНА", NOW, 1L),
                state(task(id), null, "В РАБОТЕ", NOW.plusSeconds(1), 2L),
                state(task(id), "stepA", "Шаг А", NOW.plusSeconds(2), 3L)));

        List<TaskState> history = service.getHistory(id);

        assertThat(history)
                .extracting(TaskState::seq)
                .containsExactly(1L, 2L, 3L);
        assertThat(history)
                .extracting(s -> s.state().id())
                .containsExactly(TaskProperties.STATE_ID_INITIAL, null, "stepA");
        assertThat(history)
                .extracting(s -> s.state().name())
                .containsExactly("СОЗДАНА", "В РАБОТЕ", "Шаг А");
        assertThat(history)
                .extracting(TaskState::startedAt)
                .containsExactly(NOW, NOW.plusSeconds(1), NOW.plusSeconds(2));
        assertThat(history)
                .allSatisfy(s -> assertThat(s.taskId()).isEqualTo(id));
    }

    @Test
    void getHistoryThrowsWhenTaskNotFound() {
        UUID id = UUID.randomUUID();
        when(taskRepository.existsById(id)).thenReturn(false);

        assertThatThrownBy(() -> service.getHistory(id))
                .isInstanceOf(TaskNotFoundException.class);
    }

    // --- getCurrentState (AC-04) ---

    @Test
    void getCurrentStateReturnsMaxSeqRecord() {
        UUID id = UUID.randomUUID();
        when(taskRepository.existsById(id)).thenReturn(true);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(
                        state(task(id), null, "В РАБОТЕ", NOW.plusSeconds(5), 3L)));

        TaskState response = service.getCurrentState(id);

        assertThat(response.state().name()).isEqualTo("В РАБОТЕ");
        assertThat(response.state().id()).isNull();
        assertThat(response.startedAt()).isEqualTo(NOW.plusSeconds(5));
        assertThat(response.seq()).isEqualTo(3L);
        assertThat(response.taskId()).isEqualTo(id);
    }

    @Test
    void getCurrentStateThrowsWhenTaskNotFound() {
        UUID id = UUID.randomUUID();
        when(taskRepository.existsById(id)).thenReturn(false);

        assertThatThrownBy(() -> service.getCurrentState(id))
                .isInstanceOf(TaskNotFoundException.class);
    }

    @Test
    void getCurrentStateThrowsOnEmptyHistory() {
        UUID id = UUID.randomUUID();
        when(taskRepository.existsById(id)).thenReturn(true);
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getCurrentState(id))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(id.toString());
    }

    // --- changeState (AC-03; TASK-013: новое тело {"state":{"id"?,"name"}}) ---

    @Test
    void changeStateAddsRecordWithSeqMaxPlusOne() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(
                        state(task, TaskProperties.STATE_ID_INITIAL, "СОЗДАНА", NOW, 1L)));
        when(stateRepository.save(any(net.tyt.process.model.jpa.TaskStateEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        TaskState response = service.changeState(id,
                new TaskState(null, null, new ProcessStep("stepA", "Шаг А"), null, null));

        ArgumentCaptor<net.tyt.process.model.jpa.TaskStateEntity> stateCaptor =
                ArgumentCaptor.forClass(net.tyt.process.model.jpa.TaskStateEntity.class);
        verify(stateRepository).save(stateCaptor.capture());
        net.tyt.process.model.jpa.TaskStateEntity added = stateCaptor.getValue();
        assertThat(added.getTask().getId()).isEqualTo(id);
        assertThat(added.getId()).isNotNull();
        assertThat(added.getStateId()).isEqualTo("stepA");
        assertThat(added.getState()).isEqualTo("Шаг А");
        assertThat(added.getStartedAt()).isEqualTo(NOW);
        assertThat(added.getSeq()).isEqualTo(2L);

        assertThat(response.state().id()).isEqualTo("stepA");
        assertThat(response.state().name()).isEqualTo("Шаг А");
        assertThat(response.startedAt()).isEqualTo(NOW);
        assertThat(response.seq()).isEqualTo(2L);
        assertThat(response.taskId()).isEqualTo(id);
    }

    @Test
    void changeStateWithoutIdKeepsNullStateId() {
        // id опционален (ADR-006 §6): запись legacy-формы (state_id = null)
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(
                        state(task, TaskProperties.STATE_ID_INITIAL, "СОЗДАНА", NOW, 1L)));
        when(stateRepository.save(any(net.tyt.process.model.jpa.TaskStateEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        TaskState response = service.changeState(id,
                new TaskState(null, null, new ProcessStep(null, "В РАБОТЕ"), null, null));

        ArgumentCaptor<net.tyt.process.model.jpa.TaskStateEntity> stateCaptor =
                ArgumentCaptor.forClass(net.tyt.process.model.jpa.TaskStateEntity.class);
        verify(stateRepository).save(stateCaptor.capture());
        assertThat(stateCaptor.getValue().getStateId()).isNull();
        assertThat(stateCaptor.getValue().getState()).isEqualTo("В РАБОТЕ");
        assertThat(response.state().id()).isNull();
        assertThat(response.state().name()).isEqualTo("В РАБОТЕ");
    }

    @Test
    void changeStateTruncatesNameTo100() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(
                        state(task, TaskProperties.STATE_ID_INITIAL, "СОЗДАНА", NOW, 1L)));
        when(stateRepository.save(any(net.tyt.process.model.jpa.TaskStateEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        service.changeState(id, new TaskState(null, null,
                new ProcessStep(null, "x".repeat(150)), null, null));

        ArgumentCaptor<net.tyt.process.model.jpa.TaskStateEntity> stateCaptor =
                ArgumentCaptor.forClass(net.tyt.process.model.jpa.TaskStateEntity.class);
        verify(stateRepository).save(stateCaptor.capture());
        assertThat(stateCaptor.getValue().getState()).isEqualTo("x".repeat(100));
    }

    @Test
    void changeStateIgnoresSystemFieldsFromRequest() {
        UUID id = UUID.randomUUID();
        UUID requestedStateId = UUID.randomUUID();
        Instant requestedStartedAt = NOW.plusSeconds(42);
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(
                        state(task, TaskProperties.STATE_ID_INITIAL, "СОЗДАНА", NOW, 1L)));
        when(stateRepository.save(any(net.tyt.process.model.jpa.TaskStateEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        service.changeState(id,
                new TaskState(requestedStateId, id,
                        new ProcessStep("stepA", "Шаг А"), requestedStartedAt, 99L));

        ArgumentCaptor<net.tyt.process.model.jpa.TaskStateEntity> stateCaptor =
                ArgumentCaptor.forClass(net.tyt.process.model.jpa.TaskStateEntity.class);
        verify(stateRepository).save(stateCaptor.capture());
        net.tyt.process.model.jpa.TaskStateEntity added = stateCaptor.getValue();
        // id — системный (новый UUID), startedAt — из Clock, seq — max + 1;
        // id состояния — из тела (не системный)
        assertThat(added.getId()).isNotEqualTo(requestedStateId);
        assertThat(added.getStartedAt()).isEqualTo(NOW).isNotEqualTo(requestedStartedAt);
        assertThat(added.getSeq()).isEqualTo(2L);
        assertThat(added.getTask().getId()).isEqualTo(id);
        assertThat(added.getStateId()).isEqualTo("stepA");
    }

    @Test
    void changeStateThrowsWhenTaskNotFound() {
        UUID id = UUID.randomUUID();
        when(taskRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.changeState(id,
                new TaskState(null, id, new ProcessStep(null, "В РАБОТЕ"), null, null)))
                .isInstanceOf(TaskNotFoundException.class);
    }

    @Test
    void changeStateDoesNotDeduplicateRepeats() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(
                        state(task, TaskProperties.STATE_ID_INITIAL, "СОЗДАНА", NOW, 1L)));
        when(stateRepository.save(any(net.tyt.process.model.jpa.TaskStateEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        service.changeState(id, new TaskState(null, id,
                new ProcessStep(null, "В РАБОТЕ"), null, null));
        service.changeState(id, new TaskState(null, id,
                new ProcessStep(null, "В РАБОТЕ"), null, null));

        // append-only: повтор того же состояния — ещё одна запись
        verify(stateRepository, times(2)).save(any(net.tyt.process.model.jpa.TaskStateEntity.class));
    }

    @Test
    void changeStateDoesNotTouchProcessStepTracker() {
        // ручная смена состояния — трекер активных шагов не изменяется (ADR-006 §6)
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(
                        state(task, TaskProperties.STATE_ID_INITIAL, "СОЗДАНА", NOW, 1L)));
        when(stateRepository.save(any(net.tyt.process.model.jpa.TaskStateEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        service.changeState(id, new TaskState(null, id,
                new ProcessStep("stepA", "Шаг А"), null, null));

        verify(stateRepository).save(any(net.tyt.process.model.jpa.TaskStateEntity.class));
        verifyNoMoreInteractions(stateRepository);
        verifyNoMoreInteractions(taskRepository);
    }

    @Test
    void changeStatePropagatesSeqUniqueConstraintConflict() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(
                        state(task, TaskProperties.STATE_ID_INITIAL, "СОЗДАНА", NOW, 1L)));
        when(stateRepository.save(any(net.tyt.process.model.jpa.TaskStateEntity.class)))
                .thenThrow(new DataIntegrityViolationException(
                        "Violation of UNIQUE or PRIMARY KEY constraint: uq_task_state_task_seq"));

        // конфликт UNIQUE (task_id, seq) при параллельных changeState —
        // пробрасывается наверх (→ 500, design.md §6.3/§17)
        assertThatThrownBy(() -> service.changeState(id,
                new TaskState(null, id, new ProcessStep(null, "В РАБОТЕ"), null, null)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_task_state_task_seq");
    }

    // --- listTasks (design.md §4–§6, ADR-001) ---

    @Test
    void listTasksUsesPagingSortAndOneStateLookup() {
        UUID id1 = UUID.randomUUID();
        UUID id2 = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task1 =
                new net.tyt.process.model.jpa.TaskEntity("Задача 1", Urgency.HIGH,
                        "ivan.petrov", NOW);
        net.tyt.process.model.jpa.TaskEntity task2 =
                new net.tyt.process.model.jpa.TaskEntity("Задача 2", Urgency.LOW, null,
                        NOW.plusSeconds(1));
        // связываем entity с заданными id для предсказуемого маппинга
        net.tyt.process.model.jpa.TaskEntity entity1 = bindId(task1, id1);
        net.tyt.process.model.jpa.TaskEntity entity2 = bindId(task2, id2);
        PageRequest pageRequest = PageRequest.of(0, 20, Sort.by("createdAt").descending());
        when(taskRepository.findAll(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(entity1, entity2), pageRequest, 2));
        // findLatestByTaskIdIn возвращает последние состояния по seq (max) на задачу
        when(stateRepository.findLatestByTaskIdIn(any()))
                .thenReturn(List.of(
                        state(entity1, "stepA", "В РАБОТЕ", NOW.plusSeconds(5), 3L),
                        state(entity2, TaskProperties.STATE_ID_INITIAL, "СОЗДАНА",
                                NOW.plusSeconds(1), 1L)));

        TaskPage page = service.listTasks(0, 20);

        // сервис вызывает findAll с правильными page/size/сортировкой createdAt DESC
        ArgumentCaptor<Pageable> pageableCaptor =
                ArgumentCaptor.forClass(Pageable.class);
        verify(taskRepository).findAll(pageableCaptor.capture());
        assertThat(pageableCaptor.getValue().getPageNumber()).isEqualTo(0);
        assertThat(pageableCaptor.getValue().getPageSize()).isEqualTo(20);
        assertThat(pageableCaptor.getValue().getSort())
                .isEqualTo(Sort.by("createdAt").descending());

        // ровно один запрос «последнее состояние по набору» (нет N+1)
        verify(stateRepository).findLatestByTaskIdIn(List.of(id1, id2));
        verifyNoMoreInteractions(taskRepository, stateRepository);

        // строки — TaskEntry(task.toDto(), currentState.toDto()) с max(seq)
        assertThat(page).isNotNull();
        assertThat(page.content()).hasSize(2);
        assertThat(page.page()).isEqualTo(0);
        assertThat(page.size()).isEqualTo(20);
        assertThat(page.totalElements()).isEqualTo(2);
        assertThat(page.totalPages()).isEqualTo(1);

        TaskEntry first = page.content().get(0);
        assertThat(first.task().id()).isEqualTo(id1);
        assertThat(first.task().name()).isEqualTo("Задача 1");
        // состояние {stepA, …} ≠ initial → acknoledged = false (ADR-006 §4)
        assertThat(first.task().acknoledged()).isFalse();
        assertThat(first.currentState().state().id()).isEqualTo("stepA");
        assertThat(first.currentState().state().name()).isEqualTo("В РАБОТЕ");
        assertThat(first.currentState().seq()).isEqualTo(3L);
        assertThat(first.currentState().taskId()).isEqualTo(id1);

        TaskEntry second = page.content().get(1);
        assertThat(second.task().id()).isEqualTo(id2);
        // состояние {initial, …}, процесс не запущен → acknoledged = true
        assertThat(second.task().acknoledged()).isTrue();
        assertThat(second.currentState().state().id()).isEqualTo(TaskProperties.STATE_ID_INITIAL);
        assertThat(second.currentState().state().name()).isEqualTo("СОЗДАНА");
        assertThat(second.currentState().seq()).isEqualTo(1L);
    }

    @Test
    void listTasksEmptyPageSkipsStateLookup() {
        PageRequest pageRequest = PageRequest.of(0, 20, Sort.by("createdAt").descending());
        when(taskRepository.findAll(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), pageRequest, 0));

        TaskPage page = service.listTasks(0, 20);

        assertThat(page.content()).isEmpty();
        assertThat(page.page()).isEqualTo(0);
        assertThat(page.size()).isEqualTo(20);
        assertThat(page.totalElements()).isEqualTo(0);
        assertThat(page.totalPages()).isEqualTo(0);
        // пустая страница → запрос «последних состояний» не выполняется
        verify(taskRepository).findAll(any(Pageable.class));
        verify(stateRepository, never()).findLatestByTaskIdIn(any());
        verifyNoMoreInteractions(taskRepository, stateRepository);
    }

    // --- associateProcess (ADR-007, ревизия 2, AC-08/AC-09; ревизия 3 — DEC-012/015) ---

    @Test
    void associateProcessWritesProcessFieldsWithoutStateAppend() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(
                        state(task, TaskProperties.STATE_ID_INITIAL, "СОЗДАНА", NOW, 1L)));

        Task response = service.associateProcess(id,
                new TaskProcessLink("sampleProcess", "pi-123"));

        // processInstanceId/processKey записаны на задаче (AC-08)
        assertThat(task.getProcessInstanceId()).isEqualTo("pi-123");
        assertThat(task.getProcessKey()).isEqualTo("sampleProcess");

        // ревизия 3 (DEC-012/015): запись «НЕ ОПРЕДЕЛЕНО» НЕ добавляется (состояние
        // до первого события движка остаётся предыдущим — «СОЗДАНА»)
        verify(stateRepository, never()).save(any(net.tyt.process.model.jpa.TaskStateEntity.class));

        // после привязки processInstanceId != null → acknoledged = false (AC-08)
        assertThat(response.processInstanceId()).isEqualTo("pi-123");
        assertThat(response.processKey()).isEqualTo("sampleProcess");
        assertThat(response.acknoledged()).isFalse();
    }

    @Test
    void associateProcessThrowsWhenTaskNotFound() {
        UUID id = UUID.randomUUID();
        when(taskRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.associateProcess(id,
                new TaskProcessLink("sampleProcess", "pi-123")))
                .isInstanceOf(TaskNotFoundException.class)
                .hasMessage("Задача не найдена: " + id);
    }

    @Test
    void associateProcessThrowsAlreadyInProcessWhenProcessInstanceIdSet() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        task.setProcessInstanceId("pi-1");
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));

        // защита от повторного запуска (AC-08): processInstanceId != null → 409
        assertThatThrownBy(() -> service.associateProcess(id,
                new TaskProcessLink("sampleProcess", "pi-2")))
                .isInstanceOf(TaskAlreadyInProcessException.class)
                .hasMessage("Задача уже в процессе: " + id);
        // никаких записей состояния не создаётся и поля не перезаписываются
        verify(stateRepository, never()).save(any(net.tyt.process.model.jpa.TaskStateEntity.class));
        assertThat(task.getProcessInstanceId()).isEqualTo("pi-1");
    }

    // --- isAcknoledged (ADR-006 §4, TASK-013) ---

    @Test
    void getTaskNotAcknoledgedWhenProcessInstanceSet() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        task.setProcessInstanceId("pi-123");
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        // состояние == initial, но processInstanceId != null → не acknoledged (AC-08)
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(
                        state(task, TaskProperties.STATE_ID_INITIAL, "СОЗДАНА", NOW, 1L)));

        Task response = service.getTask(id);

        assertThat(response.acknoledged()).isFalse();
        assertThat(response.processInstanceId()).isEqualTo("pi-123");
    }

    @Test
    void getTaskNotAcknoledgedWhenStateIsNotInitial() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        // состояние {undefined, …} (processInstanceId = null) → не acknoledged
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(
                        state(task, TaskProperties.STATE_ID_UNDEFINED, "НЕ ОПРЕДЕЛЕНО",
                                NOW, 2L)));

        Task response = service.getTask(id);

        assertThat(response.acknoledged()).isFalse();
    }

    @Test
    void getTaskNotAcknoledgedWhenStateIsStep() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        // состояние {stepA, …} (processInstanceId = null) → не acknoledged
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(
                        state(task, "stepA", "Шаг А", NOW, 2L)));

        Task response = service.getTask(id);

        assertThat(response.acknoledged()).isFalse();
    }

    @Test
    void getTaskNotAcknoledgedWhenStateIdIsNullLegacy() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        // legacy-запись (state_id = null) → не acknoledged (R12)
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(state(task, null, "СОЗДАНА", NOW, 1L)));

        Task response = service.getTask(id);

        assertThat(response.acknoledged()).isFalse();
    }

    @Test
    void getTaskAcknoledgedWhenInitialAndNoProcessInstance() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity task = task(id);
        when(taskRepository.findById(id)).thenReturn(Optional.of(task));
        when(stateRepository.findFirstByTaskIdOrderBySeqDesc(id))
                .thenReturn(Optional.of(
                        state(task, TaskProperties.STATE_ID_INITIAL, "СОЗДАНА", NOW, 1L)));

        Task response = service.getTask(id);

        assertThat(response.acknoledged()).isTrue();
        assertThat(response.processInstanceId()).isNull();
        assertThat(response.processKey()).isNull();
    }

    @Test
    void listTasksNotAcknoledgedWhenProcessInstanceSet() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity entity = bindId(
                new net.tyt.process.model.jpa.TaskEntity("Задача", Urgency.HIGH,
                        "ivan.petrov", NOW), id);
        entity.setProcessInstanceId("pi-123");
        PageRequest pageRequest = PageRequest.of(0, 20, Sort.by("createdAt").descending());
        when(taskRepository.findAll(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(entity), pageRequest, 1));
        // состояние == initial, но processInstanceId != null → не acknoledged (AC-08)
        when(stateRepository.findLatestByTaskIdIn(any()))
                .thenReturn(List.of(
                        state(entity, TaskProperties.STATE_ID_INITIAL, "СОЗДАНА",
                                NOW.plusSeconds(1), 1L)));

        TaskPage page = service.listTasks(0, 20);

        assertThat(page.content().get(0).task().acknoledged()).isFalse();
        assertThat(page.content().get(0).task().processInstanceId()).isEqualTo("pi-123");
    }

    @Test
    void listTasksThrowsWhenTaskHasNoState() {
        UUID id = UUID.randomUUID();
        net.tyt.process.model.jpa.TaskEntity entity = bindId(
                new net.tyt.process.model.jpa.TaskEntity("Задача", Urgency.HIGH,
                        "ivan.petrov", NOW), id);
        PageRequest pageRequest = PageRequest.of(0, 20, Sort.by("createdAt").descending());
        when(taskRepository.findAll(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(entity), pageRequest, 1));
        // инвариант нарушен: в карте «последних состояний» нет записи для задачи
        when(stateRepository.findLatestByTaskIdIn(any())).thenReturn(List.of());

        assertThatThrownBy(() -> service.listTasks(0, 20))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(id.toString());
    }

    /** Отсоединённая (detached) сущность Task с заданным id — для мок-сценариев. */
    private static net.tyt.process.model.jpa.TaskEntity task(UUID id) {
        return net.tyt.process.model.jpa.TaskEntity.fromDomain(
                new Task(id, "Задача", Urgency.LOW, null, NOW, false, null, null));
    }

    /** Сущность Task с явно заданным id (обходной путь: fromDomain + зеркальный id). */
    private static net.tyt.process.model.jpa.TaskEntity bindId(
            net.tyt.process.model.jpa.TaskEntity source, UUID id) {
        return net.tyt.process.model.jpa.TaskEntity.fromDomain(
                new Task(id, source.getName(), source.getUrgency(),
                        source.getAssignee(), source.getCreatedAt(), false, null, null));
    }
}
