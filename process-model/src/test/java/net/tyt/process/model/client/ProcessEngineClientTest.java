package net.tyt.process.model.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import net.tyt.process.common.engine.EngineOutcome;
import net.tyt.process.model.TaskProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Unit-тесты {@link ProcessEngineClient} (TASK-013, T-03, ADR-001):
 * маппинг исходов REST-вызова {@code POST /api/v1/processes/{pi}/steps/complete}
 * и форма тела {@code {"step":{"id","name"}}}. Фейковый движок — JDK
 * {@link HttpServer} (0 новых зависимостей, NFR-02).
 */
class ProcessEngineClientTest {

    private static final String PI = "pi-123";
    private static final String STEP_ID = "stepA";
    private static final String STEP_NAME = "Шаг А";

    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    private HttpServer server;
    private ProcessEngineClient client;

    private final List<String> receivedBodies = new ArrayList<>();
    private final List<String> receivedPaths = new ArrayList<>();
    private final List<String> receivedMethods = new ArrayList<>();

    /** Ответ фейкового движка: код + тело. */
    private volatile int nextStatusCode = 204;
    private volatile String nextBody = "";

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            receivedPaths.add(exchange.getRequestURI().getPath());
            receivedMethods.add(exchange.getRequestMethod());
            byte[] body = exchange.getRequestBody().readAllBytes();
            receivedBodies.add(new String(body, StandardCharsets.UTF_8));
            byte[] resp = nextBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(nextStatusCode,
                    nextStatusCode == 204 ? -1 : resp.length);
            if (nextStatusCode != 204) {
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(resp);
                }
            }
            exchange.close();
        });
        server.start();
        TaskProperties properties = new TaskProperties();
        properties.getEngine().setBaseUrl(
                "http://127.0.0.1:" + server.getAddress().getPort());
        client = new ProcessEngineClient(properties, objectMapper);
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void okWhenEngineReturns204() {
        EngineOutcome outcome = client.completeStep(PI, STEP_ID, STEP_NAME);

        assertThat(outcome.kind()).isEqualTo(EngineOutcome.Kind.OK);
        // путь и метод — контракт TASK-012
        assertThat(receivedPaths).containsExactly(
                "/api/v1/processes/" + PI + "/steps/complete");
        assertThat(receivedMethods).containsExactly("POST");
    }

    @Test
    void sendsStepBodyExactlyAsEngineContract() throws IOException {
        client.completeStep(PI, STEP_ID, STEP_NAME);

        // тело — ровно {"step":{"id","name"}} (ADR-001; comment не передаётся)
        JsonNode body = objectMapper.readTree(receivedBodies.get(0));
        assertThat(body.get("step").get("id").asText()).isEqualTo(STEP_ID);
        assertThat(body.get("step").get("name").asText()).isEqualTo(STEP_NAME);
        assertThat(body.get("comment")).isNull();
    }

    @Test
    void sendsNullNameWhenStepNameAbsent() throws IOException {
        client.completeStep(PI, STEP_ID, null);

        JsonNode body = objectMapper.readTree(receivedBodies.get(0));
        assertThat(body.get("step").get("id").asText()).isEqualTo(STEP_ID);
        // null-имя сериализуется как JSON null (движок — мягкая сверка, TASK-012)
        assertThat(body.get("step").get("name").isNull()).isTrue();
    }

    @Test
    void instanceNotFoundWhenEngine404WithInstanceMessage() {
        nextStatusCode = 404;
        nextBody = "{\"timestamp\":\"2026-12-01T10:00:00Z\",\"status\":404,"
                + "\"error\":\"Not Found\",\"message\":\"Активный инстанс процесса "
                + "не найден: " + PI + "\"}";

        EngineOutcome outcome = client.completeStep(PI, STEP_ID, STEP_NAME);

        assertThat(outcome.kind()).isEqualTo(EngineOutcome.Kind.INSTANCE_NOT_FOUND);
        assertThat(outcome.httpStatus()).isEqualTo(404);
    }

    @Test
    void stepNotFoundWhenEngine404WithStepMessage() {
        nextStatusCode = 404;
        nextBody = "{\"timestamp\":\"2026-12-01T10:00:00Z\",\"status\":404,"
                + "\"error\":\"Not Found\",\"message\":\"Активный шаг с id «"
                + STEP_ID + "» не найден в инстансе " + PI + "\"}";

        EngineOutcome outcome = client.completeStep(PI, STEP_ID, STEP_NAME);

        assertThat(outcome.kind()).isEqualTo(EngineOutcome.Kind.STEP_NOT_FOUND);
    }

    @Test
    void stepNotFoundForUnrecognized404() {
        // R10: нераспознанный 404 → STEP_NOT_FOUND (безопасное поведение)
        nextStatusCode = 404;
        nextBody = "{\"message\":\"Что-то другое не найдено\"}";

        EngineOutcome outcome = client.completeStep(PI, STEP_ID, STEP_NAME);

        assertThat(outcome.kind()).isEqualTo(EngineOutcome.Kind.STEP_NOT_FOUND);
    }

    @Test
    void stepNotFoundForUnparseable404Body() {
        // R10: тело 404 не распарсится → STEP_NOT_FOUND
        nextStatusCode = 404;
        nextBody = "not-json";

        EngineOutcome outcome = client.completeStep(PI, STEP_ID, STEP_NAME);

        assertThat(outcome.kind()).isEqualTo(EngineOutcome.Kind.STEP_NOT_FOUND);
    }

    @Test
    void engineErrorForOther4xx5xx() {
        nextStatusCode = 500;
        nextBody = "{\"message\":\"Внутренняя ошибка сервера\"}";

        EngineOutcome outcome = client.completeStep(PI, STEP_ID, STEP_NAME);

        assertThat(outcome.kind()).isEqualTo(EngineOutcome.Kind.ENGINE_ERROR);
        assertThat(outcome.httpStatus()).isEqualTo(500);
    }

    @Test
    void engineErrorFor400() {
        nextStatusCode = 400;
        nextBody = "{\"message\":\"Ошибка валидации запроса\"}";

        EngineOutcome outcome = client.completeStep(PI, STEP_ID, STEP_NAME);

        assertThat(outcome.kind()).isEqualTo(EngineOutcome.Kind.ENGINE_ERROR);
        assertThat(outcome.httpStatus()).isEqualTo(400);
    }

    @Test
    void unavailableWhenEngineNotReachable() throws IOException {
        // порт без слушателя → connection refused → UNAVAILABLE (→ 503)
        int deadPort = freePort();
        TaskProperties properties = new TaskProperties();
        properties.getEngine().setBaseUrl("http://127.0.0.1:" + deadPort);
        ProcessEngineClient deadClient = new ProcessEngineClient(properties, objectMapper);

        EngineOutcome outcome = deadClient.completeStep(PI, STEP_ID, STEP_NAME);

        assertThat(outcome.kind()).isEqualTo(EngineOutcome.Kind.UNAVAILABLE);
    }

    /** Свободный порт: слушатель сразу закрывается → соединение отклоняется. */
    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            socket.setReuseAddress(true);
            return socket.getLocalPort();
        }
    }
}
