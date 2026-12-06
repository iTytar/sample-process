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
 * ADR-002/003, AC-03/AC-04/AC-05; ревизия 6 — ГИБРИД, DEC-018).
 *
 * <p>Сценарий: {@code POST /api/v1/processes/sampleProcess/start} → 202 +
 * {@code processInstanceId} → завершить user-task → потребить из топика
 * {@code task-events} **ровно пять** событий данного {@code processInstanceId} в
 * фиксированном порядке (design §5.5, TASK-008 — добавлено
 * {@code PROCESS_COMPLETED}):
 * <ol>
 *   <li>{@code type=net.tyt.process.task.started}, {@code eventType=STARTED},
 *       {@code data.taskId=null} (node-уровень);</li>
 *   <li>{@code type=net.tyt.process.task.task-created}, {@code eventType=TASK_CREATED},
 *       {@code data.taskId} не-null (task-уровень);</li>
 *   <li>{@code type=net.tyt.process.task.task-completed}, {@code eventType=TASK_COMPLETED},
 *       {@code data.taskId} не-null (task-уровень);</li>
 *   <li>{@code type=net.tyt.process.task.completed}, {@code eventType=COMPLETED},
 *       {@code data.taskId=null} (node-уровень);</li>
 *   <li>{@code type=net.tyt.process.task.process-completed}, {@code eventType=PROCESS_COMPLETED},
 *       {@code data.taskId}={@code null}, {@code data.taskDefinitionKey}={@code null}
 *       (process-уровень, ADR-003/DEC-006).</li>
 * </ol>
 *
 * <p>У каждого события проверяется CloudEvents-контракт AC-05 ({@code specversion=1.0},
 * {@code id} — UUID, {@code source=process-engine}, {@code datacontenttype} =
 * application/json, {@code data} содержит {@code processInstanceId},
 * {@code taskDefinitionKey}, {@code eventType}, {@code timestamp}) и **неизменный**
 * {@code processInstanceId} во всех пяти (FR-02/03/04). Семантика {@code data.taskId} —
 * по двухуровневой модели (DEC-018): node — {@code null}, task — не-null.
 * Событие {@code PROCESS_COMPLETED} — процесс-уровневое: {@code data.taskId} и
 * {@code data.taskDefinitionKey} — {@code null} (ADR-003). Поскольку процесс запущен
 * <b>без</b> {@code taskId} (обратная совместимость), {@code data.businessKey} во всех
 * событиях — {@code null} (ADR-002).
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
    private static final String TYPE_TASK_CREATED = TYPE_PREFIX + ".task-created";
    private static final String TYPE_TASK_COMPLETED = TYPE_PREFIX + ".task-completed";
    private static final String TYPE_COMPLETED = TYPE_PREFIX + ".completed";
    private static final String TYPE_PROCESS_COMPLETED = TYPE_PREFIX + ".process-completed";
    private static final int EXPECTED_EVENT_COUNT = 5;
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
     * AC-03/AC-04/AC-05 (+ часть AC-06), TASK-008 (контракт IT 4→5, DEC-006):
     * старт процесса без задачи → 202 + pi; завершить user-task → в
     * {@code task-events} публикуются **5 событий** в порядке STARTED →
     * TASK_CREATED → TASK_COMPLETED → COMPLETED → PROCESS_COMPLETED; у каждого
     * контракт CloudEvents v1.0.1, неизменный {@code processInstanceId} и
     * корректная двухуровневая семантика {@code data.taskId}; у каждого события
     * {@code data.businessKey} присутствует и равен {@code null} (процесс
     * запущен без {@code taskId}); {@code PROCESS_COMPLETED} — процесс-уровневое
     * ({@code taskId}/{@code taskDefinitionKey} = {@code null}).
     */
    @Test
    void startAndCompletePublishesFiveHybridEventsInOrder() throws Exception {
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
        String taskId = task.getId();
        assertThat(taskId).isNotBlank();
        taskService.complete(taskId);

        // Потребляем пять событий данного processInstanceId
        List<JsonNode> events = readEventsFor(processInstanceId);
        assertThat(events)
                .as("ожидается ровно %d события (STARTED, TASK_CREATED, TASK_COMPLETED, COMPLETED, PROCESS_COMPLETED)",
                        EXPECTED_EVENT_COUNT)
                .hasSize(EXPECTED_EVENT_COUNT);

        // Порядок и содержание по design §5.5 (TASK-008) / §9.1.1 (ревизия 6, DEC-018)
        assertStartedEvent(events.get(0), processInstanceId);
        assertTaskCreatedEvent(events.get(1), processInstanceId, taskId);
        assertTaskCompletedEvent(events.get(2), processInstanceId, taskId);
        assertCompletedEvent(events.get(3), processInstanceId);
        assertProcessCompletedEvent(events.get(4), processInstanceId);

        // Неизменный processInstanceId и businessKey=null (запуск без taskId) во всех пяти (FR-02/03)
        for (JsonNode event : events) {
            assertThat(event.path("data").path("processInstanceId").asText())
                    .as("processInstanceId во всех событиях одного процесса должен быть неизменен")
                    .isEqualTo(processInstanceId);
            // ADR-002: процесс запущен без taskId → businessKey = null (поле присутствует как NullNode)
            JsonNode businessKey = event.path("data").path("businessKey");
            assertThat(businessKey).as("data.businessKey должен присутствовать в каждом событии").isNotNull();
            assertThat(businessKey.isNull())
                    .as("data.businessKey = null для процесса без задачи (ADR-002)")
                    .isTrue();
        }
    }

    private void assertStartedEvent(JsonNode event, String processInstanceId) {
        assertCloudEventEnvelope(event, TYPE_STARTED, processInstanceId);
        JsonNode data = event.get("data");
        // AC-05: data.eventType соответствует type
        assertThat(data.get("eventType").asText()).isEqualTo("STARTED");
        assertThat(data.get("taskDefinitionKey").asText()).isEqualTo(TASK_DEFINITION_KEY);
        // DEC-018: node-уровень — taskId = null (поле присутствует в JSON как NullNode)
        JsonNode taskId = data.get("taskId");
        assertThat(taskId)
                .as("в STARTED (node) taskId должен присутствовать в data")
                .isNotNull();
        assertThat(taskId.isNull())
                .as("в STARTED (node) taskId должен быть null (NullNode)")
                .isTrue();
        assertTimestamp(data, "timestamp");
    }

    private void assertTaskCreatedEvent(JsonNode event, String processInstanceId, String taskId) {
        assertCloudEventEnvelope(event, TYPE_TASK_CREATED, processInstanceId);
        JsonNode data = event.get("data");
        // AC-05: data.eventType соответствует type
        assertThat(data.get("eventType").asText()).isEqualTo("TASK_CREATED");
        assertThat(data.get("taskDefinitionKey").asText()).isEqualTo(TASK_DEFINITION_KEY);
        // DEC-018: task-уровень — taskId не-null и равен id завершаемой user-task
        JsonNode taskIdNode = data.get("taskId");
        assertThat(taskIdNode).as("в TASK_CREATED (task) taskId не может быть null").isNotNull();
        assertThat(taskIdNode.asText()).isNotBlank();
        assertThat(taskIdNode.asText()).isEqualTo(taskId);
        assertTimestamp(data, "timestamp");
    }

    private void assertTaskCompletedEvent(JsonNode event, String processInstanceId, String taskId) {
        assertCloudEventEnvelope(event, TYPE_TASK_COMPLETED, processInstanceId);
        JsonNode data = event.get("data");
        // AC-05: data.eventType соответствует type
        assertThat(data.get("eventType").asText()).isEqualTo("TASK_COMPLETED");
        assertThat(data.get("taskDefinitionKey").asText()).isEqualTo(TASK_DEFINITION_KEY);
        // DEC-018: task-уровень — taskId не-null и равен id завершаемой user-task
        JsonNode taskIdNode = data.get("taskId");
        assertThat(taskIdNode).as("в TASK_COMPLETED (task) taskId не может быть null").isNotNull();
        assertThat(taskIdNode.asText()).isNotBlank();
        assertThat(taskIdNode.asText()).isEqualTo(taskId);
        assertTimestamp(data, "timestamp");
    }

    private void assertCompletedEvent(JsonNode event, String processInstanceId) {
        assertCloudEventEnvelope(event, TYPE_COMPLETED, processInstanceId);
        JsonNode data = event.get("data");
        // AC-05: data.eventType соответствует type
        assertThat(data.get("eventType").asText()).isEqualTo("COMPLETED");
        assertThat(data.get("taskDefinitionKey").asText()).isEqualTo(TASK_DEFINITION_KEY);
        // DEC-018: node-уровень — taskId = null (поле присутствует в JSON как NullNode)
        JsonNode taskId = data.get("taskId");
        assertThat(taskId)
                .as("в COMPLETED (node) taskId должен присутствовать в data")
                .isNotNull();
        assertThat(taskId.isNull())
                .as("в COMPLETED (node) taskId должен быть null (NullNode)")
                .isTrue();
        assertTimestamp(data, "timestamp");
    }

    /**
     * {@code PROCESS_COMPLETED} — процесс-уровневое событие (ADR-003, TASK-008):
     * {@code data.taskId} и {@code data.taskDefinitionKey} — {@code null},
     * {@code subject} = {@code processInstanceId + ":null"} (taskDefinitionKey
     * отсутствует на процесс-уровне). Общий CloudEvents-контракт — как у остальных.
     */
    private void assertProcessCompletedEvent(JsonNode event, String processInstanceId) {
        // AC-05: CloudEvents-контракт (без привязки к taskDefinitionKey — он null)
        assertThat(event.get("specversion").asText()).isEqualTo("1.0");
        assertThat(event.get("id").asText()).isNotBlank();
        assertThat(UUID.fromString(event.get("id").asText())).isNotNull();
        assertThat(event.get("source").asText()).isEqualTo(SOURCE);
        assertThat(event.get("type").asText()).isEqualTo(TYPE_PROCESS_COMPLETED);
        assertThat(event.get("datacontenttype").asText()).isEqualTo("application/json");
        assertThat(event.get("subject").asText()).isEqualTo(processInstanceId + ":null");
        assertThat(event.get("data")).isNotNull();
        assertThat(event.get("data").get("processInstanceId").asText()).isEqualTo(processInstanceId);
        assertTimeAttribute(event);

        JsonNode data = event.get("data");
        assertThat(data.get("eventType").asText()).isEqualTo("PROCESS_COMPLETED");
        // ADR-003: процесс-уровень — taskId и taskDefinitionKey = null
        assertThat(data.get("taskId").isNull()).isTrue();
        assertThat(data.get("taskDefinitionKey").isNull()).isTrue();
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
     * Читает события из топика до тех пор, пока не соберёт пять сообщений с данным
     * {@code processInstanceId} (STARTED → TASK_CREATED → TASK_COMPLETED → COMPLETED →
     * PROCESS_COMPLETED), либо не исчерпает лимит попыток (устойчиво к «остаточным»
     * сообщениям других прогонов в топике). Порядок возврата — порядок чтения
     * (партиция 1, ключ=processInstanceId → порядок событий одного процесса
     * сохраняется).
     */
    private List<JsonNode> readEventsFor(String processInstanceId) throws Exception {
        List<JsonNode> matching = new ArrayList<>();
        int readBatches = 0;
        while (matching.size() < EXPECTED_EVENT_COUNT && readBatches < 60) {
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
