package net.tyt.process.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import net.tyt.process.model.domain.Urgency;
import net.tyt.process.model.event.CloudEvent;
import net.tyt.process.model.event.TaskEventPayload;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * End-to-end сценарий AC-04 (TASK-008, ADR-004/005, DEC-001/DEC-003): статус
 * задачи проставляется <b>из события движка</b> через Kafka-потребитель
 * {@code process-model} (topic {@code task-events}, embedded-брокер) и
 * корреляцию по {@code data.businessKey} (== id задачи).
 *
 * <p>Так как {@code process-engine} и {@code process-model} — отдельные
 * Spring Boot-приложения в отдельных Maven-модулях, сквозной сценарий AC-04
 * воспроизводится публикацией в topic {@code task-events} тех же
 * structured-CloudEvents, которые публикует движок (зеркальный контракт
 * {@code event.CloudEvent}/{@code event.TaskEventPayload}). Проверяется:
 * <ul>
 *   <li>задача создаётся в состоянии «СОЗДАНА», после применения событий
 *       {@code STARTED → TASK_CREATED → TASK_COMPLETED → COMPLETED →
 *       PROCESS_COMPLETED} финальное состояние — из события
 *       {@code PROCESS_COMPLETED} (маппинг по умолчанию: state = eventType);</li>
 *   <li>корреляция по {@code businessKey} (только задача с совпавшим id
 *       обновляется);</li>
 *   <li>дедупликация по {@code sourceEventId} (повторная публикация события не
 *       создаёт дубль записи состояния);</li>
 *   <li>{@code sourceEventId} не выводится в DTO (NFR-05).</li>
 * </ul>
 *
 * <p>Файловый H2 во временном каталоге ({@code @DynamicPropertySource}); топик —
 * {@code task-events} (@EmbeddedKafka, {@code auto-offset-reset=earliest}).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EmbeddedKafka(partitions = 1, topics = "task-events")
class TaskEventConsumerIT {

    private static final String TOPIC = "task-events";
    private static final Duration AWAIT_TIMEOUT = Duration.ofSeconds(20);

    @TempDir
    static Path itDir;

    @LocalServerPort
    int port;

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    private HttpClient http;

    @BeforeEach
    void setUp() {
        this.http = HttpClient.newHttpClient();
    }

    @DynamicPropertySource
    static void itDatasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",
                () -> "jdbc:h2:file:" + itDir.resolve("it").resolve("tasks") + ";DB_CLOSE_DELAY=-1");
    }

    /**
     * AC-04 (основной сценарий): задача «СОЗДАНА»; применяются события процесса
     * (STARTED → TASK_CREATED → TASK_COMPLETED → COMPLETED → PROCESS_COMPLETED)
     * с {@code businessKey} == id задачи. После {@code PROCESS_COMPLETED} текущее
     * состояние — из этого события; история содержит 6 записей (СОЗДАНА + 5
     * событий) в корректном порядке; {@code sourceEventId} не выводится в DTO.
     */
    @Test
    void consumerAppliesProcessEventsUpToCompletedState() throws Exception {
        UUID taskId = createTask("Сквозной сценарий", Urgency.MEDIUM);

        // Начальное состояние «СОЗДАНА» (seq=1)
        assertState(taskId, "СОЗДАНА", 1L);

        String pi = UUID.randomUUID().toString();
        publish("started-1", pi, taskId, "STARTED", true);
        publish("task-created-1", pi, taskId, "TASK_CREATED", false);
        publish("task-completed-1", pi, taskId, "TASK_COMPLETED", false);
        publish("completed-1", pi, taskId, "COMPLETED", true);
        publish("process-completed-1", pi, taskId, "PROCESS_COMPLETED", true);

        // Финальное состояние — из события PROCESS_COMPLETED (маппинг: default = eventType)
        awaitState(taskId, "PROCESS_COMPLETED");
        JsonNode current = getState(taskId);
        assertThat(current.get("seq").asLong()).isEqualTo(6L);
        // sourceEventId не выводится в DTO (NFR-05)
        assertThat(current.has("sourceEventId")).isFalse();

        // История — корректный порядок и содержимое
        JsonNode history = getHistory(taskId);
        assertThat(history.size()).isEqualTo(6);
        assertHistoryState(history, 0, "СОЗДАНА");
        assertHistoryState(history, 1, "STARTED");
        assertHistoryState(history, 2, "TASK_CREATED");
        assertHistoryState(history, 3, "TASK_COMPLETED");
        assertHistoryState(history, 4, "COMPLETED");
        assertHistoryState(history, 5, "PROCESS_COMPLETED");
        // sourceEventId не выводится ни в одной записи истории (NFR-05)
        for (JsonNode record : history) {
            assertThat(record.has("sourceEventId")).isFalse();
        }
    }

    /**
     * ADR-004: дедупликация по {@code sourceEventId} — повторная публикация того
     * же события не создаёт дубль записи состояния.
     */
    @Test
    void consumerDeduplicatesByIdempotentEventId() throws Exception {
        UUID taskId = createTask("Дедупликация", Urgency.LOW);

        String pi = UUID.randomUUID().toString();
        publish("dup-event-1", pi, taskId, "STARTED", true);
        awaitState(taskId, "STARTED");

        // Повторная доставка того же события (тот же CloudEvent.id)
        publish("dup-event-1", pi, taskId, "STARTED", true);

        // уже применилось — статус не изменился, дубля записи нет
        JsonNode state = getState(taskId);
        assertThat(state.get("seq").asLong()).isEqualTo(2L);
        assertThat(getHistory(taskId).size()).isEqualTo(2);
    }

    /**
     * DEC-003 / ADR-002: корреляция по {@code businessKey} — событие обновляет
     * только задачу с совпавшим id, другие задачи не затрагиваются.
     */
    @Test
    void consumerCorrelatesByBusinessKeyOnly() throws Exception {
        UUID targetId = createTask("Целевая задача", Urgency.HIGH);
        UUID otherId = createTask("Другая задача", Urgency.HIGH);

        String pi = UUID.randomUUID().toString();
        publish("corr-event-1", pi, targetId, "STARTED", true);
        awaitState(targetId, "STARTED");

        // Только целевая задача обновлена
        assertThat(getState(targetId).get("seq").asLong()).isEqualTo(2L);
        assertThat(getState(otherId).get("seq").asLong()).isEqualTo(1L);
        assertThat(getState(otherId).get("state").asText()).isEqualTo("СОЗДАНА");
    }

    // ---------------------------------------------------------------
    // Хелперы
    // ---------------------------------------------------------------

    /** Публикует structured-CloudEvents (зеркало контракта движка, ADR-004). */
    private void publish(String eventId, String processInstanceId, UUID businessKey,
                         String eventType, boolean nodeLevel) throws Exception {
        String taskId = nodeLevel ? null : UUID.randomUUID().toString();
        String taskDefinitionKey = nodeLevel ? "sampleTask" : "sampleTask";
        TaskEventPayload data = new TaskEventPayload(
                processInstanceId, taskId, taskDefinitionKey, eventType,
                Instant.now(), businessKey.toString());
        CloudEvent event = new CloudEvent(
                "1.0", eventId, "process-engine",
                "net.tyt.process.task." + typeSuffix(eventType),
                processInstanceId + ":" + taskDefinitionKey,
                Instant.now(), "application/json", data);
        kafkaTemplate.send(TOPIC, objectMapper.writeValueAsString(event)).get();
    }

    private static String typeSuffix(String eventType) {
        return switch (eventType) {
            case "STARTED" -> "started";
            case "TASK_CREATED" -> "task-created";
            case "TASK_COMPLETED" -> "task-completed";
            case "COMPLETED" -> "completed";
            case "PROCESS_COMPLETED" -> "process-completed";
            default -> eventType.toLowerCase();
        };
    }

    private UUID createTask(String name, Urgency urgency) throws Exception {
        String body = "{\"name\":\"" + name + "\",\"urgency\":\"" + urgency.name()
                + "\",\"assignee\":null}";
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create(base() + "/api/v1/tasks"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response = http.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertThat(response.statusCode()).isEqualTo(201);
        return UUID.fromString(objectMapper.readTree(response.body()).get("id").asText());
    }

    private JsonNode getState(UUID taskId) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create(base() + "/api/v1/tasks/" + taskId + "/state"))
                .GET().build();
        HttpResponse<String> response = http.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertThat(response.statusCode()).isEqualTo(200);
        return objectMapper.readTree(response.body());
    }

    private JsonNode getHistory(UUID taskId) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create(base() + "/api/v1/tasks/" + taskId + "/history"))
                .GET().build();
        HttpResponse<String> response = http.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertThat(response.statusCode()).isEqualTo(200);
        return objectMapper.readTree(response.body());
    }

    private void assertState(UUID taskId, String state, long seq) throws Exception {
        JsonNode current = getState(taskId);
        assertThat(current.get("state").asText()).as("текущее состояние задачи").isEqualTo(state);
        assertThat(current.get("seq").asLong()).as("seq текущего состояния").isEqualTo(seq);
    }

    private void awaitState(UUID taskId, String expectedState) throws Exception {
        long deadline = System.nanoTime() + AWAIT_TIMEOUT.toNanos();
        while (System.nanoTime() < deadline) {
            try {
                JsonNode current = getState(taskId);
                if (expectedState.equals(current.get("state").asText())) {
                    return;
                }
            } catch (Exception ignore) {
                // потребитель ещё не применил событие — повторяем
            }
            Thread.sleep(200);
        }
        JsonNode current = getState(taskId);
        throw new AssertionError("Задача " + taskId + " не достигла состояния "
                + expectedState + "; фактически: " + current.get("state").asText());
    }

    private void assertHistoryState(JsonNode history, int index, String expectedState) {
        JsonNode record = history.get(index);
        assertThat(record.get("seq").asLong()).isEqualTo(index + 1L);
        assertThat(record.get("state").asText()).isEqualTo(expectedState);
    }

    private String base() {
        return "http://127.0.0.1:" + port;
    }
}
