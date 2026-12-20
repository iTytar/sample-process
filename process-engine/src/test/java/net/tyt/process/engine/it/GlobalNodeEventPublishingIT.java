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
 * Интеграционный тест <b>глобальной публикации node-level событий</b> для
 * моделлер-добавленных (произвольных) task-узлов BPMN (TASK-010, T-16,
 * DEC-009/DEC-010/DEC-011, ADR-013).
 *
 * <p>Проблема DEC-009: node-level {@code STARTED}/{@code COMPLETED} публиковались
 * только на узле {@code sampleTask} — ручной {@code camunda:executionListener} в BPMN.
 * Добавленные моделлером узлы (userTask «Шаг 3» и др.) события не публиковали →
 * для них {@code STARTED}/{@code COMPLETED} с именем шага не приходили (симптом
 * «процесс остановился после шага 1»). Требование DEC-010: node-события должны
 * публиковаться <b>для всех узлов глобально</b> без ручного проставления в BPMN.
 * Механизм (ADR-013): {@code GlobalActivityNodeEventPublishingBpmnParseListener}
 * автопроставляет node-listener на все task-семантические activity-узлы.
 *
 * <p>Здесь деплоится «моделлер-добавленный» процесс {@code itGlobalNodeEventsProcess}
 * (ресурс {@code it/global-node-events-process.bpmn}), в котором <b>нет ручного
 * node-listener'а ни на одном узле</b>: два {@code serviceTask} (без какого-либо
 * {@code executionListener}) и один {@code userTask} с {@code name="Шаг 3"} (только
 * task-level {@code taskListener}). Проверяется:
 * <ul>
 *   <li>для каждого task-узла приходит ровно один node-level {@code STARTED} и
 *       ровно один {@code COMPLETED} (глобальная публикация, без пропуска узлов);</li>
 *   <li>для {@code userTask} с {@code name} → {@code data.taskName == name}
 *       («Шаг 3»), {@code data.taskDefinitionKey} заполнен;</li>
 *   <li>для {@code serviceTask} без ручного listener → событие всё равно
 *       публикуется (глобальный parse-listener), {@code taskName == name узла};</li>
 *   <li><b>отсутствие двойной публикации</b>: на каждом узле ровно один
 *       {@code STARTED}/{@code COMPLETED} (не два);</li>
 *   <li>task-уровневые ({@code TASK_CREATED}/{@code TASK_COMPLETED}) несут
 *       {@code taskName == null} (DEC-003); process-уровневое
 *       {@code PROCESS_COMPLETED} — {@code taskName == null}.</li>
 * </ul>
 *
 * <p>Дополнительно: {@code sampleProcess} (демо, после удаления узла
 * {@code setTaskStatus} — DEC-015) публикует node-события для {@code sampleTask} —
 * проверяется, что {@code sampleTask} публикует {@code STARTED}/{@code COMPLETED}
 * <b>ровно один раз</b> (T-15: ручные node-listener'ы вычищены, дублей нет).
 *
 * <p>Механизм: {@code @SpringBootTest(webEnvironment=RANDOM_PORT)} +
 * {@code @EmbeddedKafka(partitions=1, topics={"task-events", "task-events-non-assert"})}
 * + тестовый профиль (in-memory H2); консумер —
 * {@code KafkaTestUtils}/{@code EmbeddedKafkaBroker}; REST-клиент — JDK
 * {@link HttpClient}.
 *
 * <p><b>Изоляция (DEF-001 / DEC-007, TASK-011 round-02):</b> во втором топике
 * {@code task-events-non-assert} публикуются события <i>не-embedded</i>
 * Spring-контекста (общий для {@code ProcessTaskAttributesIT}/
 * {@code ProcessBpmnAndDeleteApiIT}/{@code ProcessesApiIT}/
 * {@code ProcessStartApiIT} — свой {@code @TestPropertySource} с
 * {@code process-engine.kafka.topic=task-events-non-assert}); тесты данного
 * контекста читают только {@code task-events}. Так события разных
 * Spring-контекстов (и равные {@code processInstanceId} из их независимых
 * H2-счётчиков) не смешиваются в одной выборке.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EmbeddedKafka(partitions = 1, topics = {"task-events", "task-events-non-assert"})
@ActiveProfiles("test")
class GlobalNodeEventPublishingIT {

    private static final String PROCESS_KEY = "itGlobalNodeEventsProcess";
    /** Демо-процесс для проверки отсутствия двойной публикации {@code sampleTask}. */
    private static final String DEMO_PROCESS_KEY = "sampleProcess";
    private static final String TOPIC = "task-events";
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(15);

    // task-узлы тестового процесса (моделлер-добавленные, без ручного node-listener)
    private static final String AUTO_A_KEY = "autoStepA";
    private static final String AUTO_A_NAME = "Auto step A";
    private static final String USER_STEP_KEY = "userStep3";
    private static final String USER_STEP_NAME = "Шаг 3";
    private static final String AUTO_B_KEY = "autoStepB";
    private static final String AUTO_B_NAME = "Auto step B";

    // демо-процесс
    private static final String SAMPLE_TASK_KEY = "sampleTask";
    private static final String SAMPLE_TASK_NAME = "Sample auto task (demo)";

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
     * T-16 / DEC-010 / ADR-013: для <b>всех</b> task-узлов произвольного
     * «моделлер-добавленного» BPMN публикуются node-level {@code STARTED}/
     * {@code COMPLETED} — в т.ч. для {@code serviceTask} без ручного listener
     * ({@code autoStepA}/{@code autoStepB}) и {@code userTask} ({@code userStep3}).
     * Для {@code userTask} {@code data.taskName == name} («Шаг 3») и
     * {@code data.taskDefinitionKey} заполнен; для {@code serviceTask} —
     * {@code taskName == name узла}. На каждом узле ровно один {@code STARTED} и
     * ровно один {@code COMPLETED} (двойной публикации нет).
     */
    @Test
    void publishesNodeEventsForAllModelerAddedTaskNodes() throws Exception {
        repositoryService.createDeployment()
                .addClasspathResource("it/global-node-events-process.bpmn")
                .enableDuplicateFiltering()
                .name("global-node-events (TASK-010 IT)")
                .deploy();

        HttpResponse<String> start = postStart(PROCESS_KEY);
        assertThat(start.statusCode()).isEqualTo(HttpStatus.ACCEPTED.value());
        String pi = objectMapper.readTree(start.body()).get("processInstanceId").asText();
        assertThat(pi).isNotBlank();

        // userTask «Шаг 3» — wait-state: завершаем вручную, чтобы процесс дошёл
        // до autoStepB и PROCESS_COMPLETED.
        String taskId = taskService.createTaskQuery()
                .processInstanceId(pi)
                .singleResult().getId();
        taskService.complete(taskId);

        // Собираем все события процесса (до PROCESS_COMPLETED включительно).
        List<JsonNode> events = readEventsUpToProcessCompleted(pi);
        assertThat(events)
                .as("ожидается полный набор событий процесса (6 node + 2 task + process)")
                .hasSize(9);

        // Для каждого task-узла — ровно один STARTED и один COMPLETED, с taskName.
        assertExactlyOneNodeEvent(events, AUTO_A_KEY, "STARTED", AUTO_A_NAME);
        assertExactlyOneNodeEvent(events, AUTO_A_KEY, "COMPLETED", AUTO_A_NAME);
        assertExactlyOneNodeEvent(events, USER_STEP_KEY, "STARTED", USER_STEP_NAME);
        assertExactlyOneNodeEvent(events, USER_STEP_KEY, "COMPLETED", USER_STEP_NAME);
        assertExactlyOneNodeEvent(events, AUTO_B_KEY, "STARTED", AUTO_B_NAME);
        assertExactlyOneNodeEvent(events, AUTO_B_KEY, "COMPLETED", AUTO_B_NAME);

        // userTask с name: taskDefinitionKey заполнен (DEC-002/ADR-011).
        JsonNode userStarted = firstNodeEvent(events, USER_STEP_KEY, "STARTED");
        assertThat(userStarted.path("data").path("taskDefinitionKey").asText())
                .isEqualTo(USER_STEP_KEY);
        JsonNode userCompleted = firstNodeEvent(events, USER_STEP_KEY, "COMPLETED");
        assertThat(userCompleted.path("data").path("taskDefinitionKey").asText())
                .isEqualTo(USER_STEP_KEY);

        // Только один PROCESS_COMPLETED; taskName == null (DEC-003).
        assertExactlyOneProcessCompleted(events);
        assertThat(events.stream()
                .filter(e -> "PROCESS_COMPLETED".equals(
                        e.path("data").path("eventType").asText()))
                .findFirst().orElseThrow()
                .path("data").path("taskName").isNull()).isTrue();

        // task-уровневые события несут taskName == null (DEC-003).
        assertThat(taskEvents(events, "TASK_CREATED")).hasSize(1);
        assertThat(taskEvents(events, "TASK_COMPLETED")).hasSize(1);
        assertThat(taskEvents(events, "TASK_CREATED").get(0)
                .path("data").path("taskName").isNull()).isTrue();
        assertThat(taskEvents(events, "TASK_COMPLETED").get(0)
                .path("data").path("taskName").isNull()).isTrue();
    }

    /**
     * T-15/T-16: {@code sampleTask} демо-процесса публикует node-level
     * {@code STARTED}/{@code COMPLETED} <b>ровно один раз</b> — после вычистки
     * ручных node-listener'ов из {@code sample-process.bpmn} двойной публикации
     * нет (глобальный parse-listener — единственный источник node-событий).
     * Демо-цепочка после удаления узла {@code setTaskStatus} (DEC-015) — 3 события:
     * STARTED → COMPLETED → PROCESS_COMPLETED.
     *
     * <p><b>Ожидаемое следствие DEC-008 (TASK-012, не регрессия):</b> демо-шаг
     * больше не само-завершается — демо нормализуется (serviceTask → userTask)
     * и ждёт «закончить шаг». Здесь {@code sampleTask} завершается внутри IT
     * через новый механизм — REST {@code POST .../steps/complete} (контракт:
     * {@code step.id = "sampleTask"}, {@code step.name = "Sample auto task
     * (demo)"}); ожидаемый набор событий (3) и их содержание — без изменений.
     */
    @Test
    void sampleTaskPublishesNodeEventsExactlyOnce() throws Exception {
        HttpResponse<String> start = postStart(DEMO_PROCESS_KEY);
        assertThat(start.statusCode()).isEqualTo(HttpStatus.ACCEPTED.value());
        String pi = objectMapper.readTree(start.body()).get("processInstanceId").asText();
        assertThat(pi).isNotBlank();

        // DEC-008: демо-шаг ждёт «закончить шаг» — завершаем его через новый механизм (REST)
        HttpResponse<String> complete = completeStep(pi, SAMPLE_TASK_KEY, SAMPLE_TASK_NAME);
        assertThat(complete.statusCode())
                .as("завершение демо-шага через REST должно быть успешным (204)")
                .isEqualTo(HttpStatus.NO_CONTENT.value());

        List<JsonNode> events = readEventsUpToProcessCompleted(pi);
        // Демо (DEC-015/ADR-014): sampleTask(2) + PROCESS_COMPLETED = 3 (узел setTaskStatus удалён)
        assertThat(events).hasSize(3);

        // sampleTask — ровно один STARTED и один COMPLETED (нет двойной публикации)
        assertExactlyOneNodeEvent(events, SAMPLE_TASK_KEY, "STARTED", SAMPLE_TASK_NAME);
        assertExactlyOneNodeEvent(events, SAMPLE_TASK_KEY, "COMPLETED", SAMPLE_TASK_NAME);
        // ADR-014: поле data.taskStatus удалено из контракта события
        for (JsonNode event : events) {
            assertThat(event.path("data").has("taskStatus"))
                    .as("data.taskStatus должен отсутствовать в сериализованном data (ADR-014)")
                    .isFalse();
        }
    }

    // ---------------------------------------------------------------
    // Хелперы
    // ---------------------------------------------------------------

    private void assertExactlyOneNodeEvent(List<JsonNode> events, String key, String type,
                                            String expectedTaskName) {
        List<JsonNode> matching = nodeEvents(events, key, type);
        assertThat(matching)
                .as("%s/%s должен публиковаться ровно один раз (глобальная публикация, без дублей)",
                        key, type)
                .hasSize(1);
        JsonNode data = matching.get(0).path("data");
        assertThat(data.path("taskName").asText())
                .as("%s/%s: data.taskName == имя узла", key, type)
                .isEqualTo(expectedTaskName);
        assertThat(data.path("taskDefinitionKey").asText())
                .as("%s/%s: data.taskDefinitionKey заполнен", key, type)
                .isEqualTo(key);
    }

    private JsonNode firstNodeEvent(List<JsonNode> events, String key, String type) {
        return nodeEvents(events, key, type).get(0);
    }

    private List<JsonNode> nodeEvents(List<JsonNode> events, String key, String type) {
        List<JsonNode> result = new ArrayList<>();
        for (JsonNode event : events) {
            JsonNode data = event.path("data");
            if (key.equals(data.path("taskDefinitionKey").asText())
                    && type.equals(data.path("eventType").asText())) {
                result.add(event);
            }
        }
        return result;
    }

    private List<JsonNode> taskEvents(List<JsonNode> events, String type) {
        List<JsonNode> result = new ArrayList<>();
        for (JsonNode event : events) {
            if (type.equals(event.path("data").path("eventType").asText())) {
                result.add(event);
            }
        }
        return result;
    }

    private void assertExactlyOneProcessCompleted(List<JsonNode> events) {
        assertThat(taskEvents(events, "PROCESS_COMPLETED")).hasSize(1);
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
     * Читает из топика все события данного {@code processInstanceId} по порядку —
     * до тех пор, пока не встретит {@code PROCESS_COMPLETED} (последнее событие
     * процесса). Гарантирует, что собраны <b>все</b> события, включая только
     * что опубликованное {@code PROCESS_COMPLETED}.
     */
    private List<JsonNode> readEventsUpToProcessCompleted(String processInstanceId) throws Exception {
        List<JsonNode> matching = new ArrayList<>();
        int readBatches = 0;
        boolean sawProcessCompleted = false;
        while (!sawProcessCompleted && readBatches < 120) {
            ConsumerRecords<String, String> records =
                    KafkaTestUtils.getRecords(consumer, READ_TIMEOUT);
            for (ConsumerRecord<String, String> record : records) {
                JsonNode event = objectMapper.readTree(record.value());
                if (processInstanceId.equals(
                        event.path("data").path("processInstanceId").asText(null))) {
                    matching.add(event);
                    if ("PROCESS_COMPLETED".equals(
                            event.path("data").path("eventType").asText())) {
                        sawProcessCompleted = true;
                    }
                }
            }
            readBatches++;
        }
        return matching;
    }
}
