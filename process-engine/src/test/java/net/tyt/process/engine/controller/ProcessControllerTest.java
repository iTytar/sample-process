package net.tyt.process.engine.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import net.tyt.process.engine.dto.ProcessBpmnDto;
import net.tyt.process.engine.dto.ProcessDefinition;
import net.tyt.process.engine.dto.ProcessStep;
import net.tyt.process.engine.dto.StartProcessResponse;
import net.tyt.process.engine.exception.ActiveStepNotFoundException;
import net.tyt.process.engine.exception.GlobalExceptionHandler;
import net.tyt.process.engine.exception.InvalidBpmnException;
import net.tyt.process.engine.exception.ProcessInstanceNotFoundException;
import net.tyt.process.engine.exception.ProcessNotFoundException;
import net.tyt.process.engine.service.ProcessService;
import net.tyt.process.engine.service.StepCompletionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Unit-тесты {@link ProcessController} (design.md §12.1, AC-06 часть, DEC-011).
 * MockMvc + mock {@link ProcessService} + {@link GlobalExceptionHandler}:
 * 202 + processInstanceId; пустой/невалидный процесс → 400; не найден → 404.
 */
@ExtendWith(MockitoExtension.class)
class ProcessControllerTest {

    private static final String PI_ID = "01a2b3c4-d5e6-4f78-9a1b-cdef01234567";

    @Mock
    private ProcessService processService;

    @Mock
    private StepCompletionService stepCompletionService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .standaloneSetup(new ProcessController(processService, stepCompletionService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void startReturns202AcceptedWithProcessInstanceId() throws Exception {
        when(processService.startProcess("sampleProcess", null)).thenReturn(PI_ID);

        mockMvc.perform(post("/api/v1/processes/sampleProcess/start"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.processInstanceId").value(PI_ID));
    }

    @Test
    void startWithTaskIdBodyPassesTaskIdToService() throws Exception {
        // TASK-008/ADR-001: опц. тело {taskId} → в сервис передаётся taskId (businessKey+переменная).
        UUID taskId = UUID.randomUUID();
        when(processService.startProcess("sampleProcess", taskId)).thenReturn(PI_ID);

        mockMvc.perform(post("/api/v1/processes/sampleProcess/start")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"taskId\":\"" + taskId + "\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.processInstanceId").value(PI_ID));
    }

    @Test
    void startWithInvalidTaskIdBodyReturns400() throws Exception {
        // TASK-008/ADR-001: невалидный taskId (не UUID) → 400 (ошибка десериализации типа).
        mockMvc.perform(post("/api/v1/processes/sampleProcess/start")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"taskId\":\"not-a-uuid\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Некорректное тело запроса"));
    }

    @Test
    void invalidProcessKeyReturns400() throws Exception {
        // processKey валидируется в сервисе (пустой/blank → IllegalArgumentException → 400)
        when(processService.startProcess("bad", null)).thenThrow(
                new IllegalArgumentException("processKey не может быть пустым"));

        mockMvc.perform(post("/api/v1/processes/bad/start"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("processKey не может быть пустым"));
    }

    @Test
    void unknownProcessReturns404() throws Exception {
        when(processService.startProcess("nonexistent", null))
                .thenThrow(new ProcessNotFoundException("nonexistent"));

        mockMvc.perform(post("/api/v1/processes/nonexistent/start"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value("Процесс не найден: nonexistent"));
    }

    @Test
    void responseBodyIsStartProcessResponseRecord() {
        StartProcessResponse response = new StartProcessResponse(PI_ID);
        assertThat(response.processInstanceId()).isEqualTo(PI_ID);
    }

    // ---- GET /api/v1/processes (ADR-001) ----

    @Test
    void listProcessesReturns200WithArray() throws Exception {
        when(processService.listProcesses()).thenReturn(List.of(
                new ProcessDefinition("sampleProcess", "Sample process (task event audit)", 1,
                        Instant.parse("2026-12-03T10:00:00.123Z"), "deploy-1", "sample-process.bpmn")));

        mockMvc.perform(get("/api/v1/processes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].processKey").value("sampleProcess"))
                .andExpect(jsonPath("$[0].version").value(1))
                .andExpect(jsonPath("$[0].deploymentTime").value("2026-12-03T10:00:00.123Z"))
                .andExpect(jsonPath("$[0].deploymentId").value("deploy-1"))
                .andExpect(jsonPath("$[0].resourceName").value("sample-process.bpmn"));
    }

    // ---- POST /api/v1/processes (ADR-002) ----

    @Test
    void deployProcessReturns201WithDefinition() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "sample-process.bpmn",
                "application/octet-stream", "<definitions/>".getBytes());
        when(processService.deployProcess(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq("Мой процесс")))
                .thenReturn(new ProcessDefinition("sampleProcess", "Sample process (task event audit)",
                        1, Instant.parse("2026-12-03T10:00:00.123Z"), "deploy-1", "sample-process.bpmn"));

        mockMvc.perform(multipart("/api/v1/processes").file(file).param("name", "Мой процесс"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.processKey").value("sampleProcess"))
                .andExpect(jsonPath("$.version").value(1));
    }

    @Test
    void deployProcessReturns400WhenFilePartMissing() throws Exception {
        mockMvc.perform(multipart("/api/v1/processes").param("name", "x"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Не указан файл BPMN"));
    }

    @Test
    void deployProcessReturns400WhenInvalidBpmn() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "broken.bpmn",
                "application/octet-stream", "<definitions/>".getBytes());
        when(processService.deployProcess(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.isNull()))
                .thenThrow(new InvalidBpmnException("Некорректный BPMN-файл"));

        mockMvc.perform(multipart("/api/v1/processes").file(file))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Некорректный BPMN-файл"));
    }

    @Test
    void deployProcessReturns400WhenNameTooLong() throws Exception {
        String longName = "a".repeat(300);
        MockMultipartFile file = new MockMultipartFile("file", "sample-process.bpmn",
                "application/octet-stream", "<definitions/>".getBytes());
        when(processService.deployProcess(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(longName)))
                .thenThrow(new InvalidBpmnException("Имя процесса не должно превышать 255 символов"));

        mockMvc.perform(multipart("/api/v1/processes").file(file).param("name", longName))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    // ---- GET /api/v1/processes/{processKey}/bpmn (ADR-002, TASK-009) ----

    @Test
    void getProcessBpmnReturns200WithDto() throws Exception {
        when(processService.getProcessBpmn("sampleProcess")).thenReturn(
                new ProcessBpmnDto("sampleProcess", 3, "deploy-9",
                        "sample-process.bpmn", "<xml/>"));

        mockMvc.perform(get("/api/v1/processes/sampleProcess/bpmn"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.processKey").value("sampleProcess"))
                .andExpect(jsonPath("$.version").value(3))
                .andExpect(jsonPath("$.deploymentId").value("deploy-9"))
                .andExpect(jsonPath("$.resourceName").value("sample-process.bpmn"))
                .andExpect(jsonPath("$.bpmnXml").value("<xml/>"));
    }

    @Test
    void getProcessBpmnReturns404WhenNotFound() throws Exception {
        when(processService.getProcessBpmn("nonexistent"))
                .thenThrow(new ProcessNotFoundException("nonexistent"));

        mockMvc.perform(get("/api/v1/processes/nonexistent/bpmn"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Процесс не найден: nonexistent"));
    }

    @Test
    void getProcessBpmnReturns400WhenBlankKey() throws Exception {
        when(processService.getProcessBpmn("bad"))
                .thenThrow(new IllegalArgumentException("processKey не может быть пустым"));

        mockMvc.perform(get("/api/v1/processes/bad/bpmn"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("processKey не может быть пустым"));
    }

    // ---- DELETE /api/v1/processes/{processKey} (ADR-003, TASK-009) ----

    @Test
    void deleteProcessReturns204NoContent() throws Exception {
        mockMvc.perform(delete("/api/v1/processes/sampleProcess"))
                .andExpect(status().isNoContent());
    }

    @Test
    void deleteProcessReturns404WhenNotFound() throws Exception {
        doThrow(new ProcessNotFoundException("nonexistent"))
                .when(processService).deleteProcess("nonexistent");

        mockMvc.perform(delete("/api/v1/processes/nonexistent"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Процесс не найден: nonexistent"));
    }

    @Test
    void deleteProcessReturns400WhenBlankKey() throws Exception {
        doThrow(new IllegalArgumentException("processKey не может быть пустым"))
                .when(processService).deleteProcess("bad");

        mockMvc.perform(delete("/api/v1/processes/bad"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("processKey не может быть пустым"));
    }

    // ---- POST /api/v1/processes/{pi}/steps/complete (TASK-012, ADR-004 рев. 2) ----

    @Test
    void completeStepReturns204NoContent() throws Exception {
        // Таблица §5.1: успех → 204 No Content, тело пустое; сервис — (pi, step, comment).
        mockMvc.perform(post("/api/v1/processes/pi-1/steps/complete")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"step\":{\"id\":\"stepA\",\"name\":\"Шаг А\"},\"comment\":\"коммент\"}"))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
        verify(stepCompletionService).completeStep("pi-1",
                new ProcessStep("stepA", "Шаг А"), "коммент");
    }

    @Test
    void completeStepReturns204WhenNameAbsentAndUnknownFieldsIgnored() throws Exception {
        // name опционален (§5.3); неизвестные поля JSON игнорируются (Jackson 3).
        mockMvc.perform(post("/api/v1/processes/pi-1/steps/complete")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"step\":{\"id\":\"stepA\"},\"unknown\":true}"))
                .andExpect(status().isNoContent());
        verify(stepCompletionService).completeStep("pi-1", new ProcessStep("stepA", null), null);
    }

    @Test
    void completeStepReturns400WhenStepMissing() throws Exception {
        // §5.1: step отсутствует/null → 400 (ApiError.fields).
        mockMvc.perform(post("/api/v1/processes/pi-1/steps/complete")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Ошибка валидации запроса"))
                .andExpect(jsonPath("$.fields[0].field").value("step"));
    }

    @Test
    void completeStepReturns400WhenStepIdBlank() throws Exception {
        // §5.1: step.id отсутствует/blank → 400 (ApiError.fields, каскад @Valid).
        mockMvc.perform(post("/api/v1/processes/pi-1/steps/complete")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"step\":{\"name\":\"Шаг А\"}}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fields[0].field").value("step.id"));
    }

    @Test
    void completeStepReturns400WhenBodyNotJson() throws Exception {
        // §5.1: тело не JSON → 400 «Некорректное тело запроса» (существующий обработчик).
        mockMvc.perform(post("/api/v1/processes/pi-1/steps/complete")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("это не JSON"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Некорректное тело запроса"));
    }

    @Test
    void completeStepReturns404WhenProcessInstanceNotFound() throws Exception {
        // §5.1: активного инстанса нет → 404 (ProcessInstanceNotFoundException).
        doThrow(new ProcessInstanceNotFoundException("pi-1"))
                .when(stepCompletionService).completeStep("pi-1", new ProcessStep("stepA", null), null);

        mockMvc.perform(post("/api/v1/processes/pi-1/steps/complete")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"step\":{\"id\":\"stepA\"}}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Активный инстанс процесса не найден: pi-1"));
    }

    @Test
    void completeStepReturns404WhenActiveStepNotFound() throws Exception {
        // §5.1: инстанс активен, но активного шага с id нет → 404
        // (ActiveStepNotFoundException, «…id …»).
        doThrow(new ActiveStepNotFoundException("pi-1", "stepA"))
                .when(stepCompletionService).completeStep("pi-1", new ProcessStep("stepA", null), null);

        mockMvc.perform(post("/api/v1/processes/pi-1/steps/complete")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"step\":{\"id\":\"stepA\"}}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message")
                        .value("Активный шаг с id «stepA» не найден в инстансе pi-1"));
    }
}
