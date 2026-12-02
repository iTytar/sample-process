package net.tyt.process.engine.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import net.tyt.process.engine.dto.StartProcessResponse;
import net.tyt.process.engine.exception.GlobalExceptionHandler;
import net.tyt.process.engine.exception.ProcessNotFoundException;
import net.tyt.process.engine.service.ProcessService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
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
        when(processService.startProcess("sampleProcess")).thenReturn(PI_ID);

        mockMvc.perform(post("/api/v1/processes/sampleProcess/start"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.processInstanceId").value(PI_ID));
    }

    @Test
    void invalidProcessKeyReturns400() throws Exception {
        // processKey валидируется в сервисе (пустой/blank → IllegalArgumentException → 400)
        when(processService.startProcess("bad")).thenThrow(
                new IllegalArgumentException("processKey не может быть пустым"));

        mockMvc.perform(post("/api/v1/processes/bad/start"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("processKey не может быть пустым"));
    }

    @Test
    void unknownProcessReturns404() throws Exception {
        when(processService.startProcess("nonexistent"))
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
}
