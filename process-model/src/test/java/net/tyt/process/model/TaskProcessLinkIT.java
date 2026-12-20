package net.tyt.process.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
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
 * Интеграционные тесты эндпоинта обратной связи {@code POST /api/v1/tasks/{id}/process}
 * и контракта полей процесса в DTO задачи — ревизия 2 (DEC-010/ADR-007, AC-08/AC-10).
 *
 * <p><b>AC-08</b> — защита от повторного запуска: задача запускаема, если состояние
 * равно {@code process-model.task.initial-state} <b>и</b> {@code processInstanceId == null};
 * после привязки (обратная связь) {@code processInstanceId} сохраняется на задаче →
 * {@code acknoledged=false} (флаг переименован из {@code launchable}, DEC-006, TASK-013;
 * логика — ADR-006 §4: {@code state.id == "initial" && processInstanceId == null}),
 * повторный {@code POST /api/v1/tasks/{id}/process} → <b>409</b>.
 *
 * <p><b>AC-09</b> — по ревизии 3 (DEC-012/DEC-015) при привязке <b>не</b>
 * добавляется запись состояния: состояние задачи до прихода первого события
 * движка остаётся предыдущим («СОЗДАНА»); постоянное «НЕ ОПРЕДЕЛЕНО» снято.
 *
 * <p><b>AC-10</b> — в контракте {@code dto.Task} присутствуют поля
 * {@code processInstanceId}/{@code processKey} (nullable): {@code null} до запуска,
 * заполнены после привязки; в списке {@code GET /api/v1/tasks} каждая строка несёт
 * эти поля (UI колонка «процесс», при отсутствии процесса — «-»).
 *
 * <p>Механика — как в {@link TaskApiIT} (design §14.2): {@code RANDOM_PORT}, реальный
 * HTTP (Tomcat) через JDK {@link HttpClient}, JSON — Jackson 3 ({@link JsonMapper}).
 * Файловый H2 во временном каталоге — {@code @DynamicPropertySource}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TaskProcessLinkIT {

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
                () -> "jdbc:h2:file:" + itDir.resolve("it").resolve("process-link")
                        + ";DB_CLOSE_DELAY=-1");
    }

    private String taskUrl(String suffix) {
        return "http://127.0.0.1:" + port + "/api/v1/tasks" + suffix;
    }

    // ---------------------------------------------------------------
    // AC-08: привязка → поля записаны, acknoledged=false (без записи состояния)
    // ---------------------------------------------------------------

    @Test
    @DisplayName("POST /api/v1/tasks/{id}/process → 200, processInstanceId/processKey записаны, acknoledged=false, состояние остаётся «СОЗДАНА»")
    void associateProcessWritesProcessFieldsAndMakesTaskNonAcknoledged() throws Exception {
        UUID id = createTask("Привязка к процессу", Urgency.MEDIUM, null);
        String pi = UUID.randomUUID().toString();

        // до привязки: задача запускаемая, полей процесса нет (AC-08/AC-10)
        JsonNode before = getTask(id);
        assertThat(before.get("acknoledged").asBoolean()).isTrue();
        assertThat(before.hasNonNull("processKey")).isFalse();
        assertThat(before.hasNonNull("processInstanceId")).isFalse();

        HttpResult response = exchange("POST", taskUrl("/" + id + "/process"),
                processLinkJson("sampleProcess", pi));
        assertThat(response.status()).isEqualTo(200);
        JsonNode task = response.body();
        assertThat(task.get("processKey").asText()).isEqualTo("sampleProcess");
        assertThat(task.get("processInstanceId").asText()).isEqualTo(pi);
        // защита от повторного запуска (AC-08): acknoledged → false
        assertThat(task.get("acknoledged").asBoolean()).isFalse();

        // Ревизия 3 (DEC-012/DEC-015): привязка НЕ создаёт запись состояния —
        // состояние до первого события остаётся «СОЗДАНА» (seq=1).
        // TASK-013 (ADR-006): state — объект {id, name}.
        JsonNode state = exchange("GET", taskUrl("/" + id + "/state"), null).body();
        assertThat(state.get("state").get("name").asText()).isEqualTo("СОЗДАНА");
        assertThat(state.get("state").get("id").asText()).isEqualTo("initial");
        assertThat(state.get("seq").asLong()).isEqualTo(1L);

        JsonNode history = exchange("GET", taskUrl("/" + id + "/history"), null).body();
        assertThat(history.size()).isEqualTo(1);
        assertThat(history.get(0).get("state").get("name").asText()).isEqualTo("СОЗДАНА");
    }

    @Test
    @DisplayName("повторный POST /{id}/process при уже привязанном processInstanceId → 409")
    void associateProcessTwiceReturns409() throws Exception {
        UUID id = createTask("Повторный запуск", Urgency.LOW, null);
        String pi = UUID.randomUUID().toString();

        HttpResult first = exchange("POST", taskUrl("/" + id + "/process"),
                processLinkJson("sampleProcess", pi));
        assertThat(first.status()).isEqualTo(200);

        HttpResult second = exchange("POST", taskUrl("/" + id + "/process"),
                processLinkJson("sampleProcess", UUID.randomUUID().toString()));
        assertThat(second.status()).isEqualTo(409);
        JsonNode error = second.body();
        assertThat(error.get("status").asInt()).isEqualTo(409);
        assertThat(error.get("error").asText()).isEqualTo("Conflict");
        assertThat(error.get("message").asText()).isEqualTo("Задача уже в процессе: " + id);
        assertThat(error.has("timestamp")).isTrue();

        // поля процесса не перезаписаны (защита AC-08), acknoledged остаётся false
        JsonNode task = getTask(id);
        assertThat(task.get("processInstanceId").asText()).isEqualTo(pi);
        assertThat(task.get("acknoledged").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("POST /{id}/process для несуществующей задачи → 404")
    void associateProcessForUnknownTaskReturns404() throws Exception {
        UUID missing = UUID.randomUUID();
        HttpResult response = exchange("POST", taskUrl("/" + missing + "/process"),
                processLinkJson("sampleProcess", UUID.randomUUID().toString()));

        assertThat(response.status()).isEqualTo(404);
        JsonNode error = response.body();
        assertThat(error.get("status").asInt()).isEqualTo(404);
        assertThat(error.get("message").asText()).isEqualTo("Задача не найдена: " + missing);
    }

    @Test
    @DisplayName("POST /{id}/process с пустым processKey / processInstanceId → 400 (Bean Validation)")
    void associateProcessWithBlankFieldsReturns400() throws Exception {
        UUID id = createTask("Валидация привязки", Urgency.HIGH, null);

        HttpResult blankKey = exchange("POST", taskUrl("/" + id + "/process"),
                "{\"processKey\":\"\",\"processInstanceId\":\"pi-1\"}");
        assertThat(blankKey.status()).isEqualTo(400);
        assertFieldError(blankKey.body(), "processKey");

        HttpResult blankPi = exchange("POST", taskUrl("/" + id + "/process"),
                "{\"processKey\":\"sampleProcess\",\"processInstanceId\":\"   \"}");
        assertThat(blankPi.status()).isEqualTo(400);
        assertFieldError(blankPi.body(), "processInstanceId");
    }

    // ---------------------------------------------------------------
    // AC-08: acknoledged = state.id==initial && processInstanceId==null (ADR-006 §4)
    // ---------------------------------------------------------------

    @Test
    @DisplayName("acknoledged=false даже при возврате состояния в {initial, СОЗДАНА}, пока processInstanceId != null")
    void acknoledgedRemainsFalseWhenStateReturnsToInitialWithProcessBound() throws Exception {
        UUID id = createTask("Возврат состояния", Urgency.MEDIUM, null);
        associateProcess200(id, "sampleProcess", UUID.randomUUID().toString());

        // возврат в начальное состояние по id (ADR-006 §6), но processInstanceId уже записан
        changeState(id, "initial", "СОЗДАНА");
        JsonNode task = getTask(id);
        // acknoledged остаётся false (processInstanceId != null — защита AC-08),
        // хотя текущее состояние снова равно начальному
        assertThat(getState(id).get("state").get("id").asText()).isEqualTo("initial");
        assertThat(task.get("acknoledged").asBoolean()).isFalse();
    }

    // ---------------------------------------------------------------
    // AC-10: контракт полей процесса в DTO задачи и в списке
    // ---------------------------------------------------------------

    @Test
    @DisplayName("GET /tasks/{id} несёт nullable-поля processKey/processInstanceId (null до привязки)")
    void taskDtoCarriesNullableProcessFieldsBeforeAndAfter() throws Exception {
        UUID id = createTask("Контракт полей процесса", Urgency.MEDIUM, null);
        String pi = UUID.randomUUID().toString();

        // до привязки — поля присутствуют как null (AC-10)
        JsonNode before = getTask(id);
        assertThat(before.get("processKey").isNull()).isTrue();
        assertThat(before.get("processInstanceId").isNull()).isTrue();

        associateProcess200(id, "sampleProcess", pi);

        // после привязки — заполнены
        JsonNode after = getTask(id);
        assertThat(after.get("processKey").asText()).isEqualTo("sampleProcess");
        assertThat(after.get("processInstanceId").asText()).isEqualTo(pi);
    }

    @Test
    @DisplayName("список GET /api/v1/tasks: каждая строка несёт processKey/processInstanceId (nullable)")
    void taskListEntriesCarryProcessFields() throws Exception {
        UUID plainId = createTask("Без процесса", Urgency.LOW, null);
        UUID boundId = createTask("С процессом", Urgency.LOW, null);
        String pi = UUID.randomUUID().toString();
        associateProcess200(boundId, "sampleProcess", pi);

        JsonNode page = exchange("GET", taskUrl("?size=100"), null).body();
        JsonNode plain = findEntryById(page, plainId.toString());
        JsonNode bound = findEntryById(page, boundId.toString());

        assertThat(plain).isNotNull();
        assertThat(bound).isNotNull();
        // контракт: поля присутствуют у обеих строк (AC-10)
        assertThat(plain.get("task").has("processKey")).isTrue();
        assertThat(plain.get("task").has("processInstanceId")).isTrue();
        assertThat(bound.get("task").has("processKey")).isTrue();
        assertThat(bound.get("task").has("processInstanceId")).isTrue();
        // без процесса → null (UI «-»); с процессом → заполнены
        assertThat(plain.get("task").get("processKey").isNull()).isTrue();
        assertThat(plain.get("task").get("processInstanceId").isNull()).isTrue();
        assertThat(bound.get("task").get("processKey").asText()).isEqualTo("sampleProcess");
        assertThat(bound.get("task").get("processInstanceId").asText()).isEqualTo(pi);
    }

    // ---------------------------------------------------------------
    // Защита окружения (прецедент TaskApiIT, DEC-007)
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
    // Хелперы
    // ---------------------------------------------------------------

    private UUID createTask(String name, Urgency urgency, String assignee) throws Exception {
        HttpResult response = exchange("POST", taskUrl(""), taskJson(name, urgency.name(), assignee));
        assertThat(response.status()).isEqualTo(201);
        return UUID.fromString(response.body().get("id").asText());
    }

    /** PUT /state без id состояния (новое тело, TASK-013/ADR-006 §6). */
    private void changeState(UUID taskId, String state) throws Exception {
        changeState(taskId, null, state);
    }

    /** PUT /state с id состояния (ADR-006 §6): body {"state":{"id","name"}}. */
    private void changeState(UUID taskId, String stateId, String stateName) throws Exception {
        String stateJson = stateId == null
                ? "{\"name\":\"" + stateName + "\"}"
                : "{\"id\":\"" + stateId + "\",\"name\":\"" + stateName + "\"}";
        HttpResult response = exchange("PUT", taskUrl("/" + taskId + "/state"),
                "{\"state\":" + stateJson + "}");
        assertThat(response.status()).isEqualTo(200);
    }

    private JsonNode getState(UUID taskId) throws Exception {
        HttpResult response = exchange("GET", taskUrl("/" + taskId + "/state"), null);
        assertThat(response.status()).isEqualTo(200);
        return response.body();
    }

    private JsonNode getTask(UUID taskId) throws Exception {
        HttpResult response = exchange("GET", taskUrl("/" + taskId), null);
        assertThat(response.status()).isEqualTo(200);
        return response.body();
    }

    private void associateProcess200(UUID taskId, String processKey, String pi) throws Exception {
        HttpResult response = exchange("POST", taskUrl("/" + taskId + "/process"),
                processLinkJson(processKey, pi));
        assertThat(response.status()).isEqualTo(200);
    }

    private JsonNode findEntryById(JsonNode page, String taskId) {
        for (JsonNode entry : page.get("content")) {
            if (entry.get("task").get("id").asText().equals(taskId)) {
                return entry;
            }
        }
        return null;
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

    private static String taskJson(String name, String urgency, String assignee) {
        return "{"
                + "\"name\":\"" + name + "\","
                + "\"urgency\":\"" + urgency + "\","
                + "\"assignee\":" + (assignee == null ? "null" : "\"" + assignee + "\"")
                + "}";
    }

    private static String processLinkJson(String processKey, String processInstanceId) {
        return "{\"processKey\":\"" + processKey + "\",\"processInstanceId\":\""
                + processInstanceId + "\"}";
    }

    private record HttpResult(int status, Optional<String> location, JsonNode body) {
    }
}
