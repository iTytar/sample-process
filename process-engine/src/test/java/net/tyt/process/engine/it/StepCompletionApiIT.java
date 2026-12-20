package net.tyt.process.engine.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

import org.camunda.bpm.engine.RuntimeService;
import org.camunda.bpm.engine.TaskService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Интеграционный тест <b>AC-07 (TASK-012)</b>: REST-эндпоинт «закончить шаг»
 * {@code POST /api/v1/processes/{processInstanceId}/steps/complete} (контракт
 * §5.1 design рев. 2, ADR-004):
 *
 * <ul>
 *   <li>тело {@code {"step":{"id","name"}}} → <b>204</b> + шаг завершён (инстанс
 *       продолжается/завершается — та же обработка, что топик {@code
 *       step-completions}: единый {@code StepCompletionService});</li>
 *   <li>неизвестный {@code processInstanceId} → <b>404</b>
 *       («Активный инстанс процесса не найден: {id}»);</li>
 *   <li>инстанс активен, но активного шага с {@code step.id} нет → <b>404</b>
 *       («Активный шаг с id «{id}» не найден в инстансе {pi}»);</li>
 *   <li>{@code step} отсутствует → <b>400</b> (Bean Validation, {@code fields});</li>
 *   <li>{@code step.id} blank → <b>400</b> (Bean Validation, {@code fields});</li>
 *   <li>невалидное JSON-тело → <b>400</b> («Некорректное тело запроса»).</li>
 * </ul>
 *
 * <p>Схема деплоится <b>только через REST</b> (нормализация применяется —
 * конвенция T-07). {@code @EmbeddedKafka} не требуется: REST-контракт от
 * брокера не зависит. Через gateway — ручной сценарий (Docker-стенд, маршрут
 * без изменений — design §4.4).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class StepCompletionApiIT {

    private static final String BOUNDARY = "----opencode-tester-boundary";
    private static final String CRLF = "\r\n";

    private static final String PROCESS_KEY = "itStepCompletionApiProcess";
    private static final String STEP_ID = "apiStep";
    private static final String STEP_NAME = "API step";

    @LocalServerPort
    private int port;

    @Autowired
    private TaskService taskService;

    @Autowired
    private RuntimeService runtimeService;

    @Autowired
    private ObjectMapper objectMapper;

    private HttpClient httpClient;

    @BeforeEach
    void setUp() {
        httpClient = HttpClient.newHttpClient();
    }

    /**
     * AC-07: валидное тело {@code {"step":{"id","name"}}} → 204; шаг завершён —
     * активных задач/инстансов нет (процесс доходит до end), как и по топiku.
     */
    @Test
    void completeStepWithValidBodyReturns204AndCompletesStep() throws Exception {
        String pi = deployAndStart();

        HttpResponse<String> response = post("/api/v1/processes/" + pi + "/steps/complete",
                "{\"step\":{\"id\":\"" + STEP_ID + "\",\"name\":\"" + STEP_NAME + "\"}}");
        assertThat(response.statusCode()).isEqualTo(HttpStatus.NO_CONTENT.value());
        assertThat(response.body())
                .as("204 No Content — тело отсутствует")
                .isEmpty();

        assertThat(taskService.createTaskQuery().processInstanceId(pi).count())
                .as("активная задача должна быть завершена")
                .isZero();
        assertThat(runtimeService.createProcessInstanceQuery()
                        .processInstanceId(pi).count())
                .as("процесс должен дойти до end (единственный шаг)")
                .isZero();
    }

    /**
     * AC-07: неизвестный {@code processInstanceId} → 404 + понятное сообщение
     * (ApiError, без стектрейсов).
     */
    @Test
    void completeStepUnknownProcessInstanceReturns404() throws Exception {
        deployAndStart();

        HttpResponse<String> response = post(
                "/api/v1/processes/nonexistent-pi-123/steps/complete",
                "{\"step\":{\"id\":\"" + STEP_ID + "\",\"name\":\"" + STEP_NAME + "\"}}");
        assertThat(response.statusCode()).isEqualTo(HttpStatus.NOT_FOUND.value());
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.get("status").asInt()).isEqualTo(404);
        assertThat(body.get("message").asText())
                .isEqualTo("Активный инстанс процесса не найден: nonexistent-pi-123");
    }

    /**
     * AC-07: инстанс активен, но активного ожидающего шага с {@code step.id}
     * нет → 404 + понятное сообщение; шаг при этом не завершён.
     */
    @Test
    void completeStepWithAbsentStepIdReturns404() throws Exception {
        String pi = deployAndStart();

        HttpResponse<String> response = post("/api/v1/processes/" + pi + "/steps/complete",
                "{\"step\":{\"id\":\"ghostStepId\",\"name\":\"Ghost\"}}");
        assertThat(response.statusCode()).isEqualTo(HttpStatus.NOT_FOUND.value());
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.get("status").asInt()).isEqualTo(404);
        assertThat(body.get("message").asText())
                .isEqualTo("Активный шаг с id «ghostStepId» не найден в инстансе " + pi);

        assertThat(taskService.createTaskQuery().processInstanceId(pi).count())
                .as("шаг не должен быть завершён (шаг с таким id нет)")
                .isEqualTo(1);
    }

    /**
     * AC-07: {@code step} отсутствует в теле → 400 (Bean Validation) +
     * {@code fields} с полем {@code step}.
     */
    @Test
    void completeStepWithoutStepReturns400() throws Exception {
        String pi = deployAndStart();

        HttpResponse<String> response = post("/api/v1/processes/" + pi + "/steps/complete",
                "{\"comment\":\"без шага\"}");
        assertThat(response.statusCode()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.get("status").asInt()).isEqualTo(400);
        JsonNode fields = body.get("fields");
        assertThat(fields).as("400 валидации должен нести fields").isNotNull();
        assertThat(fields.isArray()).isTrue();
        assertThat(fields.get(0).get("field").asText()).isEqualTo("step");
    }

    /**
     * AC-07: {@code step.id} blank → 400 (Bean Validation) + {@code fields} с
     * полем {@code step.id}.
     */
    @Test
    void completeStepWithBlankStepIdReturns400() throws Exception {
        String pi = deployAndStart();

        HttpResponse<String> response = post("/api/v1/processes/" + pi + "/steps/complete",
                "{\"step\":{\"id\":\"   \"}}");
        assertThat(response.statusCode()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.get("status").asInt()).isEqualTo(400);
        JsonNode fields = body.get("fields");
        assertThat(fields).as("400 валидации должен нести fields").isNotNull();
        assertThat(fields.isArray()).isTrue();
        assertThat(fields.get(0).get("field").asText()).isEqualTo("step.id");
    }

    /**
     * AC-07: невалидное JSON-тело (не JSON) → 400 «Некорректное тело запроса».
     */
    @Test
    void completeStepWithInvalidJsonReturns400() throws Exception {
        String pi = deployAndStart();

        HttpResponse<String> response = post("/api/v1/processes/" + pi + "/steps/complete",
                "this is not json {{{");
        assertThat(response.statusCode()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.get("status").asInt()).isEqualTo(400);
        assertThat(body.get("message").asText()).isEqualTo("Некорректное тело запроса");
    }

    // ---------- хелперы ----------

    /** REST-деплой процесса + старт → {@code processInstanceId} (инстанс на шаге). */
    private String deployAndStart() throws Exception {
        byte[] bytes;
        try (InputStream in = new ClassPathResource("it/step-completion-api-process.bpmn").getInputStream()) {
            bytes = in.readAllBytes();
        }
        HttpResponse<String> deploy = postMultipart("/api/v1/processes",
                "step-completion-api-process.bpmn", bytes, null);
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
