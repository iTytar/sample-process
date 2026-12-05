package net.tyt.process.engine.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import net.tyt.process.engine.dto.ProcessDefinition;
import net.tyt.process.engine.dto.StartProcessResponse;
import net.tyt.process.engine.exception.GlobalExceptionHandler;
import net.tyt.process.engine.exception.InvalidBpmnException;
import net.tyt.process.engine.exception.ProcessNotFoundException;
import net.tyt.process.engine.service.ProcessService;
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

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .standaloneSetup(new ProcessController(processService))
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
}
