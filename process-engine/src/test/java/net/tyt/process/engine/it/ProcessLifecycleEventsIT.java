package net.tyt.process.engine.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.camunda.bpm.engine.TaskService;
import org.camunda.bpm.engine.task.Task;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.context.ActiveProfiles;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Интеграционный тест жизненного цикла события task-узла (design.md §12.2,
 * ADR-002/003, AC-03/AC-04/AC-05).
 *
 * <p>Сценарий: {@code POST /api/v1/processes/sampleProcess/start} → 202 +
 * {@code processInstanceId} → завершить user-task → потребить из топика
 * {@code task-events} ДВА сообщения: сначала {@code type=...task.started}
 * ({@code eventType=STARTED}), затем {@code type=...task.completed}
 * ({@code eventType=COMPLETED}). Проверяется CloudEvents-контракт AC-05 и
 * неизменный {@code processInstanceId} в обоих сообщениях (FR-02/03/04).
 *
 * <p>Механизмы: {@code @SpringBootTest(webEnvironment=RANDOM_PORT)} +
 * {@code @EmbeddedKafka(partitions=1, topics="task-events")} + тестовый профиль
 * (in-memory H2); консумер — {@code KafkaTestUtils}/{@code EmbeddedKafkaBroker}.
 * REST-клиент — JDK {@link HttpClient} (Boot 4.x без {@code TestRestTemplate}).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EmbeddedKafka(partitions = 1, topics = "task-events")
@ActiveProfiles("test")
class ProcessLifecycleEventsIT {

    private static final String PROCESS_KEY = "sampleProcess";
    private static final String TASK_DEFINITION_KEY = "sampleTask";
    private static final String TOPIC = "task-events";
    private static final String SOURCE = "process-engine";
    private static final String TYPE_PREFIX = "net.tyt.process.task";
    private static final String TYPE_STARTED = TYPE_PREFIX + ".started";
    private static final String TYPE_COMPLETED = TYPE_PREFIX + ".completed";
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(15);

    @LocalServerPort
    private int port;

    @Autowired
    private TaskService taskService;

    @Autowired
    private EmbeddedKafkaBroker embeddedKafkaBroker;

    @Autowired
    private ObjectMapper objectMapper;

    private Consumer<String, String> consumer;
    private HttpClient httpClient;

    @BeforeEach
    void setUp() throws Exception {
        httpClient = HttpClient.newHttpClient();
        Map<String, Object> props = KafkaTestUtils.consumerProps(
                "it-group-" + UUID.randomUUID(), "true", embeddedKafkaBroker);
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        consumer = new DefaultKafkaConsumerFactory<String, String>(props).createConsumer();
        embeddedKafkaBroker.consumeFromAnEmbeddedTopic(consumer, TOPIC);
    }

    @AfterEach
    void stopConsumer() {
        if (consumer != null) {
            consumer.close(Duration.ofMillis(200));
        }
    }

    /**
     * AC-03/AC-04/AC-05 (+ часть AC-06): старт процесса → 202 + pi; при входе в
     * user-task публикуется STARTED, при завершении — COMPLETED; у обоих событий
     * контракт CloudEvents v1.0.1 и неизменный {@code processInstanceId}.
     */
    @Test
    void startAndCompletePublishesStartedThenCompletedCloudEvents() throws Exception {
        // AC-06 (часть): старт процесса
        HttpResponse<String> startResponse = post("/api/v1/processes/" + PROCESS_KEY + "/start");
        assertThat(startResponse.statusCode()).isEqualTo(HttpStatus.ACCEPTED.value());
        JsonNode startBody = objectMapper.readTree(startResponse.body());
        String processInstanceId = startBody.get("processInstanceId").asText();
        assertThat(processInstanceId).isNotBlank();

        // Завершаем user-task
        Task task = taskService.createTaskQuery()
                .processInstanceId(processInstanceId)
                .singleResult();
        assertThat(task).as("ожидается одна активная user-task у процесса").isNotNull();
        taskService.complete(task.getId());

        // Потребляем два события для данного processInstanceId: STARTED затем COMPLETED
        List<JsonNode> events = readEventsFor(processInstanceId);
        assertThat(events).as("ожидаются два события STARTED и COMPLETED").hasSize(2);

        JsonNode started = events.get(0);
        JsonNode completed = events.get(1);

        // AC-03 + AC-05: STARTED
        assertStartedEvent(started, processInstanceId);
        // AC-04 + AC-05: COMPLETED
        assertCompletedEvent(completed, processInstanceId);
        // неизменный processInstanceId (FR-02/03)
        assertThat(completed.get("data").get("processInstanceId").asText())
                .isEqualTo(processInstanceId);
    }

    private void assertStartedEvent(JsonNode event, String processInstanceId) {
        assertCloudEventEnvelope(event, TYPE_STARTED, processInstanceId);
        JsonNode data = event.get("data");
        // AC-05: data.eventType = STARTED
        assertThat(data.get("eventType").asText()).isEqualTo("STARTED");
        assertThat(data.get("taskDefinitionKey").asText()).isEqualTo(TASK_DEFINITION_KEY);
        // DEC-012: в STARTED taskId — не-null
        assertThat(data.get("taskId")).as("в STARTED taskId не может быть null").isNotNull();
        assertThat(data.get("taskId").asText()).isNotBlank();
        assertTimestamp(data, "timestamp");
    }

    private void assertCompletedEvent(JsonNode event, String processInstanceId) {
        assertCloudEventEnvelope(event, TYPE_COMPLETED, processInstanceId);
        JsonNode data = event.get("data");
        // AC-05: data.eventType = COMPLETED
        assertThat(data.get("eventType").asText()).isEqualTo("COMPLETED");
        assertThat(data.get("taskDefinitionKey").asText()).isEqualTo(TASK_DEFINITION_KEY);
        // DEC-012: в COMPLETED taskId допускается null (либо корректный идентификатор)
        JsonNode taskId = data.get("taskId");
        if (!taskId.isNull()) {
            assertThat(taskId.asText()).isNotBlank();
        }
        assertTimestamp(data, "timestamp");
    }

    private void assertCloudEventEnvelope(JsonNode event, String expectedType, String processInstanceId) {
        // AC-05: specversion = "1.0", id — UUID, source, type, datacontenttype, data
        assertThat(event.get("specversion").asText()).isEqualTo("1.0");
        assertThat(event.get("id").asText()).isNotBlank();
        assertThat(UUID.fromString(event.get("id").asText())).isNotNull(); // иначе исключение
        assertThat(event.get("source").asText()).isEqualTo(SOURCE);
        assertThat(event.get("type").asText()).isEqualTo(expectedType);
        assertThat(event.get("datacontenttype").asText()).isEqualTo("application/json");
        assertThat(event.get("subject").asText()).isEqualTo(processInstanceId + ":" + TASK_DEFINITION_KEY);
        assertThat(event.get("data")).isNotNull();
        assertThat(event.get("data").get("processInstanceId").asText()).isEqualTo(processInstanceId);
        assertThat(event.get("data").get("taskDefinitionKey").asText()).isEqualTo(TASK_DEFINITION_KEY);
        assertTimeAttribute(event);
    }

    private void assertTimestamp(JsonNode data, String field) {
        String value = data.get(field).asText();
        assertThat(value).isNotBlank();
        // ISO-8601 UTC с Z
        assertThat(value).endsWith("Z");
        try {
            Instant.parse(value);
        } catch (DateTimeParseException e) {
            throw new AssertionError("timestamp не парсится как ISO-8601: " + value, e);
        }
    }

    /**
     * Доп. проверка верхнего атрибута {@code time} (из CloudEvent) — ISO-8601 UTC.
     */
    private void assertTimeAttribute(JsonNode event) {
        JsonNode time = event.get("time");
        if (time != null && !time.isNull()) {
            assertThat(time.asText()).endsWith("Z");
            assertThat(Instant.parse(time.asText())).isNotNull();
        }
    }

    private HttpResponse<String> post(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("http://localhost:" + port + path))
                .POST(HttpRequest.BodyPublishers.noBody())
                .header("Accept", "application/json")
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    /**
     * Читает события из топика до тех пор, пока не соберёт два сообщения с данным
     * {@code processInstanceId}, либо не исчерпает лимит попыток (устойчиво к
     * «остаточным» сообщениям других прогонов в топике). Порядок возврата — порядок
     * чтения (партиция 1, ключ=processInstanceId → порядок STARTED → COMPLETED).
     */
    private List<JsonNode> readEventsFor(String processInstanceId) throws Exception {
        List<JsonNode> matching = new ArrayList<>();
        int readBatches = 0;
        while (matching.size() < 2 && readBatches < 40) {
            ConsumerRecords<String, String> records =
                    KafkaTestUtils.getRecords(consumer, READ_TIMEOUT);
            for (ConsumerRecord<String, String> record : records) {
                JsonNode event = objectMapper.readTree(record.value());
                if (processInstanceId.equals(event.path("data").path("processInstanceId").asText(null))) {
                    matching.add(event);
                }
            }
            readBatches++;
        }
        return matching;
    }
}
