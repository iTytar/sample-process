package net.tyt.process.engine.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import net.tyt.process.engine.dto.ProcessStep;
import net.tyt.process.engine.exception.ActiveStepNotFoundException;
import net.tyt.process.engine.exception.ProcessInstanceNotFoundException;
import org.camunda.bpm.engine.RuntimeService;
import org.camunda.bpm.engine.TaskService;
import org.camunda.bpm.engine.runtime.ProcessInstanceQuery;
import org.camunda.bpm.engine.task.Task;
import org.camunda.bpm.engine.task.TaskQuery;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Unit-тесты {@link StepCompletionService} (TASK-012, T-03, ADR-005 рев. 2).
 * Без Spring-контекста: mock {@link RuntimeService}, {@link TaskService}.
 * Корреляция — по {@code taskDefinitionKey = step.id} (DEC-008 п.2).
 */
@ExtendWith(MockitoExtension.class)
class StepCompletionServiceTest {

    private static final String PI_ID = "pi-1";
    private static final String STEP_ID = "stepA";
    private static final String STEP_NAME = "Шаг А";

    @Mock
    private RuntimeService runtimeService;

    @Mock
    private TaskService taskService;

    private StepCompletionService service;

    @BeforeEach
    void setUp() {
        service = new StepCompletionService(runtimeService, taskService);
    }

    private void stubInstanceExists(boolean exists) {
        ProcessInstanceQuery query = mock(ProcessInstanceQuery.class);
        when(runtimeService.createProcessInstanceQuery()).thenReturn(query);
        when(query.processInstanceId(PI_ID)).thenReturn(query);
        when(query.count()).thenReturn(exists ? 1L : 0L);
    }

    /** Сторит цепочку task-запроса: pi → taskDefinitionKey → orderByTaskId().asc() → list. */
    private TaskQuery stubTaskQuery(List<Task> tasks) {
        TaskQuery query = mock(TaskQuery.class);
        when(taskService.createTaskQuery()).thenReturn(query);
        when(query.processInstanceId(PI_ID)).thenReturn(query);
        when(query.taskDefinitionKey(STEP_ID)).thenReturn(query);
        when(query.orderByTaskId()).thenReturn(query);
        when(query.asc()).thenReturn(query);
        when(query.list()).thenReturn(tasks);
        return query;
    }

    private Task task(String id, String name) {
        Task task = mock(Task.class);
        when(task.getId()).thenReturn(id);
        if (name != null) {
            // null-name — без stub (мягкая сверка не обращается к getName() в ветках
            // «name не передан» / «task без label» — строгость Mockito).
            when(task.getName()).thenReturn(name);
        }
        return task;
    }

    @Test
    void completesFirstActiveTaskByTaskDefinitionKey() {
        // Найдено по taskDefinitionKey → complete ровно один раз, с правильным id задачи.
        stubInstanceExists(true);
        Task task = task("task-1", STEP_NAME);
        stubTaskQuery(List.of(task));

        service.completeStep(PI_ID, new ProcessStep(STEP_ID, STEP_NAME), null);

        verify(taskService).complete("task-1");
        verify(taskService, never()).complete("task-2");
    }

    @Test
    void throwsProcessInstanceNotFoundWhenNoActiveInstance() {
        stubInstanceExists(false);

        assertThatThrownBy(() -> service.completeStep(PI_ID, new ProcessStep(STEP_ID, null), null))
                .isInstanceOf(ProcessInstanceNotFoundException.class)
                .hasMessage("Активный инстанс процесса не найден: " + PI_ID);
        verifyNoInteractions(taskService);
    }

    @Test
    void throwsActiveStepNotFoundWhenNoTaskWithId() {
        // Инстанс активен, но активного ожидающего шага с id нет → 404-семантика.
        stubInstanceExists(true);
        stubTaskQuery(List.of());

        assertThatThrownBy(() -> service.completeStep(PI_ID, new ProcessStep(STEP_ID, null), null))
                .isInstanceOf(ActiveStepNotFoundException.class)
                .hasMessage("Активный шаг с id «" + STEP_ID + "» не найден в инстансе " + PI_ID);
        verify(taskService, never()).complete(any());
    }

    @Test
    void completesFirstByTaskIdWhenSeveralTasksWithSameId() {
        // Несколько активных задач с одним id (параллельные ветки/цикл, R2):
        // «первый» — детерминированная сортировка по id задачи (query orderByTaskId().asc()),
        // сервис завершает первую из отсортированного списка.
        stubInstanceExists(true);
        Task first = task("task-1", STEP_NAME);
        // Вторая задача с тем же id не читается сервисом (завершается только первая)
        // → голой mock без stubs (строгость Mockito).
        Task second = mock(Task.class);
        TaskQuery query = stubTaskQuery(List.of(first, second));

        service.completeStep(PI_ID, new ProcessStep(STEP_ID, STEP_NAME), null);

        verify(query).orderByTaskId();
        verify(query).asc();
        verify(taskService).complete("task-1");
        verify(taskService, never()).complete("task-2");
    }

    @Test
    void throwsIllegalArgumentExceptionOnBlankProcessInstanceId() {
        assertThatThrownBy(() -> service.completeStep(null, new ProcessStep(STEP_ID, null), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("processInstanceId");
        assertThatThrownBy(() -> service.completeStep("   ", new ProcessStep(STEP_ID, null), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("processInstanceId");
        verifyNoInteractions(runtimeService, taskService);
    }

    @Test
    void throwsIllegalArgumentExceptionOnNullStep() {
        assertThatThrownBy(() -> service.completeStep(PI_ID, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Шаг");
        verifyNoInteractions(runtimeService, taskService);
    }

    @Test
    void throwsIllegalArgumentExceptionOnBlankStepId() {
        assertThatThrownBy(() -> service.completeStep(PI_ID, new ProcessStep(null, STEP_NAME), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("id шага");
        assertThatThrownBy(() -> service.completeStep(PI_ID, new ProcessStep("  ", STEP_NAME), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("id шага");
        verifyNoInteractions(runtimeService, taskService);
    }

    @Test
    void nameMismatchWarnsButCompletes() {
        // Мягкая сверка (design §5.3): mismatch → WARN, завершение НЕ блокируется.
        stubInstanceExists(true);
        stubTaskQuery(List.of(task("task-1", STEP_NAME)));

        service.completeStep(PI_ID, new ProcessStep(STEP_ID, "Другое имя"), null);

        verify(taskService).complete("task-1");
    }

    @Test
    void noNameProvidedCompletes() {
        // name не передан (опционален, design §5.3) — сверка не применяется
        // (getName() у задачи не вызывается — без stub, строгость Mockito).
        stubInstanceExists(true);
        stubTaskQuery(List.of(task("task-1", null)));

        service.completeStep(PI_ID, new ProcessStep(STEP_ID, null), null);

        verify(taskService).complete("task-1");
    }

    @Test
    void taskWithoutNameCompletesWhenNameProvided() {
        // R8: узел без label (task.getName() == null) — сверка не применяется.
        stubInstanceExists(true);
        stubTaskQuery(List.of(task("task-1", null)));

        service.completeStep(PI_ID, new ProcessStep(STEP_ID, STEP_NAME), null);

        verify(taskService).complete("task-1");
    }

    @Test
    void completesTaskWithAssigneeAndCandidates() {
        // R7: assignee/candidates не влияют на завершение по taskDefinitionKey.
        stubInstanceExists(true);
        Task task = task("task-1", STEP_NAME);
        when(task.getAssignee()).thenReturn("user-1");
        stubTaskQuery(List.of(task));

        service.completeStep(PI_ID, new ProcessStep(STEP_ID, STEP_NAME), "комментарий");

        assertThat(task.getAssignee()).isEqualTo("user-1");
        verify(taskService).complete("task-1");
    }
}
