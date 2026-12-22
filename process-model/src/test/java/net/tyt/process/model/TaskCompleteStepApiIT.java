package net.tyt.process.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import net.tyt.process.model.domain.Urgency;
import net.tyt.process.common.event.CloudEvent;
import net.tyt.process.common.event.TaskEventPayload;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.env.Environment;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * TASK-013 (FR-02/FR-05, ADR-001/ADR-003/ADR-005, DEC-005): эндпоинт
 * {@code POST /api/v1/tasks/{id}/complete-step} — «завершить текущий шаг
 * процесса задачи». Модель сама знает {@code processInstanceId} и целевой
 * шаг (UI id шага не знает, DEC-002) и отправляет движку контракт TASK-012
 * {@code POST /api/v1/processes/{pi}/steps/complete} с телом ровно
 * {@code {"step":{"id","name"}}}.
 *
 * <p><b>Фейковый движок</b> — JDK {@link HttpServer} на 127.0.0.1
 * (0 новых зависимостей, NFR-02, конвенция unit-тестов
 * {@code ProcessEngineClientTest}); подменяется property
 * {@code process-model.engine.base-url}. Движок фиксирует метод/путь/тело
 * каждого вызова и режим ответа (204 / 404-«нет инстанса» / 404-«нет шага»
 * / 500 / недоступен).
 *
 * <p>Активные шаги модели приходят реальным путём — события
 * {@code task-events} через {@code @EmbeddedKafka} (state-машина ADR-006 +
 * трекер ADR-002 в одной транзакции), как в {@link ProcessStepStateIT}.
 *
 * <p>Кейсы (tasks.md T-07):
 * <ul>
 *   <li>200 + <b>точное тело</b> у фейка {@code {"step":{"id","name"}}}
 *       (цель — текущий шаг, путь контракта TASK-012);</li>
 *   <li>две ветки → цель — <b>первый по startedAt</b> (ADR-005);</li>
 *   <li>404 (нет задачи); 400 (не-UUID в пути);</li>
 *   <li>409 × 3: нет процесса ({@code TaskNotInProcess}); нет активного
 *       шага ({@code TaskHasNoActiveStep}); <b>повторный клик после
 *       self-healing — без повторного вызова движка</b>;</li>
 *   <li>404-«нет инстанса»/«нет шага» → self-healing трекера + 409;</li>
 *   <li>503 (движок недоступен); 502 (движок 500, код сохранён);</li>
 *   <li><b>новый кейс рев. 2 (DEC-005):</b> после {@code COMPLETED(A)} из
 *       двух веток {@code state = {B, …}} → клик → в теле движка
 *       {@code step.id == "stepB"}.</li>
 * </ul>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EmbeddedKafka(partitions = 1, topics = "task-events")
class TaskCompleteStepApiIT {

    private static final String TOPIC = "task-events";
    private static final Duration AWAIT_TIMEOUT = Duration.ofSeconds(20);
    private static final String STEP_A = "stepA";
    private static final String STEP_B = "stepB";
    private static final String STEP_A_NAME = "Шаг А";
    private static final String STEP_B_NAME = "Шаг Б";

    /** Фейковый движок на локальном порту (поднимается до старта контекста). */
    private static final FakeEngine FAKE_ENGINE = new FakeEngine();

    @TempDir
    static Path itDir;

    @LocalServerPort
    int port;

    @Autowired
    private Environment environment;

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    private HttpClient http;

    @BeforeEach
    void setUp() {
        this.http = HttpClient.newHttpClient();
        FAKE_ENGINE.reset();
    }

    @AfterAll
    static void tearDown() {
        FAKE_ENGINE.stop();
    }

    @DynamicPropertySource
    static void itProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",
                () -> "jdbc:h2:file:" + itDir.resolve("it").resolve("complete-step")
                        + ";DB_CLOSE_DELAY=-1");
        // фейковый движок вместо реального (ADR-001, property из application.yml)
        registry.add("process-model.engine.base-url",
                () -> "http://127.0.0.1:" + FAKE_ENGINE.port());
    }

    // ---------------------------------------------------------------
    // Защита окружения (конвенция TaskApiIT, DEC-007)
    // ---------------------------------------------------------------

    @Test
    void usesOnlyFileH2InTempDir() {
        String url = environment.getProperty("spring.datasource.url");
        assertThat(url).startsWith("jdbc:h2:file:");
        assertThat(url).contains(itDir.toString());
        assertThat(url).doesNotContain("./data/h2/tasks");
        assertThat(url).doesNotContain("mem:");
    }

    // ---------------------------------------------------------------
    // 200: точное тело у движка + ответ Task
    // ---------------------------------------------------------------

    @Test
    @DisplayName("200: движок получает ТОЧНО {\"step\":{\"id\":\"stepA\",\"name\":\"Шаг А\"}} (POST /processes/{pi}/steps/complete), ответ — Task")
    void completeStepSendsCurrentStepToEngineAndReturnsTask() throws Exception {
        UUID taskId = createTask("Клик (точный контракт)", Urgency.MEDIUM);
        String pi = UUID.randomUUID().toString();

        publishNodeEvent("cs-1", pi, taskId, "STARTED", STEP_A, STEP_A_NAME);
        awaitState(taskId, STEP_A, STEP_A_NAME);

        HttpExchange response = exchange("POST",
                base() + "/api/v1/tasks/" + taskId + "/complete-step", null);
        assertThat(response.status()).isEqualTo(200);

        // ответ — Task (200, ADR-003); pi != null → acknoledged = false
        JsonNode task = response.body();
        assertThat(task.get("id").asText()).isEqualTo(taskId.toString());
        assertThat(task.get("processInstanceId").asText()).isEqualTo(pi);
        assertThat(task.get("acknoledged").asBoolean()).isFalse();

        // ровно один вызов движка; путь/метод — контракт TASK-012;
        // тело — ТОЧНО {"step":{"id","name"}} (comment не передаётся, NFR-04)
        assertThat(FAKE_ENGINE.requests()).hasSize(1);
        FakeEngine.ReceivedRequest call = FAKE_ENGINE.requests().get(0);
        assertThat(call.method()).isEqualTo("POST");
        assertThat(call.path()).isEqualTo(
                "/api/v1/processes/" + pi + "/steps/complete");
        JsonNode body = call.body();
        assertThat(body.size()).as("ровно одно поле — step").isEqualTo(1);
        JsonNode step = body.get("step");
        assertThat(step.size()).as("step = {id, name}, без comment").isEqualTo(2);
        assertThat(step.get("id").asText()).isEqualTo(STEP_A);
        assertThat(step.get("name").asText()).isEqualTo(STEP_A_NAME);
    }

    // ---------------------------------------------------------------
    // ADR-005: выбор цели — первый по startedAt; DEC-005: остаточный шаг
    // ---------------------------------------------------------------

    @Test
    @DisplayName("две ветки: цель клика — первый по startedAt (stepA), а не последний (stepB)")
    void completeStepWithTwoBranchesSendsFirstStartedStep() throws Exception {
        UUID taskId = createTask("Две ветки (первый по startedAt)", Urgency.LOW);
        String pi = UUID.randomUUID().toString();

        publishNodeEvent("cs-2a", pi, taskId, "STARTED", STEP_A, STEP_A_NAME);
        awaitState(taskId, STEP_A, STEP_A_NAME);
        publishNodeEvent("cs-2b", pi, taskId, "STARTED", STEP_B, STEP_B_NAME);
        awaitState(taskId, STEP_B, STEP_B_NAME); // отображаемый шаг — последний STARTED

        HttpExchange response = exchange("POST",
                base() + "/api/v1/tasks/" + taskId + "/complete-step", null);
        assertThat(response.status()).isEqualTo(200);

        // ADR-005: цель — первый активный по startedAt ASC (R11 — зафиксировано)
        JsonNode step = FAKE_ENGINE.requests().get(0).body().get("step");
        assertThat(step.get("id").asText()).isEqualTo(STEP_A);
        assertThat(step.get("name").asText()).isEqualTo(STEP_A_NAME);
    }

    @Test
    @DisplayName("рев. 2 (DEC-005): после COMPLETED(A) из двух веток state = {B, …} → клик шлёт step.id == stepB")
    void completeStepAfterCompletedFirstBranchSendsRemainingStep() throws Exception {
        UUID taskId = createTask("Две ветки (остаточный шаг)", Urgency.LOW);
        String pi = UUID.randomUUID().toString();

        publishNodeEvent("cs-3a", pi, taskId, "STARTED", STEP_A, STEP_A_NAME);
        awaitState(taskId, STEP_A, STEP_A_NAME);
        publishNodeEvent("cs-3b", pi, taskId, "STARTED", STEP_B, STEP_B_NAME);
        awaitState(taskId, STEP_B, STEP_B_NAME);

        publishNodeEvent("cs-3c", pi, taskId, "COMPLETED", STEP_A, STEP_A_NAME);
        // новая семантика DEC-005: состояние = остаточный активный шаг {B, …};
        // имя совпадает с предыдущей записью → ждём по seq (4)
        awaitSeq(taskId, 4L);
        JsonNode state = getState(taskId).get("state");
        assertThat(state.get("id").asText()).isEqualTo(STEP_B);
        assertThat(state.get("name").asText()).isEqualTo(STEP_B_NAME);

        HttpExchange response = exchange("POST",
                base() + "/api/v1/tasks/" + taskId + "/complete-step", null);
        assertThat(response.status()).isEqualTo(200);
        JsonNode step = FAKE_ENGINE.requests().get(0).body().get("step");
        assertThat(step.get("id").asText()).isEqualTo(STEP_B);
        assertThat(step.get("name").asText()).isEqualTo(STEP_B_NAME);
    }

    // ---------------------------------------------------------------
    // 404 / 400
    // ---------------------------------------------------------------

    @Test
    @DisplayName("404: задача с id не найдена (вызов движка не выполняется)")
    void completeStepForUnknownTaskReturns404() throws Exception {
        UUID missing = UUID.randomUUID();

        HttpExchange response = exchange("POST",
                base() + "/api/v1/tasks/" + missing + "/complete-step", null);

        assertThat(response.status()).isEqualTo(404);
        JsonNode error = response.body();
        assertThat(error.get("status").asInt()).isEqualTo(404);
        assertThat(error.get("error").asText()).isEqualTo("Not Found");
        assertThat(error.get("message").asText()).isEqualTo("Задача не найдена: " + missing);
        assertThat(error.has("timestamp")).isTrue();
        assertThat(FAKE_ENGINE.requests()).isEmpty();
    }

    @Test
    @DisplayName("400: некорректный UUID в пути")
    void completeStepWithMalformedUuidReturns400() throws Exception {
        HttpExchange response = exchange("POST",
                base() + "/api/v1/tasks/not-a-uuid/complete-step", null);

        assertThat(response.status()).isEqualTo(400);
        assertThat(response.body().get("message").asText())
                .isEqualTo("Некорректный идентификатор задачи");
        assertThat(FAKE_ENGINE.requests()).isEmpty();
    }

    // ---------------------------------------------------------------
    // 409 × 3 (вкл. повторный клик после self-healing — без вызова движка)
    // ---------------------------------------------------------------

    @Test
    @DisplayName("409: у задачи нет запущенного процесса (TaskNotInProcess, вызов движка не выполняется)")
    void completeStepForTaskWithoutProcessReturns409() throws Exception {
        UUID taskId = createTask("Без процесса", Urgency.LOW);

        HttpExchange response = exchange("POST",
                base() + "/api/v1/tasks/" + taskId + "/complete-step", null);

        assertThat(response.status()).isEqualTo(409);
        JsonNode error = response.body();
        assertThat(error.get("status").asInt()).isEqualTo(409);
        assertThat(error.get("error").asText()).isEqualTo("Conflict");
        assertThat(error.get("message").asText()).isEqualTo("У задачи нет запущенного процесса");
        assertThat(FAKE_ENGINE.requests()).isEmpty();
    }

    @Test
    @DisplayName("409: процесс есть, активного шага в трекере нет (TaskHasNoActiveStep, вызов движка не выполняется)")
    void completeStepWithoutActiveStepReturns409() throws Exception {
        UUID taskId = createTask("Процесс без событий", Urgency.LOW);
        String pi = UUID.randomUUID().toString();
        associateProcess(taskId, "sampleProcess", pi); // pi записан, трекер пуст

        HttpExchange response = exchange("POST",
                base() + "/api/v1/tasks/" + taskId + "/complete-step", null);

        assertThat(response.status()).isEqualTo(409);
        assertThat(response.body().get("message").asText())
                .isEqualTo("Активный (ожидающий) шаг не найден: задача " + taskId);
        assertThat(FAKE_ENGINE.requests()).isEmpty();
    }

    @Test
    @DisplayName("404-«нет инстанса» → self-healing (трекер очищен) + 409; повторный клик → 409 БЕЗ повторного вызова движка")
    void completeStepAfterInstanceNotFoundSelfHealsAndSecondClickSkipsEngine() throws Exception {
        UUID taskId = createTask("Self-healing (инстанс)", Urgency.LOW);
        String pi = UUID.randomUUID().toString();

        publishNodeEvent("cs-sh1", pi, taskId, "STARTED", STEP_A, STEP_A_NAME);
        awaitState(taskId, STEP_A, STEP_A_NAME);
        FAKE_ENGINE.setMode(FakeEngine.Mode.INSTANCE_NOT_FOUND);

        HttpExchange first = exchange("POST",
                base() + "/api/v1/tasks/" + taskId + "/complete-step", null);
        assertThat(first.status()).isEqualTo(409);
        assertThat(first.body().get("message").asText())
                .isEqualTo("Процесс уже завершён или удалён: " + pi);
        assertThat(FAKE_ENGINE.requests()).hasSize(1);

        // самоисцеление: трекер инстанса очищен → повторный клик ловится
        // guard'ом ДО вызова движка (409, без нового HTTP-запроса)
        HttpExchange second = exchange("POST",
                base() + "/api/v1/tasks/" + taskId + "/complete-step", null);
        assertThat(second.status()).isEqualTo(409);
        assertThat(second.body().get("message").asText())
                .isEqualTo("Активный (ожидающий) шаг не найден: задача " + taskId);
        assertThat(FAKE_ENGINE.requests()).as("повторный клик не доходит до движка")
                .hasSize(1);
    }

    @Test
    @DisplayName("404-«нет шага с id» → self-healing (строка шага удалена) + 409; повторный клик → 409 без вызова движка")
    void completeStepAfterStepNotFoundSelfHealsAndSecondClickSkipsEngine() throws Exception {
        UUID taskId = createTask("Self-healing (шаг)", Urgency.LOW);
        String pi = UUID.randomUUID().toString();

        publishNodeEvent("cs-sh2", pi, taskId, "STARTED", STEP_A, STEP_A_NAME);
        awaitState(taskId, STEP_A, STEP_A_NAME);
        FAKE_ENGINE.setMode(FakeEngine.Mode.STEP_NOT_FOUND);

        HttpExchange first = exchange("POST",
                base() + "/api/v1/tasks/" + taskId + "/complete-step", null);
        assertThat(first.status()).isEqualTo(409);
        assertThat(first.body().get("message").asText())
                .isEqualTo("Шаг уже завершён: " + pi);
        assertThat(FAKE_ENGINE.requests()).hasSize(1);

        HttpExchange second = exchange("POST",
                base() + "/api/v1/tasks/" + taskId + "/complete-step", null);
        assertThat(second.status()).isEqualTo(409);
        assertThat(second.body().get("message").asText())
                .isEqualTo("Активный (ожидающий) шаг не найден: задача " + taskId);
        assertThat(FAKE_ENGINE.requests()).as("повторный клик не доходит до движка")
                .hasSize(1);
    }

    // ---------------------------------------------------------------
    // 503 / 502
    // ---------------------------------------------------------------

    @Test
    @DisplayName("503: движок недоступен (соединение разорвано); трекер не повреждён — следующий клик при живом движке → 200")
    void completeStepReturns503WhenEngineUnavailable() throws Exception {
        UUID taskId = createTask("Движок недоступен", Urgency.LOW);
        String pi = UUID.randomUUID().toString();

        publishNodeEvent("cs-503", pi, taskId, "STARTED", STEP_A, STEP_A_NAME);
        awaitState(taskId, STEP_A, STEP_A_NAME);
        FAKE_ENGINE.setMode(FakeEngine.Mode.UNAVAILABLE);

        HttpExchange response = exchange("POST",
                base() + "/api/v1/tasks/" + taskId + "/complete-step", null);
        assertThat(response.status()).isEqualTo(503);
        JsonNode error = response.body();
        assertThat(error.get("status").asInt()).isEqualTo(503);
        assertThat(error.get("error").asText()).isEqualTo("Service Unavailable");
        assertThat(error.get("message").asText()).isEqualTo("Движок процессов временно недоступен");

        // FR-05: бездействие молча отсутствует — повторный клик возможен;
        // самоисцеления по 503 нет → шаг всё ещё в трекере
        FAKE_ENGINE.setMode(FakeEngine.Mode.OK);
        HttpExchange retry = exchange("POST",
                base() + "/api/v1/tasks/" + taskId + "/complete-step", null);
        assertThat(retry.status()).isEqualTo(200);
    }

    @Test
    @DisplayName("502: движок вернул 500 — код движка сохранён в сообщении")
    void completeStepReturns502WhenEngineFails() throws Exception {
        UUID taskId = createTask("Ошибка движка", Urgency.LOW);
        String pi = UUID.randomUUID().toString();

        publishNodeEvent("cs-502", pi, taskId, "STARTED", STEP_A, STEP_A_NAME);
        awaitState(taskId, STEP_A, STEP_A_NAME);
        FAKE_ENGINE.setMode(FakeEngine.Mode.ENGINE_ERROR_500);

        HttpExchange response = exchange("POST",
                base() + "/api/v1/tasks/" + taskId + "/complete-step", null);
        assertThat(response.status()).isEqualTo(502);
        JsonNode error = response.body();
        assertThat(error.get("status").asInt()).isEqualTo(502);
        assertThat(error.get("error").asText()).isEqualTo("Bad Gateway");
        assertThat(error.get("message").asText())
                .isEqualTo("Движок процессов вернул ошибку (код 500)");
    }

    // ---------------------------------------------------------------
    // Хелперы: события (конвенция ProcessStepStateIT/TaskEventConsumerIT)
    // ---------------------------------------------------------------

    private void publishNodeEvent(String eventId, String pi, UUID businessKey,
                                  String eventType, String taskDefinitionKey,
                                  String taskName) throws Exception {
        TaskEventPayload data = new TaskEventPayload(
                pi, null, taskDefinitionKey, eventType, Instant.now(),
                businessKey.toString(), taskName);
        CloudEvent event = new CloudEvent(
                "1.0", eventId, "process-engine",
                "net.tyt.process.task." + typeSuffix(eventType),
                pi + ":" + taskDefinitionKey,
                Instant.now(), "application/json", data);
        kafkaTemplate.send(TOPIC, objectMapper.writeValueAsString(event)).get();
    }

    private static String typeSuffix(String eventType) {
        return switch (eventType) {
            case "STARTED" -> "started";
            case "COMPLETED" -> "completed";
            case "PROCESS_COMPLETED" -> "process-completed";
            default -> eventType.toLowerCase();
        };
    }

    /** Обратная связь {@code POST /api/v1/tasks/{id}/process} (AC-08): pi на задаче,
     *  запись состояния не создаётся (DEC-012/DEC-015). */
    private void associateProcess(UUID taskId, String processKey, String pi) throws Exception {
        String body = "{\"processKey\":\"" + processKey + "\",\"processInstanceId\":\"" + pi + "\"}";
        HttpExchange response = exchange("POST",
                base() + "/api/v1/tasks/" + taskId + "/process", body);
        assertThat(response.status()).isEqualTo(200);
    }

    // ---------------------------------------------------------------
    // Хелперы: HTTP и ожидание состояний
    // ---------------------------------------------------------------

    private UUID createTask(String name, Urgency urgency) throws Exception {
        String body = "{\"name\":\"" + name + "\",\"urgency\":\"" + urgency.name()
                + "\",\"assignee\":null}";
        HttpExchange response = exchange("POST", base() + "/api/v1/tasks", body);
        assertThat(response.status()).isEqualTo(201);
        return UUID.fromString(response.body().get("id").asText());
    }

    private JsonNode getState(UUID taskId) throws Exception {
        HttpExchange response = exchange("GET",
                base() + "/api/v1/tasks/" + taskId + "/state", null);
        assertThat(response.status()).isEqualTo(200);
        return response.body();
    }

    private void awaitState(UUID taskId, String expectedStateId, String expectedStateName)
            throws Exception {
        long deadline = System.nanoTime() + AWAIT_TIMEOUT.toNanos();
        while (System.nanoTime() < deadline) {
            try {
                JsonNode state = getState(taskId).get("state");
                if (expectedStateId.equals(state.get("id").asText())
                        && expectedStateName.equals(state.get("name").asText())) {
                    return;
                }
            } catch (Exception ignore) {
                // потребитель ещё не применил событие — повторяем
            }
            Thread.sleep(200);
        }
        JsonNode current = getState(taskId);
        throw new AssertionError("Задача " + taskId + " не достигла состояния "
                + expectedStateId + "/" + expectedStateName + "; фактически: "
                + current.get("state"));
    }

    private void awaitSeq(UUID taskId, long expectedSeq) throws Exception {
        long deadline = System.nanoTime() + AWAIT_TIMEOUT.toNanos();
        while (System.nanoTime() < deadline) {
            try {
                if (getState(taskId).get("seq").asLong() == expectedSeq) {
                    return;
                }
            } catch (Exception ignore) {
                // потребитель ещё не применил событие — повторяем
            }
            Thread.sleep(200);
        }
        JsonNode current = getState(taskId);
        throw new AssertionError("Задача " + taskId + " не достигла seq=" + expectedSeq
                + "; фактически: seq=" + current.get("seq").asLong()
                + ", state=" + current.get("state"));
    }

    private HttpExchange exchange(String method, String url, String jsonBody)
            throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .method(method, jsonBody == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8));
        if (jsonBody != null) {
            builder.header("Content-Type", "application/json");
        }
        HttpResponse<String> response = http.send(builder.build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        return new HttpExchange(response.statusCode(), objectMapper.readTree(response.body()));
    }

    private String base() {
        return "http://127.0.0.1:" + port;
    }

    private record HttpExchange(int status, JsonNode body) {
    }

    // ---------------------------------------------------------------
    // Фейковый движок (JDK HttpServer, 0 зависимостей)
    // ---------------------------------------------------------------

    /**
     * Фейковый process-engine: фиксирует каждый вызов (метод/путь/тело) и
     * отвечает по заданному режиму. Режим UNAVAILABLE — разрыв соединения без
     * HTTP-ответа (на клиенте — IOException → ResourceAccessException →
     * исход UNAVAILABLE клиента, как «сбой канала до движка»).
     */
    private static final class FakeEngine {

        enum Mode {
            /** 204 No Content — шаг завершён (контракт TASK-012). */
            OK,
            /** 404 + маркер «инстанс процесса не найден» (текст ApiError движка). */
            INSTANCE_NOT_FOUND,
            /** 404 с другим сообщением — «нет шага с id». */
            STEP_NOT_FOUND,
            /** 500 — прочие ошибки движка → 502 у модели. */
            ENGINE_ERROR_500,
            /** Соединение разорвано без ответа → 503 у модели. */
            UNAVAILABLE
        }

        record ReceivedRequest(String method, String path, JsonNode body) {
        }

        private final HttpServer server;
        private final int port;
        private final List<ReceivedRequest> requests = new CopyOnWriteArrayList<>();
        private volatile Mode mode = Mode.OK;

        FakeEngine() {
            try {
                this.server = HttpServer.create(new InetSocketAddress(
                        java.net.InetAddress.getLoopbackAddress(), 0), 0);
            } catch (java.io.IOException e) {
                throw new IllegalStateException("Не удалось поднять фейковый движок", e);
            }
            this.port = this.server.getAddress().getPort();
            this.server.createContext("/", exchange -> {
                byte[] bodyBytes = exchange.getRequestBody().readAllBytes();
                JsonNode body = null;
                try {
                    body = new tools.jackson.databind.json.JsonMapper().readTree(bodyBytes);
                } catch (Exception ignore) {
                    // тело фиксируется как null — ассерты проверят его отдельно
                }
                requests.add(new ReceivedRequest(exchange.getRequestMethod(),
                        exchange.getRequestURI().getPath(), body));
                Mode current = mode;
                try {
                    switch (current) {
                        case OK -> respond(exchange, 204, null);
                        case INSTANCE_NOT_FOUND -> respond(exchange, 404,
                                "{\"timestamp\":\"1970-01-01T00:00:00Z\",\"status\":404,"
                                        + "\"error\":\"Not Found\","
                                        + "\"message\":\"Активный инстанс процесса не найден: "
                                        + exchange.getRequestURI().getPath() + "\"}");
                        case STEP_NOT_FOUND -> respond(exchange, 404,
                                "{\"timestamp\":\"1970-01-01T00:00:00Z\",\"status\":404,"
                                        + "\"error\":\"Not Found\","
                                        + "\"message\":\"Шаг с указанным id не найден: "
                                        + new String(bodyBytes, StandardCharsets.UTF_8) + "\"}");
                        case ENGINE_ERROR_500 -> respond(exchange, 500,
                                "{\"timestamp\":\"1970-01-01T00:00:00Z\",\"status\":500,"
                                        + "\"error\":\"Internal Server Error\","
                                        + "\"message\":\"Внутренняя ошибка сервера\"}");
                        case UNAVAILABLE -> exchange.close(); // без HTTP-ответа
                    }
                } catch (java.io.IOException ignore) {
                    // клиент мог уже отключиться (UNAVAILABLE) — не критично
                }
            });
            this.server.start();
        }

        int port() {
            return port;
        }

        void setMode(Mode mode) {
            this.mode = mode;
        }

        List<ReceivedRequest> requests() {
            return requests;
        }

        void reset() {
            requests.clear();
            mode = Mode.OK;
        }

        void stop() {
            server.stop(0);
        }

        private static void respond(com.sun.net.httpserver.HttpExchange exchange,
                                    int status, String jsonBody) throws java.io.IOException {
            byte[] bytes = jsonBody == null
                    ? new byte[0]
                    : jsonBody.getBytes(StandardCharsets.UTF_8);
            if (jsonBody != null) {
                exchange.getResponseHeaders().set("Content-Type", "application/json");
            }
            exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
            if (bytes.length > 0) {
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            } else {
                exchange.close();
            }
        }
    }
}
