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
import org.camunda.bpm.engine.RepositoryService;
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
 * Интеграционный тест поля {@code data.taskName} в CloudEvent движка
 * (TASK-010, T-07, AC-02, DEC-002/DEC-003/DEC-005, ADR-011).
 *
 * <p>Проверяется, что в {@code data} события:
 * <ul>
 *   <li>node-level {@code STARTED}/{@code COMPLETED} — присутствует
 *       {@code taskName} == имя BPMN-узла (для {@code sampleTask} — «Sample auto
 *       task (demo)»; DEC-010/ADR-013); для node с {@code name} это
 *       {@code name};</li>
 *   <li>{@code PROCESS_COMPLETED} (process-level) — {@code taskName == null}
 *       (DEC-003);</li>
 *   <li>{@code TASK_CREATED}/{@code TASK_COMPLETED} (task-уровень,
 *       userTask-процесс) — {@code taskName == null} (DEC-003);</li>
 *   <li>поле {@code data.taskStatus} отсутствует (удалено — ADR-014).</li>
 * </ul>
 *
 * <p>Демо-процесс {@code sampleProcess} (после удаления узла {@code setTaskStatus}
 * — DEC-015) публикует STARTED/COMPLETED (node, {@code taskId=null}) и
 * PROCESS_COMPLETED (process) — задача T-07 покрывается сквозным запуском.
 * <b>Ожидаемое следствие DEC-008 (TASK-012, не регрессия):</b> демо-шаг больше не
 * само-завершается (нормализован в userTask, ждёт «закончить шаг») — в демо-тесте
 * {@code sampleTask} завершается внутри IT через новый механизм (REST
 * {@code POST .../steps/complete}, контракт {@code step.id = "sampleTask"}).
 * Task-уровневые события ({@code TASK_*}) не публикуются
 * автоматически на service-task, поэтому для их проверки деплоится отдельный
 * {@code userTask}-процесс (ресурс {@code it/task-user-process.bpmn}) и
 * пользовательский шаг завершается через {@link TaskService}.
 *
 * <p>Механизм: {@code @SpringBootTest(webEnvironment=RANDOM_PORT)} +
 * {@code @EmbeddedKafka(partitions=1, topics={"task-events", "task-events-non-assert"})}
 * + тестовый профиль (in-memory H2); консумер —
 * {@code KafkaTestUtils}/{@code EmbeddedKafkaBroker}.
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
class TaskNameInCloudEventIT {

    private static final String PROCESS_KEY = "sampleProcess";
    private static final String USER_TASK_PROCESS_KEY = "itUserTaskProcess";
    private static final String TASK_DEFINITION_KEY = "sampleTask";
    private static final String USER_TASK_DEFINITION_KEY = "userTask";
    private static final String SAMPLE_TASK_NAME = "Sample auto task (demo)";
    private static final String TOPIC = "task-events";
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(15);
    /** node/process-событий демо (DEC-015/ADR-014): sampleTask node + PROCESS_COMPLETED. */
    private static final int EXPECTED_NODE_EVENT_COUNT = 3;

    @LocalServerPort
    private int port;

    @Autowired
    private TaskService taskService;

    @Autowired
    private RepositoryService repositoryService;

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
     * AC-02 (TASK-010): node-level {@code STARTED}/{@code COMPLETED} несут
     * {@code data.taskName} == имя узла {@code sampleTask} ("Sample auto task
     * (demo)"), process-level {@code PROCESS_COMPLETED} — {@code taskName == null}
     * (DEC-003/DEC-005, ADR-011).
     *
     * <p><b>Ожидаемое следствие DEC-008 (TASK-012, не регрессия):</b> демо-шаг
     * ждёт «закончить шаг» (userTask после нормализации); здесь {@code sampleTask}
     * завершается внутри IT через новый механизм — REST
     * {@code POST .../steps/complete} (контракт: {@code step.id = "sampleTask"}).
     * Ассерты {@code taskDefinitionKey}/{@code taskName} — без изменений (заодно
     * фиксирует симметрию контрактов §5.4 design: STARTED несёт
     * {@code taskDefinitionKey}/{@code taskName}, «закончить шаг» —
     * {@code step.id}/{@code step.name} с теми же значениями).
     */
    @Test
    void nodeLevelEventsCarryTaskNameAndProcessCompletedIsNull() throws Exception {
        HttpResponse<String> start = postStart(PROCESS_KEY);
        assertThat(start.statusCode()).isEqualTo(HttpStatus.ACCEPTED.value());
        String processInstanceId = objectMapper.readTree(start.body())
                .get("processInstanceId").asText();
        assertThat(processInstanceId).isNotBlank();

        // DEC-008: демо-шаг ждёт «закончить шаг» — завершаем через новый механизм (REST)
        HttpResponse<String> complete = completeStep(processInstanceId,
                TASK_DEFINITION_KEY, SAMPLE_TASK_NAME);
        assertThat(complete.statusCode())
                .as("завершение демо-шага через REST должно быть успешным (204)")
                .isEqualTo(HttpStatus.NO_CONTENT.value());

        List<JsonNode> events = readEventsFor(processInstanceId);
        assertThat(events).hasSize(EXPECTED_NODE_EVENT_COUNT);

        // node-level STARTED(sampleTask) → taskName == имя узла (DEC-010/ADR-013)
        JsonNode started = events.get(0);
        assertThat(started.path("data").path("eventType").asText()).isEqualTo("STARTED");
        assertThat(started.path("data").path("taskDefinitionKey").asText())
                .isEqualTo(TASK_DEFINITION_KEY);
        assertTaskName(started, SAMPLE_TASK_NAME);

        // node-level COMPLETED(sampleTask) → taskName == имя узла
        JsonNode completed = events.get(1);
        assertThat(completed.path("data").path("eventType").asText()).isEqualTo("COMPLETED");
        assertThat(completed.path("data").path("taskDefinitionKey").asText())
                .isEqualTo(TASK_DEFINITION_KEY);
        assertTaskName(completed, SAMPLE_TASK_NAME);

        // process-level PROCESS_COMPLETED → taskName == null (DEC-003)
        JsonNode processCompleted = events.get(2);
        assertThat(processCompleted.path("data").path("eventType").asText())
                .isEqualTo("PROCESS_COMPLETED");
        assertThat(processCompleted.path("data").path("taskDefinitionKey").isNull()).isTrue();
        assertTaskNameNull(processCompleted);

        // ADR-014: поле data.taskStatus удалено из контракта события
        for (JsonNode event : events) {
            assertThat(event.path("data").has("taskStatus"))
                    .as("data.taskStatus должен отсутствовать в сериализованном data (ADR-014)")
                    .isFalse();
        }
    }

    /**
     * AC-02 (TASK-010, DEC-003): task-уровневые {@code TASK_CREATED}/
     * {@code TASK_COMPLETED} несут {@code data.taskName == null} (имя шага только
     * для node-level). Покрывается userTask-процессом, деплоимым в тесте, и
     * завершением пользовательского шага через {@link TaskService}.
     */
    @Test
    void taskLevelEventsHaveNullTaskName() throws Exception {
        deployUserTaskProcess();

        HttpResponse<String> start = postStart(USER_TASK_PROCESS_KEY);
        assertThat(start.statusCode()).isEqualTo(HttpStatus.ACCEPTED.value());
        String processInstanceId = objectMapper.readTree(start.body())
                .get("processInstanceId").asText();
        assertThat(processInstanceId).isNotBlank();

        // Завершаем пользовательский шаг → TASK_CREATED создан при старте,
        // TASK_COMPLETED при complete
        String taskId = taskService.createTaskQuery()
                .processInstanceId(processInstanceId)
                .singleResult().getId();
        taskService.complete(taskId);

        List<JsonNode> taskEvents = readAllTaskEvents(processInstanceId);
        List<JsonNode> created = filterByType(taskEvents, "TASK_CREATED");
        List<JsonNode> completed = filterByType(taskEvents, "TASK_COMPLETED");
        assertThat(created).as("ожидается одно TASK_CREATED").hasSize(1);
        assertThat(completed).as("ожидается одно TASK_COMPLETED").hasSize(1);

        assertThat(created.get(0).path("data").path("taskDefinitionKey").asText())
                .isEqualTo(USER_TASK_DEFINITION_KEY);
        assertTaskNameNull(created.get(0));

        assertThat(completed.get(0).path("data").path("taskDefinitionKey").asText())
                .isEqualTo(USER_TASK_DEFINITION_KEY);
        assertTaskNameNull(completed.get(0));
    }

    // ---------------------------------------------------------------
    // Хелперы
    // ---------------------------------------------------------------

    private void assertTaskName(JsonNode event, String expected) {
        JsonNode taskName = event.path("data").path("taskName");
        assertThat(taskName).as("data.taskName должен присутствовать").isNotNull();
        assertThat(taskName.isNull())
                .as("data.taskName для node-level не должен быть null")
                .isFalse();
        assertThat(taskName.asText()).isEqualTo(expected);
    }

    private void assertTaskNameNull(JsonNode event) {
        JsonNode taskName = event.path("data").path("taskName");
        assertThat(taskName)
                .as("data.taskName должен присутствовать в data (поле сериализовано)")
                .isNotNull();
        assertThat(taskName.isNull())
                .as("data.taskName для не-node-уровня должен быть null (DEC-003)")
                .isTrue();
    }

    private void deployUserTaskProcess() {
        repositoryService.createDeployment()
                .addClasspathResource("it/task-user-process.bpmn")
                .enableDuplicateFiltering()
                .name("task-user-process (TASK-010 IT)")
                .deploy();
    }

    private List<JsonNode> filterByType(List<JsonNode> events, String eventType) {
        List<JsonNode> result = new ArrayList<>();
        for (JsonNode event : events) {
            if (eventType.equals(event.path("data").path("eventType").asText())) {
                result.add(event);
            }
        }
        return result;
    }

    private HttpResponse<String> postStart(String processKey) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("http://localhost:" + port + "/api/v1/processes/"
                                + processKey + "/start"))
                .POST(HttpRequest.BodyPublishers.noBody())
                .header("Accept", "application/json")
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    /**
     * «Закончить шаг» через REST (TASK-012, контракт §5.1 design рев. 2):
     * {@code POST /api/v1/processes/{pi}/steps/complete} с телом
     * {@code {"step":{"id","name"}}} → 204.
     */
    private HttpResponse<String> completeStep(String processInstanceId, String stepId,
                                              String stepName) throws Exception {
        String body = "{\"step\":{\"id\":\"" + stepId + "\",\"name\":\"" + stepName + "\"}}";
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("http://localhost:" + port + "/api/v1/processes/"
                                + processInstanceId + "/steps/complete"))
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    /**
     * Читает события из топика, пока не соберёт три сообщения с данным
     * {@code processInstanceId} (node-демо цепочка: STARTED → COMPLETED →
     * PROCESS_COMPLETED).
     */
    private List<JsonNode> readEventsFor(String processInstanceId) throws Exception {
        List<JsonNode> matching = new ArrayList<>();
        int readBatches = 0;
        while (matching.size() < EXPECTED_NODE_EVENT_COUNT && readBatches < 60) {
            ConsumerRecords<String, String> records =
                    KafkaTestUtils.getRecords(consumer, READ_TIMEOUT);
            for (ConsumerRecord<String, String> record : records) {
                JsonNode event = objectMapper.readTree(record.value());
                if (processInstanceId.equals(
                        event.path("data").path("processInstanceId").asText(null))) {
                    matching.add(event);
                }
            }
            readBatches++;
        }
        return matching;
    }

    /**
     * Читает все события (в т.ч. task-уровневые) для данного
     * {@code processInstanceId} — до тех пор, пока не увидит <b>оба</b> события
     * {@code TASK_*} (create + complete), либо не исчерпает лимит попыток.
     *
     * <p>Условие выхода — не «набрано 2 события данного pi» (такие события могут
     * быть и node-level {@code STARTED}/{@code COMPLETED} того же инстанса, и
     * ранний выход «опережал» асинхронную доставку {@code TASK_COMPLETED} из
     * буфера Kafka-продюсера), а именно «увидены и {@code TASK_CREATED}, и
     * {@code TASK_COMPLETED}» (фикс гонки чтения, TASK-011 round-02).
     */
    private List<JsonNode> readAllTaskEvents(String processInstanceId) throws Exception {
        List<JsonNode> matching = new ArrayList<>();
        int readBatches = 0;
        boolean sawCreated = false;
        boolean sawCompleted = false;
        while ((!sawCreated || !sawCompleted) && readBatches < 60) {
            ConsumerRecords<String, String> records =
                    KafkaTestUtils.getRecords(consumer, READ_TIMEOUT);
            for (ConsumerRecord<String, String> record : records) {
                JsonNode event = objectMapper.readTree(record.value());
                if (processInstanceId.equals(
                        event.path("data").path("processInstanceId").asText(null))) {
                    matching.add(event);
                    String eventType = event.path("data").path("eventType").asText();
                    if ("TASK_CREATED".equals(eventType)) {
                        sawCreated = true;
                    }
                    if ("TASK_COMPLETED".equals(eventType)) {
                        sawCompleted = true;
                    }
                }
            }
            readBatches++;
        }
        return matching;
    }
}
