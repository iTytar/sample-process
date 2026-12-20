package net.tyt.process.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import net.tyt.process.model.domain.Urgency;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.env.Environment;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Интеграционные тесты REST API process-model (design.md §7, §14.2;
 * AC-01..AC-04 + 404-кейсы и контракт PUT).
 *
 * <p>Контекст — {@code RANDOM_PORT}, реальный HTTP (Tomcat) через JDK
 * {@link HttpClient}: в Spring Boot 4.2.0 {@code TestRestTemplate}
 * удалён из состава spring-boot-test, поэтому клиент — JDK HttpClient
 * (design §14.2: «MOCK или RANDOM_PORT — на усмотрение тестировщика;
 * клиент — на усмотрение тестировщика»). JSON ответов разбирается в
 * {@code JsonNode} (Jackson 3, тот же стек, что и приложение).
 *
 * <p>Файловый H2 во временном каталоге (DEC-007, NFR-03): не in-memory и не
 * {@code ./data/h2/tasks} приложения — URL передаётся
 * {@code @DynamicPropertySource} (защитный тест {@link #usesOnlyFileH2InTempDir()}).
 * Тесты не зависят от порядка: каждый создаёт свою задачу.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TaskApiIT {

    private static final Duration DATE_TOLERANCE = Duration.ofSeconds(10);

    @TempDir
    static Path itDir;

    @LocalServerPort
    int port;

    @Autowired
    private Environment environment;

    private JsonMapper json;
    private HttpClient http;

    @BeforeEach
    void setUp() {
        this.json = JsonMapper.builder().build();
        this.http = HttpClient.newHttpClient();
    }

    @DynamicPropertySource
    static void itDatasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",
                () -> "jdbc:h2:file:" + itDir.resolve("it").resolve("tasks") + ";DB_CLOSE_DELAY=-1");
    }

    private String taskUrl(String suffix) {
        return "http://127.0.0.1:" + port + "/api/v1/tasks" + suffix;
    }

    // ---------------------------------------------------------------
    // Защита окружения (DEC-007)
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
    // AC-01: создание задачи
    // ---------------------------------------------------------------

    @Test
    void createTaskReturns201WithLocationAndSystemFields() throws Exception {
        Instant before = Instant.now();
        HttpResult response = exchange("POST", taskUrl(""),
                taskJson("Перевести отчёт", "HIGH", "ivan.petrov"));

        assertThat(response.status()).isEqualTo(201);
        assertThat(response.location()).isPresent();
        assertThat(response.location().get()).startsWith("/api/v1/tasks/");

        var body = response.body();
        UUID id = UUID.fromString(body.get("id").asText());
        assertThat(response.location().get()).isEqualTo("/api/v1/tasks/" + id);
        assertThat(body.get("name").asText()).isEqualTo("Перевести отчёт");
        assertThat(body.get("urgency").asText()).isEqualTo(Urgency.HIGH.name());
        assertThat(body.get("assignee").asText()).isEqualTo("ivan.petrov");
        // createdAt присваивается системой (FR-01)
        Instant createdAt = Instant.parse(body.get("createdAt").asText());
        assertThat(createdAt)
                .isBetween(before.minus(DATE_TOLERANCE), Instant.now().plus(DATE_TOLERANCE));

        // повторное чтение задачи (GET /{id})
        HttpResult fetched = exchange("GET", taskUrl("/" + id), null);
        assertThat(fetched.status()).isEqualTo(200);
        var got = fetched.body();
        assertThat(got.get("id").asText()).isEqualTo(id.toString());
        assertThat(got.get("name").asText()).isEqualTo("Перевести отчёт");
        assertThat(got.get("urgency").asText()).isEqualTo(Urgency.HIGH.name());
        assertThat(got.get("assignee").asText()).isEqualTo("ivan.petrov");
        // round-trip через файловый H2 (ТЗ — до микросекунд, допуск 1 с)
        Instant fetchedAt = Instant.parse(got.get("createdAt").asText());
        assertThat(fetchedAt).isCloseTo(createdAt, within(Duration.ofSeconds(1)));
    }

    @Test
    void createTaskIgnoresIdAndCreatedAtFromBody() throws Exception {
        Instant before = Instant.now();
        UUID clientUuid = UUID.randomUUID();
        String body = "{"
                + "\"id\":\"" + clientUuid + "\","
                + "\"name\":\"Служебные поля из тела\","
                + "\"urgency\":\"LOW\","
                + "\"createdAt\":\"2020-01-01T00:00:00Z\"}";
        HttpResult response = exchange("POST", taskUrl(""), body);

        assertThat(response.status()).isEqualTo(201);
        UUID id = UUID.fromString(response.body().get("id").asText());
        assertThat(id).isNotEqualTo(clientUuid);
        Instant createdAt = Instant.parse(response.body().get("createdAt").asText());
        assertThat(createdAt)
                .isBetween(before.minus(DATE_TOLERANCE), Instant.now().plus(DATE_TOLERANCE));
        assertThat(response.location().get()).isEqualTo("/api/v1/tasks/" + id);
    }

    // ---------------------------------------------------------------
    // DEC-008 + DEC-006 (TASK-013): признак acknoledged в контракте DTO задачи
    // (чистое переименование из launchable; логика — ADR-006 §4:
    // state.id == "initial" && processInstanceId == null)
    // ---------------------------------------------------------------

    @Test
    @DisplayName("POST /api/v1/tasks → 201, acknoledged=true (новая задача в начальном состоянии)")
    void createTaskReturnsAcknoledgedTrueForInitialState() throws Exception {
        HttpResult response = exchange("POST", taskUrl(""), taskJson("Запускаемая", "LOW", null));

        assertThat(response.status()).isEqualTo(201);
        assertThat(response.body().get("acknoledged").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("acknoledged не участвует на входе: POST с acknoledged=false → 201, acknoledged=true (асимметрия DEC-008)")
    void createTaskIgnoresAcknoledgedFromBody() throws Exception {
        String body = "{"
                + "\"name\":\"Игнорирование acknoledged\","
                + "\"urgency\":\"LOW\","
                + "\"assignee\":null,"
                + "\"acknoledged\":false}";
        HttpResult response = exchange("POST", taskUrl(""), body);

        assertThat(response.status()).isEqualTo(201);
        // системное/выводимое поле: на вход не влияет, новая задача — в начальном состоянии → true
        assertThat(response.body().get("acknoledged").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("acknoledged по текущему состоянию: СОЗДАНА → true, В РАБОТЕ (без id) → false, возврат в СОЗДАНА с id=initial → true")
    void acknoledgedReflectsCurrentStateAmongCreateGetAndStateChange() throws Exception {
        UUID id = createTask("Состояние и запускаемость", Urgency.MEDIUM, null);

        // новая задача — в начальном состоянии {initial, «СОЗДАНА»} → запускаемая
        assertThat(getTask(id).get("acknoledged").asBoolean()).isTrue();

        // смена на состояние, отличное от начального (id не задан → null) → не запускаемая
        changeState(id, "В РАБОТЕ");
        assertThat(getTask(id).get("acknoledged").asBoolean()).isFalse();

        // возврат в начальное состояние по id (ADR-006 §4: id == "initial") → снова запускаемая
        changeState(id, "initial", "СОЗДАНА");
        assertThat(getTask(id).get("acknoledged").asBoolean()).isTrue();
    }

    @Test
    void createTaskWithBlankNameReturns400WithFieldError() throws Exception {
        HttpResult response = exchange("POST", taskUrl(""),
                taskJson("   ", "HIGH", null));

        assertThat(response.status()).isEqualTo(400);
        var error = response.body();
        assertThat(error.get("status").asInt()).isEqualTo(400);
        assertThat(error.get("error").asText()).isEqualTo("Bad Request");
        assertThat(error.has("timestamp")).isTrue();
        assertFieldError(error, "name");
    }

    @Test
    void createTaskWithMissingUrgencyReturns400WithFieldError() throws Exception {
        HttpResult response = exchange("POST", taskUrl(""),
                "{\"name\":\"Без срочности\"}");

        assertThat(response.status()).isEqualTo(400);
        assertFieldError(response.body(), "urgency");
    }

    @Test
    void createTaskWithInvalidUrgencyReturns400() throws Exception {
        HttpResult response = exchange("POST", taskUrl(""),
                taskJson("Невалидная срочность", "SUPER", null));

        assertThat(response.status()).isEqualTo(400);
        var error = response.body();
        assertThat(error.get("status").asInt()).isEqualTo(400);
        assertThat(error.get("message").asText()).isEqualTo("Тело запроса некорректно");
        // fields — только для ошибок Bean Validation (design §7.3)
        assertThat(error.hasNonNull("fields")).isFalse();
    }

    @Test
    void createTaskWithTooLongNameReturns400WithFieldError() throws Exception {
        HttpResult response = exchange("POST", taskUrl(""),
                taskJson("x".repeat(256), "LOW", null));

        assertThat(response.status()).isEqualTo(400);
        assertFieldError(response.body(), "name");
    }

    @Test
    void getTaskWithMalformedUuidReturns400() throws Exception {
        HttpResult response = exchange("GET", taskUrl("/not-a-uuid"), null);

        assertThat(response.status()).isEqualTo(400);
        assertThat(response.body().get("message").asText())
                .isEqualTo("Некорректный идентификатор задачи");
    }

    @Test
    void putStateWithMalformedUuidReturns400() throws Exception {
        HttpResult response = exchange("PUT", taskUrl("/not-a-uuid/state"),
                "{\"state\":{\"name\":\"В РАБОТЕ\"}}");

        assertThat(response.status()).isEqualTo(400);
        assertThat(response.body().get("message").asText())
                .isEqualTo("Некорректный идентификатор задачи");
    }

    // ---------------------------------------------------------------
    // AC-02: начальная запись истории «СОЗДАНА»
    // ---------------------------------------------------------------

    @Test
    void historyAfterCreateContainsExactlyOneInitialStateRecord() throws Exception {
        Instant before = Instant.now();
        UUID id = createTask("Задача для истории", Urgency.MEDIUM, null);

        HttpResult response = exchange("GET", taskUrl("/" + id + "/history"), null);

        assertThat(response.status()).isEqualTo(200);
        var history = response.body();
        assertThat(history.isArray()).isTrue();
        assertThat(history.size()).isEqualTo(1);
        var first = history.get(0);
        assertThat(UUID.fromString(first.get("id").asText())).isNotNull(); // UUID валиден
        assertThat(first.get("taskId").asText()).isEqualTo(id.toString());
        // TASK-013 (ADR-006): state — объект {id, name}; начальное состояние — {initial, «СОЗДАНА»}
        assertThat(first.get("state").isObject()).isTrue();
        assertThat(first.get("state").get("id").asText()).isEqualTo("initial");
        assertThat(first.get("state").get("name").asText()).isEqualTo("СОЗДАНА");
        assertThat(first.get("seq").asLong()).isEqualTo(1L);
        Instant startedAt = Instant.parse(first.get("startedAt").asText());
        assertThat(startedAt)
                .isBetween(before.minus(DATE_TOLERANCE), Instant.now().plus(DATE_TOLERANCE));
    }

    // ---------------------------------------------------------------
    // AC-03: изменение состояния, хронология, стабильность чтения
    // ---------------------------------------------------------------

    @Test
    void changeStateReturnsNewRecordWithNextSeqAndGrowsHistory() throws Exception {
        Instant before = Instant.now();
        UUID id = createTask("Изменение состояния", Urgency.HIGH, null);

        HttpResult put = exchange("PUT", taskUrl("/" + id + "/state"),
                "{\"state\":{\"name\":\"В РАБОТЕ\"}}");

        assertThat(put.status()).isEqualTo(200);
        var added = put.body();
        assertThat(UUID.fromString(added.get("id").asText())).isNotNull();
        assertThat(added.get("taskId").asText()).isEqualTo(id.toString());
        // новое тело (ADR-006 §6): state = {id, name}; id не задан → null (legacy-форма)
        assertThat(added.get("state").get("id").isNull()).isTrue();
        assertThat(added.get("state").get("name").asText()).isEqualTo("В РАБОТЕ");
        assertThat(added.get("seq").asLong()).isEqualTo(2L);
        Instant startedAt = Instant.parse(added.get("startedAt").asText());
        assertThat(startedAt)
                .isBetween(before.minus(DATE_TOLERANCE), Instant.now().plus(DATE_TOLERANCE));

        var history = exchange("GET", taskUrl("/" + id + "/history"), null).body();
        assertThat(history.size()).isEqualTo(2);
        assertThat(history.get(0).get("seq").asLong()).isEqualTo(1L);
        assertThat(history.get(1).get("seq").asLong()).isEqualTo(2L);
        assertThat(history.get(0).get("state").get("name").asText()).isEqualTo("СОЗДАНА");
        assertThat(history.get(1).get("state").get("name").asText()).isEqualTo("В РАБОТЕ");
        // startedAt не убывает (хронологический порядок)
        Instant firstStarted = Instant.parse(history.get(0).get("startedAt").asText());
        Instant secondStarted = Instant.parse(history.get(1).get("startedAt").asText());
        assertThat(firstStarted).isBeforeOrEqualTo(secondStarted);
        assertThat(history.get(0).get("taskId").asText()).isEqualTo(id.toString());
        assertThat(history.get(1).get("taskId").asText()).isEqualTo(id.toString());
    }

    @Test
    void changeStateWithSameStateAddsAnotherRecordWithoutDeduplication() throws Exception {
        UUID id = createTask("Повтор состояния", Urgency.LOW, null);
        changeState(id, "В РАБОТЕ");

        HttpResult second = exchange("PUT", taskUrl("/" + id + "/state"),
                "{\"state\":{\"name\":\"В РАБОТЕ\"}}");

        assertThat(second.status()).isEqualTo(200);
        assertThat(second.body().get("seq").asLong()).isEqualTo(3L);
        assertThat(second.body().get("state").get("name").asText()).isEqualTo("В РАБОТЕ");

        var history = exchange("GET", taskUrl("/" + id + "/history"), null).body();
        assertThat(history.size()).isEqualTo(3);
        assertThat(history.get(0).get("seq").asLong()).isEqualTo(1L);
        assertThat(history.get(1).get("seq").asLong()).isEqualTo(2L);
        assertThat(history.get(2).get("seq").asLong()).isEqualTo(3L);
    }

    @Test
    void historyReadIsStableBetweenCalls() throws Exception {
        UUID id = createTask("Стабильное чтение", Urgency.MEDIUM, null);
        changeState(id, "В РАБОТЕ");

        String first = exchange("GET", taskUrl("/" + id + "/history"), null).body().toString();
        String second = exchange("GET", taskUrl("/" + id + "/history"), null).body().toString();

        assertThat(exchange("GET", taskUrl("/" + id + "/history"), null).body().size()).isEqualTo(2);
        assertThat(second).isEqualTo(first);
    }

    // ---------------------------------------------------------------
    // AC-04: текущее состояние = запись с max(seq)
    // ---------------------------------------------------------------

    @Test
    void currentStateIsLastHistoryRecord() throws Exception {
        UUID id = createTask("Текущее состояние", Urgency.CRITICAL, null);
        changeState(id, "В РАБОТЕ");
        changeState(id, "ГОТОВО");

        HttpResult state = exchange("GET", taskUrl("/" + id + "/state"), null);
        var history = exchange("GET", taskUrl("/" + id + "/history"), null).body();

        assertThat(state.status()).isEqualTo(200);
        var current = state.body();
        assertThat(current.get("seq").asLong()).isEqualTo(3L);
        assertThat(current.get("state").get("name").asText()).isEqualTo("ГОТОВО");
        // текущее состояние = последняя запись истории (все поля)
        var last = history.get(history.size() - 1);
        assertThat(current.get("id").asText()).isEqualTo(last.get("id").asText());
        assertThat(current.get("taskId").asText()).isEqualTo(last.get("taskId").asText());
        assertThat(current.get("state").get("name").asText())
                .isEqualTo(last.get("state").get("name").asText());
        assertThat(current.get("state").get("id").isNull())
                .isEqualTo(last.get("state").get("id").isNull());
        assertThat(current.get("startedAt").asText()).isEqualTo(last.get("startedAt").asText());
        assertThat(current.get("seq").asLong()).isEqualTo(last.get("seq").asLong());
    }

    @Test
    void currentStateOfNewTaskIsInitialCreatedRecord() throws Exception {
        UUID id = createTask("Новая задача", Urgency.LOW, null);

        HttpResult state = exchange("GET", taskUrl("/" + id + "/state"), null);

        assertThat(state.status()).isEqualTo(200);
        var current = state.body();
        assertThat(current.get("state").get("name").asText()).isEqualTo("СОЗДАНА");
        assertThat(current.get("state").get("id").asText()).isEqualTo("initial");
        assertThat(current.get("seq").asLong()).isEqualTo(1L);
        assertThat(current.get("taskId").asText()).isEqualTo(id.toString());
        assertThat(UUID.fromString(current.get("id").asText())).isNotNull();
    }

    // ---------------------------------------------------------------
    // 404-кейсы (design §7.1/§7.3)
    // ---------------------------------------------------------------

    @Test
    void getTaskForUnknownIdReturns404() throws Exception {
        UUID missing = UUID.randomUUID();
        assertNotFound(missing, taskUrl("/" + missing), "GET", null);
    }

    @Test
    void getHistoryForUnknownIdReturns404() throws Exception {
        UUID missing = UUID.randomUUID();
        assertNotFound(missing, taskUrl("/" + missing + "/history"), "GET", null);
    }

    @Test
    void getStateForUnknownIdReturns404() throws Exception {
        UUID missing = UUID.randomUUID();
        assertNotFound(missing, taskUrl("/" + missing + "/state"), "GET", null);
    }

    @Test
    void putStateForUnknownIdReturns404() throws Exception {
        UUID missing = UUID.randomUUID();
        assertNotFound(missing, taskUrl("/" + missing + "/state"), "PUT",
                "{\"state\":{\"name\":\"В РАБОТЕ\"}}");
    }

    // ---------------------------------------------------------------
    // PUT: системные поля из тела игнорируются, валидация state
    // ---------------------------------------------------------------

    @Test
    void putStateIgnoresSystemFieldsFromBody() throws Exception {
        Instant before = Instant.now();
        UUID id = createTask("Игнор системных полей", Urgency.MEDIUM, null);
        UUID fakeId = UUID.randomUUID();
        UUID fakeTaskId = UUID.randomUUID();
        String body = "{"
                + "\"id\":\"" + fakeId + "\","
                + "\"taskId\":\"" + fakeTaskId + "\","
                + "\"state\":{\"id\":\"custom\",\"name\":\"В РАБОТЕ\"},"
                + "\"startedAt\":\"2020-01-01T00:00:00Z\","
                + "\"seq\":99}";
        HttpResult response = exchange("PUT", taskUrl("/" + id + "/state"), body);

        assertThat(response.status()).isEqualTo(200);
        var added = response.body();
        assertThat(added.get("seq").asLong()).isEqualTo(2L); // max + 1, а не 99 из тела
        assertThat(added.get("taskId").asText()).isEqualTo(id.toString()); // из пути, не из тела
        assertThat(added.get("id").asText()).isNotEqualTo(fakeId.toString());
        Instant startedAt = Instant.parse(added.get("startedAt").asText());
        assertThat(startedAt) // не 2020 из тела
                .isBetween(before.minus(DATE_TOLERANCE), Instant.now().plus(DATE_TOLERANCE));
        // новое тело (ADR-006 §6): state.id из тела сохраняется (в отличие от
        // системных полей записи id/taskId/startedAt/seq — те игнорируются)
        assertThat(added.get("state").get("id").asText()).isEqualTo("custom");
        assertThat(added.get("state").get("name").asText()).isEqualTo("В РАБОТЕ");
    }

    @Test
    @DisplayName("PUT /state с id в теле → запись состояния с этим id (+ кейс с id, ADR-006 §6)")
    void putStateWithStateIdStoresStateId() throws Exception {
        UUID id = createTask("PUT с id", Urgency.LOW, null);

        HttpResult response = exchange("PUT", taskUrl("/" + id + "/state"),
                "{\"state\":{\"id\":\"myStateId\",\"name\":\"В РАБОТЕ\"}}");

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.body().get("state").get("id").asText()).isEqualTo("myStateId");
        assertThat(response.body().get("state").get("name").asText()).isEqualTo("В РАБОТЕ");

        // id сохраняется в записи (виден в текущем состоянии и истории)
        HttpResult state = exchange("GET", taskUrl("/" + id + "/state"), null);
        assertThat(state.body().get("state").get("id").asText()).isEqualTo("myStateId");
        assertThat(state.body().get("state").get("name").asText()).isEqualTo("В РАБОТЕ");
        var history = exchange("GET", taskUrl("/" + id + "/history"), null).body();
        assertThat(history.get(1).get("state").get("id").asText()).isEqualTo("myStateId");
    }

    @Test
    void putStateWithBlankStateNameReturns400WithFieldError() throws Exception {
        UUID id = createTask("Пустое состояние", Urgency.LOW, null);
        HttpResult response = exchange("PUT", taskUrl("/" + id + "/state"),
                "{\"state\":{\"name\":\"\"}}");

        assertThat(response.status()).isEqualTo(400);
        assertFieldError(response.body(), "state.name");
    }

    @Test
    void putStateWithMissingStateObjectReturns400WithFieldError() throws Exception {
        UUID id = createTask("Без состояния", Urgency.LOW, null);
        HttpResult response = exchange("PUT", taskUrl("/" + id + "/state"),
                "{\"taskId\":\"" + id + "\"}");

        assertThat(response.status()).isEqualTo(400);
        assertFieldError(response.body(), "state");
    }

    // ---------------------------------------------------------------
    // Хелперы
    // ---------------------------------------------------------------

    private UUID createTask(String name, Urgency urgency, String assignee) throws Exception {
        HttpResult response = exchange("POST", taskUrl(""), taskJson(name, urgency.name(), assignee));
        assertThat(response.status()).isEqualTo(201);
        return UUID.fromString(response.body().get("id").asText());
    }

    /** PUT /state без id состояния (новое тело, ADR-006 §6): state = {id: null, name}. */
    private void changeState(UUID taskId, String state) throws Exception {
        changeState(taskId, null, state);
    }

    /** PUT /state с id состояния (ADR-006 §6): state = {id, name}. */
    private void changeState(UUID taskId, String stateId, String stateName) throws Exception {
        String stateJson = stateId == null
                ? "{\"name\":\"" + stateName + "\"}"
                : "{\"id\":\"" + stateId + "\",\"name\":\"" + stateName + "\"}";
        HttpResult response = exchange("PUT", taskUrl("/" + taskId + "/state"),
                "{\"state\":" + stateJson + "}");
        assertThat(response.status()).isEqualTo(200);
    }

    /** Читает задачу целиком (GET /{id}) — для проверки поля {@code acknoledged}. */
    private JsonNode getTask(UUID taskId) throws Exception {
        HttpResult response = exchange("GET", taskUrl("/" + taskId), null);
        assertThat(response.status()).isEqualTo(200);
        return response.body();
    }

    private void assertNotFound(UUID missing, String url, String method, String jsonBody)
            throws Exception {
        HttpResult response = exchange(method, url, jsonBody);
        assertThat(response.status()).isEqualTo(404);
        var error = response.body();
        assertThat(error.get("status").asInt()).isEqualTo(404);
        assertThat(error.get("error").asText()).isEqualTo("Not Found");
        assertThat(error.get("message").asText()).isEqualTo("Задача не найдена: " + missing);
        assertThat(error.has("timestamp")).isTrue();
        // fields — только для 400 (design §7.3)
        assertThat(error.hasNonNull("fields")).isFalse();
    }

    private void assertFieldError(JsonNode error, String field) {
        assertThat(error.hasNonNull("fields")).isTrue();
        var fields = error.get("fields");
        assertThat(fields.isArray()).isTrue();
        boolean hasField = false;
        for (var f : fields) {
            if (field.equals(f.get("field").asText())) {
                hasField = true;
                assertThat(f.has("message")).isTrue();
            }
        }
        assertThat(hasField).as("fields должно содержать поле %s", field).isTrue();
    }

    private HttpResult exchange(String method, String url, String jsonBody) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .method(method, jsonBody == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8));
        if (jsonBody != null) {
            builder.header("Content-Type", "application/json");
        }
        HttpResponse<String> response = http.send(builder.build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        return new HttpResult(response.statusCode(),
                response.headers().firstValue("Location"),
                json.readTree(response.body()));
    }

    /** Задача: name/urgency обязательны, assignee — опционально (DEC-009). */
    private static String taskJson(String name, String urgency, String assignee) {
        return "{"
                + "\"name\":\"" + name + "\","
                + "\"urgency\":\"" + urgency + "\","
                + "\"assignee\":" + (assignee == null ? "null" : "\"" + assignee + "\"")
                + "}";
    }

    /** Результат HTTP-запроса: статус, заголовок Location (если есть), JSON-тело. */
    private record HttpResult(int status, Optional<String> location, JsonNode body) {
    }
}
