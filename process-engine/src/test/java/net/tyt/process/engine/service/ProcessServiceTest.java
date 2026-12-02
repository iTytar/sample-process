package net.tyt.process.engine.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import net.tyt.process.engine.exception.ProcessNotFoundException;
import org.camunda.bpm.engine.ProcessEngineException;
import org.camunda.bpm.engine.RepositoryService;
import org.camunda.bpm.engine.RuntimeService;
import org.camunda.bpm.engine.repository.ProcessDefinitionQuery;
import org.camunda.bpm.engine.runtime.ProcessInstance;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Unit-тесты {@link ProcessService} (design.md §12.1, AC-06 часть).
 * Без Spring-контекста: mock {@link RuntimeService}, {@link RepositoryService}.
 */
@ExtendWith(MockitoExtension.class)
class ProcessServiceTest {

    private static final String PROCESS_KEY = "sampleProcess";
    private static final String PI_ID = "01a2b3c4-d5e6-4f78-9a1b-cdef01234567";

    @Mock
    private RuntimeService runtimeService;

    @Mock
    private RepositoryService repositoryService;

    private ProcessService processService;

    @BeforeEach
    void setUp() {
        processService = new ProcessService(runtimeService, repositoryService);
    }

    private void stubDeployed(boolean deployed) {
        ProcessDefinitionQuery query = org.mockito.Mockito.mock(ProcessDefinitionQuery.class);
        when(repositoryService.createProcessDefinitionQuery()).thenReturn(query);
        when(query.processDefinitionKey(PROCESS_KEY)).thenReturn(query);
        when(query.count()).thenReturn(deployed ? 1L : 0L);
    }

    @Test
    void startProcessReturnsProcessInstanceIdWhenDeployed() {
        stubDeployed(true);
        ProcessInstance processInstance = org.mockito.Mockito.mock(ProcessInstance.class);
        when(processInstance.getProcessInstanceId()).thenReturn(PI_ID);
        when(runtimeService.startProcessInstanceByKey(PROCESS_KEY)).thenReturn(processInstance);

        String result = processService.startProcess(PROCESS_KEY);

        assertThat(result).isEqualTo(PI_ID);
    }

    @Test
    void startProcessThrowsWhenProcessKeyBlank() {
        assertThatThrownBy(() -> processService.startProcess("   "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("processKey");
        assertThatThrownBy(() -> processService.startProcess(null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void startProcessThrowsProcessNotFoundWhenNotDeployed() {
        stubDeployed(false);
        assertThatThrownBy(() -> processService.startProcess(PROCESS_KEY))
                .isInstanceOf(ProcessNotFoundException.class)
                .hasMessage("Процесс не найден: " + PROCESS_KEY);
    }

    @Test
    void startProcessDoesNotMaskEngineExceptionAsNotFound() {
        // DEF-002 (round-02): определение задеплоено, но движок бросает ошибку
        // (конфигурирование/DI/выполнение) — НЕ маскируем её под 404. ProcessEngineException
        // пробрасывается наружу; GlobalExceptionHandler трактует её как 500 (design.md §7, ADR-005).
        stubDeployed(true);
        when(runtimeService.startProcessInstanceByKey(PROCESS_KEY))
                .thenThrow(new ProcessEngineException("engine failure"));

        assertThatThrownBy(() -> processService.startProcess(PROCESS_KEY))
                .isInstanceOf(ProcessEngineException.class)
                .hasMessage("engine failure");
    }
}
