package net.tyt.process.engine.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

import org.camunda.bpm.engine.TaskService;
import org.camunda.bpm.engine.task.Task;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;

import tools.jackson.databind.ObjectMapper;

/**
 * Интеграционный тест <b>AC-04 (TASK-012)</b>: во время ожидания шаг
 * <b>активен</b> — виден как user-задача в движке ({@code TaskService}, а через
 * неё — в разделе «Задачи»/API состояния): и для нормализованного
 * {@code serviceTask} ({@code normStep}), и для родного {@code userTask}
 * ({@code nativeStep}): у ожидающей задачи {@code taskDefinitionKey == id шага},
 * {@code name == имя шага}.
 *
 * <p>Схема деплоится <b>только через REST</b> (нормализация применяется —
 * конвенция T-07). {@code @EmbeddedKafka} не требуется: видимость ожидающего
 * шага от брокера не зависит.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class WaitingStepVisibilityIT {

    private static final String BOUNDARY = "----opencode-tester-boundary";
    private static final String CRLF = "\r\n";

    private static final String PROCESS_KEY = "itWaitingStepProcess";
    private static final String NORM_STEP_ID = "normStep";
    private static final String NORM_STEP_NAME = "Normalized step";
    private static final String NATIVE_STEP_ID = "nativeStep";
    private static final String NATIVE_STEP_NAME = "Native step";

    @LocalServerPort
    private int port;

    @Autowired
    private TaskService taskService;

    @Autowired
    private ObjectMapper objectMapper;

    private HttpClient httpClient;

    @BeforeEach
    void setUp() {
        httpClient = HttpClient.newHttpClient();
    }

    /**
     * AC-04: в ожидании шаг активен — и нормализованный serviceTask
     * ({@code normStep}), и родной userTask ({@code nativeStep}):
     * {@code taskService.createTaskQuery().processInstanceId(pi)} возвращает
     * задачу с {@code getTaskDefinitionKey() == id шага} и
     * {@code getName() == имя шага}.
     */
    @Test
    void waitingStepsAreVisibleAsActiveTasks() throws Exception {
        String pi = deployAndStart();

        // 1) Нормализованный serviceTask (normStep): ожидает как активная user-задача
        Task normalizedWaiting = taskService.createTaskQuery()
                .processInstanceId(pi).singleResult();
        assertThat(normalizedWaiting)
                .as("нормализованный serviceTask в ожидании должен быть виден как активная задача")
                .isNotNull();
        assertThat(normalizedWaiting.getTaskDefinitionKey())
                .as("taskDefinitionKey нормализованного шага == id узла")
                .isEqualTo(NORM_STEP_ID);
        assertThat(normalizedWaiting.getName())
                .as("имя нормализованного шага == имя узла")
                .isEqualTo(NORM_STEP_NAME);

        // Завершаем нормализованный шаг стандартным механизмом (REST «закончить шаг»)
        HttpResponse<String> completeNorm = post(
                "/api/v1/processes/" + pi + "/steps/complete",
                "{\"step\":{\"id\":\"" + NORM_STEP_ID + "\",\"name\":\"" + NORM_STEP_NAME + "\"}}");
        assertThat(completeNorm.statusCode()).isEqualTo(HttpStatus.NO_CONTENT.value());

        // 2) Родной userTask (nativeStep): тоже виден как активная задача
        Task nativeWaiting = taskService.createTaskQuery()
                .processInstanceId(pi).singleResult();
        assertThat(nativeWaiting)
                .as("родной userTask в ожидании должен быть виден как активная задача")
                .isNotNull();
        assertThat(nativeWaiting.getTaskDefinitionKey())
                .as("taskDefinitionKey родного userTask == id узла")
                .isEqualTo(NATIVE_STEP_ID);
        assertThat(nativeWaiting.getName())
                .as("имя родного userTask == имя узла")
                .isEqualTo(NATIVE_STEP_NAME);

        // Уборка: завершаем последний шаг (процесс дойдёт до end)
        taskService.complete(nativeWaiting.getId());
        assertThat(taskService.createTaskQuery().processInstanceId(pi).count())
                .as("после завершения обоих шагов активных задач нет")
                .isZero();
    }

    // ---------- хелперы ----------

    private String deployAndStart() throws Exception {
        byte[] bytes;
        try (InputStream in = new ClassPathResource("it/waiting-step-process.bpmn").getInputStream()) {
            bytes = in.readAllBytes();
        }
        HttpResponse<String> deploy = postMultipart("/api/v1/processes",
                "waiting-step-process.bpmn", bytes, null);
        assertThat(deploy.statusCode()).isEqualTo(HttpStatus.CREATED.value());

        HttpResponse<String> start = post("/api/v1/processes/" + PROCESS_KEY + "/start");
        assertThat(start.statusCode()).isEqualTo(HttpStatus.ACCEPTED.value());
        String pi = objectMapper.readTree(start.body()).get("processInstanceId").asText();
        assertThat(pi).isNotBlank();
        return pi;
    }

    private HttpResponse<String> post(String path) throws Exception {
        return httpClient.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .POST(HttpRequest.BodyPublishers.noBody())
                .header("Accept", "application/json")
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, String body) throws Exception {
        return httpClient.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> postMultipart(String path, String filename,
                                               byte[] fileBytes, String name) throws Exception {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        if (fileBytes != null) {
            body.write(("--" + BOUNDARY + CRLF).getBytes(StandardCharsets.UTF_8));
            body.write(("Content-Disposition: form-data; name=\"file\"; filename=\""
                    + filename + "\"" + CRLF).getBytes(StandardCharsets.UTF_8));
            body.write(("Content-Type: application/octet-stream" + CRLF + CRLF)
                    .getBytes(StandardCharsets.UTF_8));
            body.write(fileBytes);
            body.write((CRLF).getBytes(StandardCharsets.UTF_8));
        }
        if (name != null) {
            body.write(("--" + BOUNDARY + CRLF).getBytes(StandardCharsets.UTF_8));
            body.write(("Content-Disposition: form-data; name=\"name\"" + CRLF + CRLF)
                    .getBytes(StandardCharsets.UTF_8));
            body.write(name.getBytes(StandardCharsets.UTF_8));
            body.write((CRLF).getBytes(StandardCharsets.UTF_8));
        }
        body.write(("--" + BOUNDARY + "--" + CRLF).getBytes(StandardCharsets.UTF_8));

        return httpClient.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .header("Content-Type", "multipart/form-data; boundary=" + BOUNDARY)
                .header("Accept", "application/json")
                .build(), HttpResponse.BodyHandlers.ofString());
    }
}
