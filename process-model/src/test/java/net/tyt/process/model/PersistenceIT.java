package net.tyt.process.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import net.tyt.process.model.domain.Urgency;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.http.HttpHeaders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * AC-05: персистентность данных в файловом H2 (design.md §14.2, DEC-007).
 *
 * <p>Механизм «двух запусков» по §14.2: два независимых запуска приложения
 * ({@code SpringApplication.run} на случайных портах) на одном файловом H2 во
 * временном каталоге {@code <tmpdir>/it/persist} — не in-memory, не
 * {@code ./data/h2/tasks} приложения. Задача и запись «В РАБОТЕ», созданные в
 * первом запуске, должны быть видны во втором запуске после полного закрытия
 * первого контекста. Дополнительно проверяется, что файл БД реально существует
 * на диске, и идемпотентность {@code ddl-auto=update}: при втором старте схема
 * не пересоздаётся, данные не теряются (ADR-007).
 */
class PersistenceIT {

    private static final Duration DATE_TOLERANCE = Duration.ofSeconds(10);

    @TempDir
    Path itDir;

    @Test
    void dataCreatedInFirstRunVisibleAfterSecondRunOnSameFileH2() throws Exception {
        Path dbBase = itDir.resolve("it").resolve("persist");
        String url = "jdbc:h2:file:" + dbBase + ";DB_CLOSE_DELAY=-1";
        JsonMapper json = JsonMapper.builder().build();
        HttpClient http = HttpClient.newHttpClient();

        // --- Запуск 1: создаём задачу и добавляем состояние ----------------
        UUID createdId;
        Instant createdOn;
        String name;
        String assignee;
        try (ConfigurableApplicationContext firstRun = runApp(url)) {
            String base = base(firstRun);

            Instant before = Instant.now();
            String body = "{"
                    + "\"name\":\"Персистентная задача\","
                    + "\"urgency\":\"" + Urgency.CRITICAL.name() + "\","
                    + "\"assignee\":\"qa.bot\"}";
            HttpResponse<String> post = http.send(request(base + "/api/v1/tasks", "POST", body),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            assertThat(post.statusCode()).isEqualTo(201);
            JsonNode created = json.readTree(post.body());
            createdId = UUID.fromString(created.get("id").asText());
            createdOn = Instant.parse(created.get("createdAt").asText());
            assertThat(createdOn)
                    .isBetween(before.minus(DATE_TOLERANCE), Instant.now().plus(DATE_TOLERANCE));
            name = created.get("name").asText();
            assignee = created.get("assignee").asText();

            HttpResponse<String> put = http.send(
                    request(base + "/api/v1/tasks/" + createdId + "/state", "PUT",
                            "{\"state\":{\"name\":\"В РАБОТЕ\"}}"),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            assertThat(put.statusCode()).isEqualTo(200);
            assertThat(json.readTree(put.body()).get("seq").asLong()).isEqualTo(2L);

            HttpResponse<String> history = http.send(
                    request(base + "/api/v1/tasks/" + createdId + "/history", "GET", null),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            assertThat(history.statusCode()).isEqualTo(200);
            assertThat(json.readTree(history.body()).size()).isEqualTo(2);
        }

        // Файл БД реально создан на диске (файловый H2, не in-memory)
        assertThat(Files.exists(itDir.resolve("it").resolve("persist.mv.db"))).isTrue();

        // --- Запуск 2: тот же файл, данные должны быть видны ----------------
        try (ConfigurableApplicationContext secondRun = runApp(url)) {
            String base = base(secondRun);

            HttpResponse<String> fetched = http.send(
                    request(base + "/api/v1/tasks/" + createdId, "GET", null),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            assertThat(fetched.statusCode()).isEqualTo(200);
            JsonNode task = json.readTree(fetched.body());
            assertThat(task.get("id").asText()).isEqualTo(createdId.toString());
            assertThat(task.get("name").asText()).isEqualTo(name);
            assertThat(task.get("urgency").asText()).isEqualTo(Urgency.CRITICAL.name());
            assertThat(task.get("assignee").asText()).isEqualTo(assignee);
            // createdAt сохранено (ТЗ H2 — до микросекунд, допуск 1 с)
            assertThat(Instant.parse(task.get("createdAt").asText()))
                    .isCloseTo(createdOn, within(Duration.ofSeconds(1)));

            HttpResponse<String> history = http.send(
                    request(base + "/api/v1/tasks/" + createdId + "/history", "GET", null),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            assertThat(history.statusCode()).isEqualTo(200);
            JsonNode states = json.readTree(history.body());
            assertThat(states.size()).isEqualTo(2);
            assertThat(states.get(0).get("seq").asLong()).isEqualTo(1L);
            assertThat(states.get(1).get("seq").asLong()).isEqualTo(2L);
            // TASK-013 (ADR-006): state — объект {id, name}; ручная смена без id
            // сохраняет legacy-форму (id = null)
            assertThat(states.get(0).get("state").get("id").asText()).isEqualTo("initial");
            assertThat(states.get(0).get("state").get("name").asText()).isEqualTo("СОЗДАНА");
            assertThat(states.get(1).get("state").get("id").isNull()).isTrue();
            assertThat(states.get(1).get("state").get("name").asText()).isEqualTo("В РАБОТЕ");
            assertThat(states.get(0).get("taskId").asText()).isEqualTo(createdId.toString());
            assertThat(states.get(1).get("taskId").asText()).isEqualTo(createdId.toString());

            HttpResponse<String> state = http.send(
                    request(base + "/api/v1/tasks/" + createdId + "/state", "GET", null),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            assertThat(state.statusCode()).isEqualTo(200);
            JsonNode current = json.readTree(state.body());
            assertThat(current.get("seq").asLong()).isEqualTo(2L);
            // текущее состояние = последняя запись истории (все поля)
            JsonNode last = states.get(states.size() - 1);
            assertThat(current.get("id").asText()).isEqualTo(last.get("id").asText());
            assertThat(current.get("startedAt").asText()).isEqualTo(last.get("startedAt").asText());
            assertThat(current.get("state").get("name").asText())
                    .isEqualTo(last.get("state").get("name").asText());
        }
    }

    // ---------------------------------------------------------------
    // Хелперы: независимые запуски приложения на случайном порту
    // ---------------------------------------------------------------

    private static ConfigurableApplicationContext runApp(String datasourceUrl) {
        ConfigurableApplicationContext context = SpringApplication.run(ModelApplication.class,
                "--spring.datasource.url=" + datasourceUrl,
                "--server.port=0");
        if (context == null) {
            throw new IllegalStateException("контекст не поднялся");
        }
        return context;
    }

    private static String base(ConfigurableApplicationContext context) {
        int port = ((WebServerApplicationContext) context).getWebServer().getPort();
        return "http://127.0.0.1:" + port;
    }

    private static HttpRequest request(String url, String method, String jsonBody) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .method(method, jsonBody == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8));
        if (jsonBody != null) {
            builder.header(HttpHeaders.CONTENT_TYPE, "application/json");
        }
        return builder.build();
    }
}
