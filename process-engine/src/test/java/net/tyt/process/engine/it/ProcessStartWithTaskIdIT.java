package net.tyt.process.engine.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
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
 * Интеграционный тест расширения запуска процесса {@code POST
 * /api/v1/processes/{processKey}/start} телом {@code {taskId}} (TASK-008, ADR-001,
 * AC-03/AC-04/AC-06, NFR-05).
 *
 * <p>Проверяются:
 * <ul>
 *   <li>запуск с телом {@code {taskId}} → {@code 202} + {@code processInstanceId};
 *       в каждом CloudEvents-событии процесса {@code data.businessKey} == id задачи
 *       (передан как businessKey процесса и processVariable, ADR-002/DEC-002);
 *       {@code PROCESS_COMPLETED} тоже несёт {@code businessKey};</li>
 *   <li>запуск без тела → {@code 202} (обратная совместимость, NFR-05);</li>
 *   <li>невалидный {@code taskId} (не-UUID) → {@code 400} (ADR-001).</li>
 * </ul>
 *
 * <p>Механизм: {@code @SpringBootTest(webEnvironment=RANDOM_PORT)} +
 * {@code @EmbeddedKafka(partitions=1, topics="task-events")} + тестовый профиль
 * (in-memory H2); консумер — {@code KafkaTestUtils}/{@code EmbeddedKafkaBroker};
 * REST-клиент — JDK {@link HttpClient}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EmbeddedKafka(partitions = 1, topics = "task-events")
@ActiveProfiles("test")
class ProcessStartWithTaskIdIT {

    private static final String PROCESS_KEY = "sampleProcess";
    private static final String TOPIC = "task-events";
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
     * AC-03: {@code POST .../start} с телом {@code {taskId}} → 202 + pi; в
     * опубликованных событиях процесса {@code data.businessKey} == id задачи во
     * всех 5 событиях (в т.ч. {@code PROCESS_COMPLETED}) — ADR-001/002/DEC-002.
     */
    @Test
    void startWithTaskIdSendsBusinessKeyEqualToTaskIdInAllEvents() throws Exception {
        UUID taskId = UUID.randomUUID();

        HttpResponse<String> startResponse =
                post("/api/v1/processes/" + PROCESS_KEY + "/start",
                        "{\"taskId\":\"" + taskId + "\"}");
        assertThat(startResponse.statusCode()).isEqualTo(HttpStatus.ACCEPTED.value());
        String processInstanceId = objectMapper.readTree(startResponse.body())
                .get("processInstanceId").asText();
        assertThat(processInstanceId).isNotBlank();

        // Завершаем user-task, чтобы процесс завершился и опубликовался PROCESS_COMPLETED
        Task task = taskService.createTaskQuery()
                .processInstanceId(processInstanceId)
                .singleResult();
        assertThat(task).as("ожидается одна активная user-task у процесса").isNotNull();
        taskService.complete(task.getId());

        List<JsonNode> events = readEventsFor(processInstanceId);
        assertThat(events).hasSize(EXPECTED_EVENT_COUNT);

        // Во всех событиях businessKey == id доменной задачи (ADR-002)
        for (int i = 0; i < events.size(); i++) {
            JsonNode data = events.get(i).path("data");
            assertThat(data.path("businessKey").asText())
                    .as("events[%d].data.businessKey должен быть == id задачи", i)
                    .isEqualTo(taskId.toString());
            assertThat(data.path("processInstanceId").asText()).isEqualTo(processInstanceId);
        }

        // Последнее событие — PROCESS_COMPLETED (process-уровень), businessKey сохраняется
        JsonNode last = events.get(events.size() - 1);
        assertThat(last.path("data").path("eventType").asText()).isEqualTo("PROCESS_COMPLETED");
        assertThat(last.path("data").path("businessKey").asText()).isEqualTo(taskId.toString());
    }

    /**
     * AC-06/NFR-05 (обратная совместимость): {@code POST .../start} без тела →
     * {@code 202} + {@code processInstanceId}; контракт не сломан расширением.
     */
    @Test
    void startWithoutBodyReturns202Legacy() throws Exception {
        HttpResponse<String> response = post("/api/v1/processes/" + PROCESS_KEY + "/start", null);
        assertThat(response.statusCode()).isEqualTo(HttpStatus.ACCEPTED.value());
        assertThat(objectMapper.readTree(response.body()).get("processInstanceId").asText())
                .isNotBlank();
    }

    /**
     * ADR-001: невалидный {@code taskId} (не-UUID) → 400 (ошибка типа при
     * десериализации {@code StartProcessRequest}).
     */
    @Test
    void startWithInvalidTaskIdBodyReturns400() throws Exception {
        HttpResponse<String> response =
                post("/api/v1/processes/" + PROCESS_KEY + "/start", "{\"taskId\":\"not-a-uuid\"}");
        assertThat(response.statusCode()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.get("status").asInt()).isEqualTo(400);
        assertThat(body.get("message").asText()).isEqualTo("Некорректное тело запроса");
    }

    private HttpResponse<String> post(String path, String body) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(
                        URI.create("http://localhost:" + port + path))
                .header("Accept", "application/json");
        if (body == null) {
            builder.POST(HttpRequest.BodyPublishers.noBody());
        } else {
            builder.header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        }
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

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
