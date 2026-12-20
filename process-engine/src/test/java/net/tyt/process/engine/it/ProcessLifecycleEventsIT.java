package net.tyt.process.engine.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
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
 * ADR-002/003, ADR-009/010, AC-03/AC-04/AC-06; ревизия 3, DEC-016; ревизия
 * round-03 — DEC-015/ADR-014).
 *
 * <p>Сценарий: {@code POST /api/v1/processes/sampleProcess/start} → 202 +
 * {@code processInstanceId}. Узел {@code setTaskStatus} и processVariable
 * {@code taskStatus} **удалены** (DEC-015/ADR-014): демо — единственный шаг
 * {@code sampleTask}.
 *
 * <p><b>Ожидаемое следствие DEC-008 (TASK-012, не регрессия):</b> демо-шаг
 * больше не само-завершается — демо нормализуется ({@code serviceTask} →
 * {@code userTask}) и ждёт «закончить шаг». Здесь {@code sampleTask}
 * завершается внутри IT через новый механизм — REST
 * {@code POST /api/v1/processes/{pi}/steps/complete} (контракт:
 * {@code step.id = "sampleTask"}), после чего процесс доходит до
 * {@code PROCESS_COMPLETED}. Публикуется
 * **ровно три** события данного {@code processInstanceId} в фиксированном
 * порядке (DEC-010/ADR-013 — глобальная публикация node-событий):
 * <ol>
 *   <li>{@code type=net.tyt.process.task.started}, {@code eventType=STARTED},
 *       {@code data.taskId=null} (node-уровень {@code sampleTask});</li>
 *   <li>{@code type=net.tyt.process.task.completed}, {@code eventType=COMPLETED},
 *       {@code data.taskId=null} (node-уровень {@code sampleTask});</li>
 *   <li>{@code type=net.tyt.process.task.process-completed},
 *       {@code eventType=PROCESS_COMPLETED}, {@code data.taskId}=null,
 *       {@code data.taskDefinitionKey}=null (process-уровень, ADR-003).</li>
 * </ol>
 *
 * <p>У каждого события проверяется CloudEvents-контракт (AC-05,
 * {@code specversion=1.0}, {@code id} — UUID, {@code source=process-engine},
 * {@code datacontenttype}=application/json, {@code data} содержит
 * {@code processInstanceId}, {@code taskDefinitionKey}, {@code eventType},
 * {@code timestamp}), **неизменный** {@code processInstanceId} во всех событиях,
 * {@code data.taskName} == имя узла на node-уровне (DEC-010) и {@code null} на
 * {@code PROCESS_COMPLETED} (DEC-003), а также **отсутствие поля
 * {@code data.taskStatus}** (удалено — ADR-014). Семантика {@code data.taskId} — по
 * двухуровневой модели (DEC-018): node — {@code null}. Событие
 * {@code PROCESS_COMPLETED} — процесс-уровневое: {@code data.taskId} и
 * {@code data.taskDefinitionKey} — {@code null} (ADR-003). Поскольку процесс
 * запущен <b>без</b> {@code taskId} (обратная совместимость),
 * {@code data.businessKey} во всех событиях — {@code null} (ADR-002).
 *
 * <p>**Семантика ожидания после DEC-008 (TASK-012):** у демо-процесса после
 * старта **есть** активная user-задача {@code sampleTask} (нормализованный
 * serviceTask, wait-state) — это проверяется явно
 * ({@code taskService.createTaskQuery()...singleResult() != null}); затем шаг
 * завершается через REST и процесс доходит до {@code PROCESS_COMPLETED}.
 *
 * <p>Механизмы: {@code @SpringBootTest(webEnvironment=RANDOM_PORT)} +
 * {@code @EmbeddedKafka(partitions=1, topics={"task-events", "task-events-non-assert"})}
 * + тестовый профиль (in-memory H2); консумер —
 * {@code KafkaTestUtils}/{@code EmbeddedKafkaBroker}. REST-клиент — JDK
 * {@link HttpClient} (Boot 4.x без {@code TestRestTemplate}).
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
class ProcessLifecycleEventsIT {

    private static final String PROCESS_KEY = "sampleProcess";
    private static final String TASK_DEFINITION_KEY = "sampleTask";
    private static final String SAMPLE_TASK_NAME = "Sample auto task (demo)";
    private static final String TOPIC = "task-events";
    private static final String SOURCE = "process-engine";
    private static final String TYPE_PREFIX = "net.tyt.process.task";
    private static final String TYPE_STARTED = TYPE_PREFIX + ".started";
    private static final String TYPE_COMPLETED = TYPE_PREFIX + ".completed";
    private static final String TYPE_PROCESS_COMPLETED = TYPE_PREFIX + ".process-completed";
    /**
     * Ожидаемое число событий демо (DEC-015/ADR-014): после удаления узла
     * {@code setTaskStatus} демо-процесс публикует {@code STARTED}/{@code COMPLETED}
     * для {@code sampleTask} (единственный шаг) + {@code PROCESS_COMPLETED} =
     * <b>3 события</b> (ранее было 5 — с {@code setTaskStatus}).
     */
    private static final int EXPECTED_EVENT_COUNT = 3;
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
     * AC-03/AC-04/AC-05 (+ часть AC-06), TASK-008 (ревизия 3 по DEC-012..DEC-017;
     * ревизия round-03 — DEC-015/ADR-014; обновление под DEC-008, TASK-012):
     * старт процесса без задачи → 202 + pi; после старта процесс <b>ожидает</b>
     * на {@code sampleTask} (userTask после нормализации, DEC-008 — активного
     * user-task теперь есть, само-завершения нет); шаг завершается через REST
     * «закончить шаг» (204); в {@code task-events} публикуются **3 события**
     * (DEC-015: только {@code sampleTask} — узел {@code setTaskStatus} и поле
     * {@code taskStatus} удалены) в порядке STARTED → COMPLETED →
     * PROCESS_COMPLETED; у каждого
     * CloudEvents-контракт v1.0.1, неизменный {@code processInstanceId}, корректная
     * двухуровневая семантика {@code data.taskId}, {@code data.businessKey} ==
     * {@code null} (запуск без задачи), {@code data.taskName} == имя шага
     * (node-уровень, DEC-010), {@code PROCESS_COMPLETED} — процесс-уровневое
     * ({@code taskId}/{@code taskDefinitionKey} = {@code null}), поле
     * {@code data.taskStatus} отсутствует.
     */
    @Test
    void startAndCompletePublishesThreeEventsInOrder() throws Exception {
        // AC-06 (часть): старт процесса
        HttpResponse<String> startResponse = post("/api/v1/processes/" + PROCESS_KEY + "/start");
        assertThat(startResponse.statusCode()).isEqualTo(HttpStatus.ACCEPTED.value());
        JsonNode startBody = objectMapper.readTree(startResponse.body());
        String processInstanceId = startBody.get("processInstanceId").asText();
        assertThat(processInstanceId).isNotBlank();

        // Ожидаемое следствие DEC-008 (TASK-012, не регрессия): демо-шаг
        // нормализован в userTask и ЖДЁТ «закончить шаг» (само-завершения нет) —
        // у процесса есть активная user-задача sampleTask.
        org.camunda.bpm.engine.task.Task waitingTask = taskService.createTaskQuery()
                .processInstanceId(processInstanceId)
                .singleResult();
        assertThat(waitingTask)
                .as("демо-процесс после DEC-008 останавливается на sampleTask (userTask после нормализации)")
                .isNotNull();
        assertThat(waitingTask.getTaskDefinitionKey()).isEqualTo(TASK_DEFINITION_KEY);

        // Завершаем демо-шаг через новый механизм (REST «закончить шаг») —
        // контракт §5.1 design рев. 2: {"step":{"id":"sampleTask","name":...}}
        HttpResponse<String> completeResponse = post("/api/v1/processes/"
                + processInstanceId + "/steps/complete",
                "{\"step\":{\"id\":\"" + TASK_DEFINITION_KEY + "\",\"name\":\""
                        + SAMPLE_TASK_NAME + "\"}}");
        assertThat(completeResponse.statusCode())
                .as("завершение демо-шага через REST должно быть успешным (204)")
                .isEqualTo(HttpStatus.NO_CONTENT.value());

        // Потребляем три события данного processInstanceId (sampleTask STARTED/COMPLETED + PROCESS_COMPLETED)
        List<JsonNode> events = readEventsFor(processInstanceId);
        assertThat(events)
                .as("ожидается ровно %d события (STARTED, COMPLETED, PROCESS_COMPLETED)",
                        EXPECTED_EVENT_COUNT)
                .hasSize(EXPECTED_EVENT_COUNT);

        // Порядок и содержание (DEC-015/ADR-014: единственный шаг sampleTask)
        assertStartedNodeEvent(events.get(0), processInstanceId, TASK_DEFINITION_KEY,
                SAMPLE_TASK_NAME);
        assertCompletedNodeEvent(events.get(1), processInstanceId, TASK_DEFINITION_KEY,
                SAMPLE_TASK_NAME);
        assertProcessCompletedEvent(events.get(2), processInstanceId);

        // Неизменный processInstanceId, businessKey=null (запуск без taskId) во всех событиях.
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
            // ADR-014: поле data.taskStatus удалено из контракта события
            assertThat(event.path("data").has("taskStatus"))
                    .as("data.taskStatus должен отсутствовать в сериализованном data (ADR-014)")
                    .isFalse();
        }
    }

    private void assertStartedNodeEvent(JsonNode event, String processInstanceId,
                                        String taskDefinitionKey, String taskName) {
        assertCloudEventEnvelope(event, TYPE_STARTED, processInstanceId, taskDefinitionKey);
        JsonNode data = event.get("data");
        // AC-05: data.eventType соответствует type
        assertThat(data.get("eventType").asText()).isEqualTo("STARTED");
        assertThat(data.get("taskDefinitionKey").asText()).isEqualTo(taskDefinitionKey);
        // DEC-010: node-уровень несёт имя шага
        assertTaskName(data, taskName);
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

    private void assertCompletedNodeEvent(JsonNode event, String processInstanceId,
                                          String taskDefinitionKey, String taskName) {
        assertCloudEventEnvelope(event, TYPE_COMPLETED, processInstanceId, taskDefinitionKey);
        JsonNode data = event.get("data");
        // AC-05: data.eventType соответствует type
        assertThat(data.get("eventType").asText()).isEqualTo("COMPLETED");
        assertThat(data.get("taskDefinitionKey").asText()).isEqualTo(taskDefinitionKey);
        assertTaskName(data, taskName);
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

    private void assertTaskName(JsonNode data, String expected) {
        JsonNode taskName = data.get("taskName");
        assertThat(taskName).as("data.taskName должен присутствовать").isNotNull();
        assertThat(taskName.isNull())
                .as("node-уровень обязан нести имя шага (DEC-010/ADR-013)")
                .isFalse();
        assertThat(taskName.asText()).isEqualTo(expected);
    }

    /**
     * {@code PROCESS_COMPLETED} — процесс-уровневое событие (ADR-003, TASK-008):
     * {@code data.taskId} и {@code data.taskDefinitionKey} — {@code null},
     * {@code subject} = {@code processInstanceId + ":null"} (taskDefinitionKey
     * отсутствует на процесс-уровне). {@code data.taskName} — {@code null}
     * (DEC-003: process-уровень имя шага не несёт). Общий CloudEvents-контракт —
     * как у остальных.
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
        // DEC-003: process-уровень имя шага не несёт → taskName = null
        assertThat(data.get("taskName").isNull())
                .as("PROCESS_COMPLETED: taskName == null (DEC-003)")
                .isTrue();
        assertTimestamp(data, "timestamp");
    }

    private void assertCloudEventEnvelope(JsonNode event, String expectedType,
                                          String processInstanceId, String taskDefinitionKey) {
        // AC-05: specversion = "1.0", id — UUID, source, type, datacontenttype, data
        assertThat(event.get("specversion").asText()).isEqualTo("1.0");
        assertThat(event.get("id").asText()).isNotBlank();
        assertThat(UUID.fromString(event.get("id").asText())).isNotNull(); // иначе исключение
        assertThat(event.get("source").asText()).isEqualTo(SOURCE);
        assertThat(event.get("type").asText()).isEqualTo(expectedType);
        assertThat(event.get("datacontenttype").asText()).isEqualTo("application/json");
        assertThat(event.get("subject").asText()).isEqualTo(processInstanceId + ":" + taskDefinitionKey);
        assertThat(event.get("data")).isNotNull();
        assertThat(event.get("data").get("processInstanceId").asText()).isEqualTo(processInstanceId);
        assertThat(event.get("data").get("taskDefinitionKey").asText()).isEqualTo(taskDefinitionKey);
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

    /** POST с JSON-телом (TASK-012: «закончить шаг»). */
    private HttpResponse<String> post(String path, String body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("http://localhost:" + port + path))
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    /**
     * Читает события из топика до тех пор, пока не соберёт три сообщения с данным
     * {@code processInstanceId} (STARTED → COMPLETED → PROCESS_COMPLETED), либо не
     * исчерпает лимит попыток (устойчиво к «остаточным» сообщениям других прогонов в
     * топике). Порядок возврата — порядок чтения.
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
