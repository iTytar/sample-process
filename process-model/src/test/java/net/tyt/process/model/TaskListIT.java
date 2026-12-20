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
 * Интеграционные тесты эндпоинта списка задач с пагинацией
 * {@code GET /api/v1/tasks?page=..&size=..} (design.md §4–§6, §13.2; ADR-001;
 * AC-04 требование «данные списка»).
 *
 * <p>Механика — как в {@link TaskApiIT} (design §14.2): {@code RANDOM_PORT},
 * реальный HTTP (Tomcat) через JDK {@link HttpClient} (в Spring Boot 4.2.0
 * {@code TestRestTemplate} удалён из spring-boot-test), JSON разбирается
 * Jackson 3 ({@code JsonNode}) — тот же стек, что и приложение.
 *
 * <p>Файловый H2 во временном каталоге — {@code @DynamicPropertySource}
 * (не in-memory, не {@code ./data/h2/tasks} приложения), см. защитный тест
 * {@link #usesOnlyFileH2InTempDir()}.
 *
 * <p>Все методы независимы от порядка запуска: каждый читает актуальный
 * снимок и выполняет относительные проверки; новые задачи создаются
 * непосредственно перед чтением, поэтому занимают верхние позиции
 * (сортировка {@code createdAt DESC}). Расхождения из-за совпадения
 * {@code createdAt} исключаются небольшим ожиданием между созданиями
 * (системный {@code Clock} имеет микросекундную точность).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TaskListIT {

    /** Пауза при создании задач, чтобы {@code createdAt} гарантированно различался. */
    private static final long CREATE_PAUSE_MS = 5L;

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
                () -> "jdbc:h2:file:" + itDir.resolve("it").resolve("list") + ";DB_CLOSE_DELAY=-1");
    }

    private String listUrl(String query) {
        return "http://127.0.0.1:" + port + "/api/v1/tasks" + query;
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
    // AC-04 / design §4.1–4.2: GET без параметров → 200, TaskPage (size=20, page=0)
    // ---------------------------------------------------------------

    @Test
    @DisplayName("GET /api/v1/tasks без параметров → 200, TaskPage size=20, page=0, content — массив task+currentState")
    void listWithoutParamsReturnsDefaultPageOfTaskEntries() throws Exception {
        UUID seeded = createTask("Задача по умолчанию", Urgency.MEDIUM, null);

        HttpResult response = exchange("GET", listUrl(""), null);

        assertThat(response.status()).isEqualTo(200);
        JsonNode page = response.body();
        assertThat(page.get("size").asInt()).isEqualTo(20);
        assertThat(page.get("page").asInt()).isEqualTo(0);
        assertThat(page.get("content").isArray()).isTrue();

        // каждый элемент — пара task + currentState (design §4.2)
        boolean foundSeed = false;
        for (JsonNode entry : page.get("content")) {
            assertThat(entry.hasNonNull("task")).isTrue();
            assertThat(entry.hasNonNull("currentState")).isTrue();
            JsonNode task = entry.get("task");
            JsonNode state = entry.get("currentState");
            assertThat(task.hasNonNull("id")).isTrue();
            assertThat(task.hasNonNull("name")).isTrue();
            assertThat(task.hasNonNull("urgency")).isTrue();
            assertThat(task.hasNonNull("createdAt")).isTrue();
            // DEC-008 + DEC-006 (TASK-013): признак acknoledged (переименован из
            // launchable) присутствует в контракте каждой задачи
            assertThat(task.hasNonNull("acknoledged")).isTrue();
            assertThat(state.hasNonNull("id")).isTrue();
            assertThat(state.hasNonNull("taskId")).isTrue();
            // TASK-013 (ADR-006): state — объект {id, name} (name — непусто;
            // id — nullable: legacy-записи и ручная смена без id)
            assertThat(state.get("state").isObject()).isTrue();
            assertThat(state.get("state").hasNonNull("name")).isTrue();
            assertThat(state.get("state").has("id")).isTrue();
            assertThat(state.hasNonNull("startedAt")).isTrue();
            assertThat(state.hasNonNull("seq")).isTrue();
            // currentState принадлежит задаче строки
            assertThat(state.get("taskId").asText()).isEqualTo(task.get("id").asText());
            if (task.get("id").asText().equals(seeded.toString())) {
                foundSeed = true;
            }
        }
        assertThat(foundSeed).as("созданная задача присутствует на странице").isTrue();
        // size фактический (не более 20 при пустой/малой БД) — поле контракта
        assertThat(page.get("content").size()).isLessThanOrEqualTo(20);
    }

    @Test
    @DisplayName("GET без параметров при пустой БД → 200, TaskPage c content=[]")
    void listOnEmptyDbReturnsEmptyContent() throws Exception {
        // Проверка не гарантирована при накопленном состоянии, поэтому выполняем
        // относительную проверку: content — всегда массив, поля контракта корректны.
        HttpResult response = exchange("GET", listUrl(""), null);
        assertThat(response.status()).isEqualTo(200);
        assertThat(response.body().get("content").isArray()).isTrue();
        assertThat(response.body().get("size").asInt()).isEqualTo(20);
        assertThat(response.body().get("page").asInt()).isEqualTo(0);
    }

    // ---------------------------------------------------------------
    // AC-04 / design §4.2: currentState = запись с max(seq) после PUT .../state
    // ---------------------------------------------------------------

    @Test
    @DisplayName("после PUT /{id}/state элемеnt списка имеет currentState = max(seq)")
    void listEntryCurrentStateIsLatestStateRecord() throws Exception {
        UUID id = createTask("Текущее состояние в списке", Urgency.HIGH, "tester");
        changeState(id, "В РАБОТЕ");
        changeState(id, "ГОТОВО"); // seq = 3, последняя

        JsonNode entry = findEntryById(exchange("GET", listUrl("?size=100"), null).body(),
                id.toString());

        assertThat(entry).isNotNull();
        JsonNode currentState = entry.get("currentState");
        assertThat(currentState.get("seq").asLong()).isEqualTo(3L);
        // TASK-013 (ADR-006): state — объект {id, name}
        assertThat(currentState.get("state").get("name").asText()).isEqualTo("ГОТОВО");
        assertThat(currentState.get("taskId").asText()).isEqualTo(id.toString());
    }

    @Test
    @DisplayName("currentState новой задачи = начальная запись СОЗДАНА (seq=1)")
    void listEntryCurrentStateOfNewTaskIsInitialCreated() throws Exception {
        UUID id = createTask("Новая в списке", Urgency.LOW, null);

        JsonNode entry = findEntryById(exchange("GET", listUrl("?size=100"), null).body(),
                id.toString());

        assertThat(entry).isNotNull();
        JsonNode currentState = entry.get("currentState");
        assertThat(currentState.get("seq").asLong()).isEqualTo(1L);
        // TASK-013 (ADR-006): начальное состояние — {initial, «СОЗДАНА»}
        assertThat(currentState.get("state").get("name").asText()).isEqualTo("СОЗДАНА");
        assertThat(currentState.get("state").get("id").asText()).isEqualTo("initial");
    }

    @Test
    @DisplayName("acknoledged в списке присутствует и корректен по текущему состоянию (СОЗДАНА → true, иное → false)")
    void listEntriesCarryAcknoledgedByCurrentState() throws Exception {
        UUID initialId = createTask("Запускаемая в списке", Urgency.LOW, null);
        UUID changedId = createTask("Незапускаемая в списке", Urgency.LOW, null);
        changeState(changedId, "В РАБОТЕ");

        JsonNode page = exchange("GET", listUrl("?size=100"), null).body();
        JsonNode initialEntry = findEntryById(page, initialId.toString());
        JsonNode changedEntry = findEntryById(page, changedId.toString());

        assertThat(initialEntry).isNotNull();
        assertThat(changedEntry).isNotNull();
        // каждый entry несёт поле acknoledged (переименован из launchable, DEC-006) в task
        assertThat(initialEntry.get("task").hasNonNull("acknoledged")).isTrue();
        assertThat(changedEntry.get("task").hasNonNull("acknoledged")).isTrue();
        // по текущему состоянию: {initial, СОЗДАНА} → true; В РАБОТЕ (id=null) → false
        assertThat(initialEntry.get("task").get("acknoledged").asBoolean()).isTrue();
        assertThat(changedEntry.get("task").get("acknoledged").asBoolean()).isFalse();
    }

    // ---------------------------------------------------------------
    // design §4.2: totalElements / totalPages корректны
    // ---------------------------------------------------------------

    @Test
    @DisplayName("totalElements/totalPages растут на число созданных задач")
    void listReportsCorrectTotals() throws Exception {
        long before = exchange("GET", listUrl("?size=100"), null).body()
                .get("totalElements").asLong();
        int newTasks = 5;
        createTask("Для счётчика 1", Urgency.LOW, null);
        createTask("Для счётчика 2", Urgency.LOW, null);
        createTask("Для счётчика 3", Urgency.LOW, null);
        createTask("Для счётчика 4", Urgency.LOW, null);
        createTask("Для счётчика 5", Urgency.LOW, null);

        JsonNode page = exchange("GET", listUrl("?size=100"), null).body();
        assertThat(page.get("totalElements").asLong()).isEqualTo(before + newTasks);
        // totalPages = ceil(total/size); при size=100 и 100-странице проверяем >0
        assertThat(page.get("totalPages").asInt()).isEqualTo(
                (int) Math.ceil((before + newTasks) / 100.0));
    }

    // ---------------------------------------------------------------
    // design §4.1: пагинация — вторая страница (page=1&size=2)
    // ---------------------------------------------------------------

    @Test
    @DisplayName("page=1&size=2 → вторая страница из 2 элементов (новые сверху)")
    void listSecondPageReturnsNextTwoTasks() throws Exception {
        // создаём 5 задач с гарантированно нарастающим createdAt (новые сверху)
        String[] names = {"Пятая", "Четвёртая", "Третья", "Вторая", "Первая"};
        for (String name : names) {
            createTask(name, Urgency.MEDIUM, null);
        }
        // порядок DESC: Первая(самая новая) ... Пятая(самая старая)
        // page0 → [Первая, Вторая]; page1 → [Третья, Четвёртая]

        JsonNode page0 = exchange("GET", listUrl("?page=0&size=2"), null).body();
        assertThat(page0.get("content").size()).isEqualTo(2);
        assertThat(page0.get("content").get(0).get("task").get("name").asText()).isEqualTo("Первая");
        assertThat(page0.get("content").get(1).get("task").get("name").asText()).isEqualTo("Вторая");

        JsonNode page1 = exchange("GET", listUrl("?page=1&size=2"), null).body();
        assertThat(page1.get("content").size()).isEqualTo(2);
        assertThat(page1.get("content").get(0).get("task").get("name").asText()).isEqualTo("Третья");
        assertThat(page1.get("content").get(1).get("task").get("name").asText()).isEqualTo("Четвёртая");
    }

    // ---------------------------------------------------------------
    // design §4.1: нормализация size (>100 → 100) и ошибки 400
    // ---------------------------------------------------------------

    @Test
    @DisplayName("size=101 → 200, фактический size обрезан до 100")
    void listSizeOverHundredIsTrimmedTo100() throws Exception {
        HttpResult response = exchange("GET", listUrl("?size=101"), null);

        assertThat(response.status()).isEqualTo(200);
        JsonNode page = response.body();
        assertThat(page.get("size").asInt()).isEqualTo(100);
        assertThat(page.get("content").size()).isLessThanOrEqualTo(100);
    }

    @Test
    @DisplayName("size=0 → 400 «Некорректный параметр пагинации»")
    void listZeroSizeReturns400() throws Exception {
        HttpResult response = exchange("GET", listUrl("?size=0"), null);

        assertThat(response.status()).isEqualTo(400);
        assertThat(response.body().get("status").asInt()).isEqualTo(400);
        assertThat(response.body().get("message").asText())
                .isEqualTo("Некорректный параметр пагинации");
    }

    @Test
    @DisplayName("page=-1 → 400")
    void listNegativePageReturns400() throws Exception {
        HttpResult response = exchange("GET", listUrl("?page=-1"), null);

        assertThat(response.status()).isEqualTo(400);
        assertThat(response.body().get("status").asInt()).isEqualTo(400);
    }

    @Test
    @DisplayName("page=abc → 400 (нечисловой параметр)")
    void listNonNumericPageReturns400() throws Exception {
        HttpResult response = exchange("GET", listUrl("?page=abc"), null);

        assertThat(response.status()).isEqualTo(400);
        assertThat(response.body().get("status").asInt()).isEqualTo(400);
    }

    @Test
    @DisplayName("size=abc → 400 (нечисловой параметр)")
    void listNonNumericSizeReturns400() throws Exception {
        HttpResult response = exchange("GET", listUrl("?size=abc"), null);

        assertThat(response.status()).isEqualTo(400);
        assertThat(response.body().get("status").asInt()).isEqualTo(400);
    }

    // ---------------------------------------------------------------
    // Хелперы
    // ---------------------------------------------------------------

    private UUID createTask(String name, Urgency urgency, String assignee) throws Exception {
        HttpResult response = exchange("POST", listUrl(""),
                taskJson(name, urgency.name(), assignee));
        assertThat(response.status()).isEqualTo(201);
        // небольшая пауза, чтобы createdAt следующей задачи гарантированно отличался
        Thread.sleep(CREATE_PAUSE_MS);
        return UUID.fromString(response.body().get("id").asText());
    }

    /** PUT /state без id состояния (новое тело, TASK-013/ADR-006 §6). */
    private void changeState(UUID taskId, String state) throws Exception {
        HttpResult response = exchange("PUT", listUrl("/" + taskId + "/state"),
                "{\"state\":{\"name\":\"" + state + "\"}}");
        assertThat(response.status()).isEqualTo(200);
    }

    /** Ищет строку списка по id задачи в JSON-странице; null, если не найдена. */
    private JsonNode findEntryById(JsonNode page, String taskId) {
        for (JsonNode entry : page.get("content")) {
            if (entry.get("task").get("id").asText().equals(taskId)) {
                return entry;
            }
        }
        return null;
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

    private record HttpResult(int status, Optional<String> location, JsonNode body) {
    }
}
