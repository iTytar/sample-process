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
 * AC-03/AC-04/AC-06, NFR-05; ревизия 3 — DEC-016; ревизия round-03 — DEC-015/ADR-014).
 *
 * <p>Проверяются:
 * <ul>
 *   <li>запуск с телом {@code {taskId}} → {@code 202} + {@code processInstanceId};
 *       в каждом CloudEvents-событии процесса {@code data.businessKey} == id задачи
 *       (передан как businessKey процесса и processVariable, ADR-002/DEC-002);
 *       {@code PROCESS_COMPLETED} тоже несёт {@code businessKey};</li>
 *   <li>{@code data.taskName} == имя шага {@code sampleTask} на node-уровне,
 *       {@code null} на {@code PROCESS_COMPLETED} (DEC-003); <b>поле
 *       {@code data.taskStatus} отсутствует</b> (удалено — ADR-014);</li>
 *   <li>запуск без тела → {@code 202} (обратная совместимость, NFR-05);</li>
 *   <li>невалидный {@code taskId} (не-UUID) → {@code 400} (ADR-001).</li>
 * </ul>
 *
 * <p>**DEC-015/ADR-014:** демо-процесс публикует **3 события** (после удаления узла
 * {@code setTaskStatus} — единственный шаг {@code sampleTask}: STARTED → COMPLETED →
 * PROCESS_COMPLETED).
 *
 * <p>**Ожидаемое следствие DEC-008 (TASK-012, не регрессия):** демо-шаг больше не
 * само-завершается — у процесса после старта активна user-задача {@code sampleTask}
 * (нормализованный serviceTask); шаг завершается внутри IT через новый механизм —
 * REST {@code POST .../steps/complete} (контракт: {@code step.id = "sampleTask"});
 * ожидаемый набор событий (3) и ассерты {@code businessKey}/{@code taskId} — без
 * изменений.
 *
 * <p>Механизм: {@code @SpringBootTest(webEnvironment=RANDOM_PORT)} +
 * {@code @EmbeddedKafka(partitions=1, topics={"task-events", "task-events-non-assert"})}
 * + тестовый профиль (in-memory H2); консумер —
 * {@code KafkaTestUtils}/{@code EmbeddedKafkaBroker}; REST-клиент — JDK
 * {@link HttpClient}.
 *
 * <p><b>Изоляция (DEF-001 / DEC-007, TASK-011 round-02):</b> события
 * <i>не-embedded</i> Spring-контекста (свой {@code @TestPropertySource} с
 * {@code process-engine.kafka.topic=task-events-non-assert}) уходят во второй
 * топик; тесты данного контекста читают только {@code task-events} →
 * {@code processInstanceId} из чужого контекста (независимые H2-счётчики)
 * не попадают в выборку.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EmbeddedKafka(partitions = 1, topics = {"task-events", "task-events-non-assert"})
@ActiveProfiles("test")
class ProcessStartWithTaskIdIT {

    private static final String PROCESS_KEY = "sampleProcess";
    private static final String TOPIC = "task-events";
    /** Ожидаемое число событий демо (DEC-015): sampleTask node-события + PROCESS_COMPLETED. */
    private static final int EXPECTED_EVENT_COUNT = 3;
    private static final String TASK_DEFINITION_KEY = "sampleTask";
    private static final String SAMPLE_TASK_NAME = "Sample auto task (demo)";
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
     * всех 3 событиях (в т.ч. {@code PROCESS_COMPLETED}) — ADR-001/002/DEC-002;
     * {@code data.taskName} == имя шага (node-уровень), {@code data.taskStatus} —
     * отсутствует (ADR-014, DEC-015).
     *
     * <p><b>Ожидаемое следствие DEC-008 (TASK-012, не регрессия):</b> демо-шаг
     * ждёт «закончить шаг» (userTask после нормализации); здесь {@code sampleTask}
     * завершается через новый механизм — REST {@code POST .../steps/complete}
     * (контракт: {@code step.id = "sampleTask"}). Ассерты {@code businessKey}/
     * {@code taskId} — без изменений.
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

        // DEC-008 (TASK-012): демо-шаг ждёт «закончить шаг» — у процесса активна
        // user-задача sampleTask (нормализованный serviceTask).
        org.camunda.bpm.engine.task.Task waitingTask = taskService.createTaskQuery()
                .processInstanceId(processInstanceId)
                .singleResult();
        assertThat(waitingTask)
                .as("демо-процесс после DEC-008 останавливается на sampleTask")
                .isNotNull();
        assertThat(waitingTask.getTaskDefinitionKey()).isEqualTo(TASK_DEFINITION_KEY);

        // Завершение демо-шага через новый механизм (REST «закончить шаг»)
        HttpResponse<String> completeResponse =
                post("/api/v1/processes/" + processInstanceId + "/steps/complete",
                        "{\"step\":{\"id\":\"" + TASK_DEFINITION_KEY + "\",\"name\":\""
                                + SAMPLE_TASK_NAME + "\"}}");
        assertThat(completeResponse.statusCode())
                .as("завершение демо-шага через REST должно быть успешным (204)")
                .isEqualTo(HttpStatus.NO_CONTENT.value());

        List<JsonNode> events = readEventsFor(processInstanceId);
        assertThat(events).hasSize(EXPECTED_EVENT_COUNT);

        // Во всех событиях businessKey == id доменной задачи (ADR-002)
        for (int i = 0; i < events.size(); i++) {
            JsonNode data = events.get(i).path("data");
            assertThat(data.path("businessKey").asText())
                    .as("events[%d].data.businessKey должен быть == id задачи", i)
                    .isEqualTo(taskId.toString());
            assertThat(data.path("processInstanceId").asText()).isEqualTo(processInstanceId);
            // ADR-014: поле data.taskStatus удалено из контракта события
            assertThat(data.has("taskStatus"))
                    .as("events[%d].data.taskStatus должен отсутствовать (ADR-014)", i)
                    .isFalse();
        }
        // DEC-015: node-уровень несёт имя шага, процесс-уровень — null
        for (int i = 0; i < events.size(); i++) {
            JsonNode data = events.get(i).path("data");
            String eventType = data.path("eventType").asText();
            if ("PROCESS_COMPLETED".equals(eventType)) {
                assertThat(data.path("taskName").isNull())
                        .as("PROCESS_COMPLETED: taskName == null (DEC-003)")
                        .isTrue();
            } else {
                assertThat(data.path("taskName").asText())
                        .as("events[%d].data.taskName == имя шага", i)
                        .isEqualTo(SAMPLE_TASK_NAME);
            }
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
