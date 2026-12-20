package net.tyt.process.engine.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.common.PartitionInfo;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.camunda.bpm.engine.RepositoryService;
import org.camunda.bpm.engine.RuntimeService;
import org.camunda.bpm.engine.TaskService;
import org.camunda.bpm.engine.task.Task;
import org.camunda.bpm.model.bpmn.Bpmn;
import org.camunda.bpm.model.bpmn.BpmnModelInstance;
import org.camunda.bpm.model.bpmn.instance.ExtensionElements;
import org.camunda.bpm.model.bpmn.instance.Process;
import org.camunda.bpm.model.bpmn.instance.camunda.CamundaExecutionListener;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.context.ActiveProfiles;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Интеграционный тест <b>DEC-010 (TASK-013 round-02, ADR-007)</b>: гарантия
 * process-level завершающего listener'а в нормализации деплоя
 * ({@code StepNormalizationService}).
 *
 * <ul>
 *   <li>REST-деплой модели <b>БЕЗ</b> process-level listener'ов (как модель,
 *       созданная в UI) → в хранимой модели на {@code <process>} ровно
 *       <b>один</b> {@code camunda:executionListener event="end"}
 *       {@code delegateExpression="${processCompletionListener}"}
 *       (конвенция {@code sample-process.bpmn}); шаги нормализуются
 *       ({@code serviceTask} → {@code userTask});</li>
 *   <li>повторный деплой того же XML (без listener'а) — <b>без инкремента
 *       версии</b> (нормализованные байты детерминированы, R16);</li>
 *   <li>модель, <b>уже</b> несущая вшитый listener (конвенция) → дубль НЕ
 *       добавляется (идемпотентность, ровно один);</li>
 *   <li>classpath-автодеплой демо {@code sampleProcess} (вшитый listener) —
 *       ровно один listener (идемпотентность classpath-пути);</li>
 *   <li><b>сквозной</b>: модель без вшитого listener'а: старт → шаг ждёт →
 *       «закончить шаг» (REST) → второй шаг → «закончить шаг» → в
 *       {@code task-events} публикуется <b>{@code PROCESS_COMPLETED}</b>
 *       (раньше для таких определений событие не публиковалось никогда —
 *       системный пробел, закрыт DEC-010).</li>
 * </ul>
 *
 * <p>Механизм — по конвенции TASK-012 (T-07): {@code @SpringBootTest(
 * RANDOM_PORT)} + {@code @ActiveProfiles("test")} (in-memory H2) + JDK
 * {@link HttpClient}; схема деплоится только через REST. Сквозной кейс —
 * {@code @EmbeddedKafka(partitions=1, topics={"task-events",
 * "task-events-non-assert"})} (механизм чтения — по конвенции
 * {@link StandardStepEventsIT}, в т.ч. якорь чтения до старта процесса).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EmbeddedKafka(partitions = 1, topics = {"task-events", "task-events-non-assert"})
@ActiveProfiles("test")
class ProcessCompletionListenerGuaranteeIT {

    private static final String BOUNDARY = "----opencode-tester-boundary";
    private static final String CRLF = "\r\n";

    private static final String NO_LISTENER_KEY = "itDec010NoListenerProcess";
    private static final String STEP1_ID = "dec010Step1";
    private static final String STEP1_NAME = "Шаг 1";
    private static final String STEP2_ID = "dec010Step2";
    private static final String STEP2_NAME = "Шаг 2";

    private static final String EXISTING_LISTENER_KEY = "itDec010ListenerProcess";
    private static final String EXISTING_STEP_ID = "dec010ExistingStep";
    private static final String EXISTING_STEP_NAME = "Шаг с listener'ом";

    private static final String DEMO_PROCESS_KEY = "sampleProcess";

    private static final String LISTENER_DELEGATE = "${processCompletionListener}";
    private static final String LISTENER_EVENT = "end";

    private static final String TOPIC = "task-events";
    private static final TopicPartition TASK_EVENTS_PARTITION = new TopicPartition(TOPIC, 0);
    private static final Duration READ_POLL = Duration.ofSeconds(5);
    private static final long READ_DEADLINE_MS = 60_000;
    private static final int EMPTY_POLLS_BEFORE_RESEEK = 6;

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private TaskService taskService;

    @Autowired
    private RepositoryService repositoryService;

    @Autowired
    private RuntimeService runtimeService;

    @Autowired
    private EmbeddedKafkaBroker embeddedKafkaBroker;

    private Consumer<String, String> consumer;
    private HttpClient httpClient;
    private List<JsonNode> seen;
    private Set<Long> consumedOffsets;
    private boolean reseekDone;
    private long anchorOffset;

    @BeforeEach
    void setUp() throws Exception {
        seen = new ArrayList<>();
        consumedOffsets = new HashSet<>();
        reseekDone = false;
        httpClient = HttpClient.newHttpClient();
        Map<String, Object> props = KafkaTestUtils.consumerProps(
                "dec010-group-" + UUID.randomUUID(), "false", embeddedKafkaBroker);
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        consumer = new DefaultKafkaConsumerFactory<String, String>(props).createConsumer();
        // Синхронное partitionsFor() до первого fetch — снятие client-гонки KIP-516
        // (конвенция StandardStepEventsIT, см. там подробное обоснование).
        List<PartitionInfo> parts;
        long deadline = System.currentTimeMillis() + 10_000;
        do {
            parts = consumer.partitionsFor(TOPIC);
        } while (parts.isEmpty() && System.currentTimeMillis() < deadline);
        assertThat(parts).isNotEmpty();
        consumer.assign(List.of(TASK_EVENTS_PARTITION));
        consumer.seekToEnd(List.of(TASK_EVENTS_PARTITION));
    }

    @AfterEach
    void stopConsumer() {
        if (consumer != null) {
            consumer.close(Duration.ofMillis(200));
        }
    }

    // ---------- DEC-010: listener гарантируется при REST-деплое ----------

    /**
     * DEC-010: REST-деплой модели <b>без</b> каких-либо listener'ов → 201; в
     * хранимой модели на {@code <process>} ровно <b>один</b> process-level
     * завершающий listener (конвенция {@code sample-process.bpmn}); шаг
     * нормализован в {@code userTask}; node-level listener'ов нет.
     */
    @Test
    void deployModelWithoutListenerGetsExactlyOneProcessLevelCompletionListener() throws Exception {
        HttpResponse<String> deploy = deployResource("process-completion-listener-nolistener.bpmn");
        assertThat(deploy.statusCode()).isEqualTo(HttpStatus.CREATED.value());
        JsonNode created = objectMapper.readTree(deploy.body());
        assertThat(created.get("processKey").asText()).isEqualTo(NO_LISTENER_KEY);

        String xml = getBpmnXml(NO_LISTENER_KEY);
        assertThat(xml)
                .as("serviceTask нормализован в userTask (id сохранён)")
                .contains("<userTask id=\"" + STEP1_ID + "\"");
        assertThat(xml).as("serviceTask в хранимой модели отсутствует").doesNotContain("<serviceTask");
        assertThat(countProcessLevelCompletionListeners(xml))
                .as("на <process> ровно один завершающий listener (DEC-010)")
                .isEqualTo(1);
        assertThat(countAllExecutionListeners(xml))
                .as("node-level listener'ов в модели нет — только process-level")
                .isEqualTo(1);
    }

    /**
     * DEC-010 / R16: повторный REST-деплой того же XML (без listener'а) —
     * нормализованные байты детерминированы → <b>без инкремента версии</b>
     * (enableDuplicateFiltering).
     */
    @Test
    void redeploySameModelWithoutListenerDoesNotIncrementVersion() throws Exception {
        HttpResponse<String> first = deployResource("process-completion-listener-nolistener.bpmn");
        assertThat(first.statusCode()).isEqualTo(HttpStatus.CREATED.value());
        JsonNode firstDto = objectMapper.readTree(first.body());
        int firstVersion = firstDto.get("version").asInt();
        String firstDeploymentId = firstDto.get("deploymentId").asText();

        HttpResponse<String> second = deployResource("process-completion-listener-nolistener.bpmn");
        assertThat(second.statusCode()).isEqualTo(HttpStatus.CREATED.value());
        JsonNode secondDto = objectMapper.readTree(second.body());

        assertThat(secondDto.get("version").asInt())
                .as("повторный деплой идентичного XML не создаёт новую версию (R16)")
                .isEqualTo(firstVersion);
        assertThat(secondDto.get("deploymentId").asText()).isEqualTo(firstDeploymentId);
        assertThat(repositoryService.createProcessDefinitionQuery()
                        .processDefinitionKey(NO_LISTENER_KEY).count())
                .as("в реестре одна версия определения")
                .isEqualTo(1);
    }

    /**
     * DEC-010 (идемпотентность): модель, УЖЕ несущая вшитый process-level
     * завершающий listener (конвенция) → после деплоя ровно <b>один</b>
     * listener — дубль не добавляется; шаг при этом нормализуется.
     */
    @Test
    void deployModelWithExistingListenerDoesNotDuplicate() throws Exception {
        HttpResponse<String> deploy = deployResource("process-completion-listener-existing.bpmn");
        assertThat(deploy.statusCode()).isEqualTo(HttpStatus.CREATED.value());

        String xml = getBpmnXml(EXISTING_LISTENER_KEY);
        assertThat(xml)
                .as("serviceTask нормализован в userTask")
                .contains("<userTask id=\"" + EXISTING_STEP_ID + "\"");
        assertThat(xml).doesNotContain("<serviceTask");
        assertThat(countProcessLevelCompletionListeners(xml))
                .as("вшитый listener не дублируется (ровно один)")
                .isEqualTo(1);
    }

    /**
     * DEC-010 (classpath-путь, {@code EngineDeployer}): демо
     * {@code sampleProcess} (classpath-ресурс с вшитым listener'ом) —
     * автодеплой при старте: ровно <b>один</b> process-level завершающий
     * listener (демо-схема не продублирована).
     */
    @Test
    void classpathDemoAutoDeployHasExactlyOneCompletionListener() throws Exception {
        String xml = getBpmnXml(DEMO_PROCESS_KEY);
        assertThat(countProcessLevelCompletionListeners(xml))
                .as("classpath-автодеплой: вшитый listener демо не продублирован")
                .isEqualTo(1);
    }

    // ---------- DEC-010: сквозной — PROCESS_COMPLETED для модели без listener'а ----------

    /**
     * DEC-010 (сквозной, ключевой): процесс, задеплоенный из модели <b>без</b>
     * вшитого listener'а, после завершения всех шагов публикует
     * {@code PROCESS_COMPLETED} в {@code task-events} (раньше — никогда).
     * Цепочка: старт → шаг 1 ждёт → «закончить шаг» (REST) → шаг 2 ждёт →
     * «закончить шаг» → конец. Для каждого шага — ровно один {@code STARTED}
     * и один {@code COMPLETED}; ровно один {@code PROCESS_COMPLETED}; активных
     * инстансов нет.
     */
    @Test
    void startAndCompleteStepsOfModelWithoutListenerPublishesProcessCompleted() throws Exception {
        String pi = startProcessOfNoListenerModel();

        // Инстанс остановился на шаге 1 (нормализованный serviceTask)
        Task waiting1 = taskService.createTaskQuery().processInstanceId(pi).singleResult();
        assertThat(waiting1).as("инстанс должен остановиться на шаге 1").isNotNull();
        assertThat(waiting1.getTaskDefinitionKey()).isEqualTo(STEP1_ID);

        // «Закончить шаг» (REST, контракт TASK-012)
        HttpResponse<String> complete1 = post("/api/v1/processes/" + pi + "/steps/complete",
                "{\"step\":{\"id\":\"" + STEP1_ID + "\",\"name\":\"" + STEP1_NAME + "\"}}");
        assertThat(complete1.statusCode()).isEqualTo(HttpStatus.NO_CONTENT.value());

        Task waiting2 = taskService.createTaskQuery().processInstanceId(pi).singleResult();
        assertThat(waiting2).as("после завершения шага 1 процесс на шаге 2").isNotNull();
        assertThat(waiting2.getTaskDefinitionKey()).isEqualTo(STEP2_ID);

        HttpResponse<String> complete2 = post("/api/v1/processes/" + pi + "/steps/complete",
                "{\"step\":{\"id\":\"" + STEP2_ID + "\",\"name\":\"" + STEP2_NAME + "\"}}");
        assertThat(complete2.statusCode()).isEqualTo(HttpStatus.NO_CONTENT.value());

        // PROCESS_COMPLETED — событие, которого у таких определений раньше не было (DEC-010)
        List<JsonNode> all = readEventsUpToProcessCompleted(pi);
        assertExactlyOneNodeEvent(all, STEP1_ID, "STARTED", STEP1_NAME);
        assertExactlyOneNodeEvent(all, STEP1_ID, "COMPLETED", STEP1_NAME);
        assertExactlyOneNodeEvent(all, STEP2_ID, "STARTED", STEP2_NAME);
        assertExactlyOneNodeEvent(all, STEP2_ID, "COMPLETED", STEP2_NAME);
        assertThat(taskEvents(all, "PROCESS_COMPLETED"))
                .as("PROCESS_COMPLETED опубликован ровно один раз (гарантия listener'а, DEC-010)")
                .hasSize(1);
        assertThat(runtimeService.createProcessInstanceQuery()
                        .processInstanceId(pi).count())
                .as("активных инстансов после PROCESS_COMPLETED нет")
                .isZero();
    }

    // ---------------------------------------------------------------
    // Хелперы
    // ---------------------------------------------------------------

    /**
     * Якорь чтения (конвенция StandardStepEventsIT): конец топика
     * {@code task-events} фиксируем <b>до</b> старта процесса — pi у процессов
     * разных тестовых контекстов может совпасть.
     */
    private void anchorToTopicEnd() {
        Map<TopicPartition, Long> endOffsets =
                consumer.endOffsets(List.of(TASK_EVENTS_PARTITION));
        anchorOffset = endOffsets.get(TASK_EVENTS_PARTITION);
        consumer.seek(TASK_EVENTS_PARTITION, anchorOffset);
    }

    /** REST-деплой ресурса + старт процесса → {@code processInstanceId}. */
    private String startProcessOfNoListenerModel() throws Exception {
        anchorToTopicEnd();
        HttpResponse<String> deploy = deployResource("process-completion-listener-nolistener.bpmn");
        assertThat(deploy.statusCode()).isEqualTo(HttpStatus.CREATED.value());

        HttpResponse<String> start = post("/api/v1/processes/" + NO_LISTENER_KEY + "/start");
        assertThat(start.statusCode()).isEqualTo(HttpStatus.ACCEPTED.value());
        String pi = objectMapper.readTree(start.body()).get("processInstanceId").asText();
        assertThat(pi).isNotBlank();
        return pi;
    }

    /** Число process-level завершающих listener'ов (event="end" + конвенционный
     *  delegateExpression) во всех {@code <process>} модели. */
    private long countProcessLevelCompletionListeners(String bpmnXml) throws Exception {
        BpmnModelInstance model =
                Bpmn.readModelFromStream(new ByteArrayInputStream(bpmnXml.getBytes(StandardCharsets.UTF_8)));
        long count = 0;
        for (Process process : model.getModelElementsByType(Process.class)) {
            ExtensionElements ext = process.getExtensionElements();
            if (ext == null) {
                continue;
            }
            for (CamundaExecutionListener listener
                    : ext.getChildElementsByType(CamundaExecutionListener.class)) {
                if (LISTENER_EVENT.equals(listener.getCamundaEvent())
                        && LISTENER_DELEGATE.equals(listener.getCamundaDelegateExpression())) {
                    count++;
                }
            }
        }
        return count;
    }

    /** Число ВСЕХ executionListener'ов модели (любых уровней/событий). */
    private long countAllExecutionListeners(String bpmnXml) throws Exception {
        BpmnModelInstance model =
                Bpmn.readModelFromStream(new ByteArrayInputStream(bpmnXml.getBytes(StandardCharsets.UTF_8)));
        return model.getModelElementsByType(CamundaExecutionListener.class).size();
    }

    private void assertExactlyOneNodeEvent(List<JsonNode> events, String key, String type,
                                           String expectedTaskName) {
        List<JsonNode> matching = new ArrayList<>();
        for (JsonNode event : events) {
            JsonNode data = event.path("data");
            if (key.equals(data.path("taskDefinitionKey").asText())
                    && type.equals(data.path("eventType").asText())) {
                matching.add(event);
            }
        }
        assertThat(matching).as("%s/%s должен публиковаться ровно один раз", key, type).hasSize(1);
        JsonNode data = matching.get(0).path("data");
        assertThat(data.path("taskName").asText()).isEqualTo(expectedTaskName);
        assertThat(data.path("taskDefinitionKey").asText()).isEqualTo(key);
        assertThat(data.path("processInstanceId").isTextual()).isTrue();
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

    /** Полл-цикл до {@code stopCondition} на событии данного pi (конвенция StandardStepEventsIT). */
    private boolean pollUntil(String processInstanceId, Predicate<JsonNode> stopCondition)
            throws Exception {
        long deadline = System.currentTimeMillis() + READ_DEADLINE_MS;
        int emptyPolls = 0;
        while (System.currentTimeMillis() < deadline) {
            ConsumerRecords<String, String> records =
                    KafkaTestUtils.getRecords(consumer, READ_POLL);
            if (records.isEmpty()) {
                if (++emptyPolls == EMPTY_POLLS_BEFORE_RESEEK && !reseekDone) {
                    consumer.seek(TASK_EVENTS_PARTITION, anchorOffset);
                    reseekDone = true;
                    emptyPolls = 0;
                }
                continue;
            }
            emptyPolls = 0;
            for (ConsumerRecord<String, String> record : records) {
                if (consumedOffsets.add(record.offset())) {
                    JsonNode event = objectMapper.readTree(record.value());
                    if (processInstanceId.equals(
                            event.path("data").path("processInstanceId").asText(null))) {
                        seen.add(event);
                        if (stopCondition.test(event)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    /** Читает события pi до {@code PROCESS_COMPLETED}; если событие не пришло — провал. */
    private List<JsonNode> readEventsUpToProcessCompleted(String processInstanceId) throws Exception {
        boolean stopped = pollUntil(processInstanceId, event -> "PROCESS_COMPLETED"
                .equals(event.path("data").path("eventType").asText()));
        assertThat(stopped)
                .as("PROCESS_COMPLETED должен быть опубликован для pi=" + processInstanceId
                        + " (гарантированный listener, DEC-010)")
                .isTrue();
        return new ArrayList<>(seen);
    }

    private HttpResponse<String> deployResource(String resourceName) throws Exception {
        byte[] bytes;
        try (InputStream in = new ClassPathResource("it/" + resourceName).getInputStream()) {
            bytes = in.readAllBytes();
        }
        return postMultipart("/api/v1/processes", resourceName, bytes, null);
    }

    private String getBpmnXml(String processKey) throws Exception {
        HttpResponse<String> response = get("/api/v1/processes/" + processKey + "/bpmn");
        assertThat(response.statusCode()).isEqualTo(HttpStatus.OK.value());
        return objectMapper.readTree(response.body()).get("bpmnXml").asText();
    }

    private HttpResponse<String> get(String path) throws Exception {
        return httpClient.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .GET()
                .header("Accept", "application/json")
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path) throws Exception {
        return httpClient.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .POST(HttpRequest.BodyPublishers.noBody())
                .header("Accept", "application/json")
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, String body) throws Exception {
        return httpClient.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    /** Multipart-деплой через {@code POST /api/v1/processes} (конвенция IT TASK-012). */
    private HttpResponse<String> postMultipart(String path, String filename,
                                               byte[] fileBytes, String name) throws Exception {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        if (fileBytes != null) {
            body.write(("--" + BOUNDARY + CRLF).getBytes(StandardCharsets.UTF_8));
            body.write(("Content-Disposition: form-data; name=\"file\"; filename=\""
                    + filename + "\"" + CRLF).getBytes(StandardCharsets.UTF_8));
            body.write(("Content-Type: application/octet-stream" + CRLF + CRLF)
                    .getBytes(StandardCharsets.UTF_8));
            body.write(fileBytes);
            body.write((CRLF).getBytes(StandardCharsets.UTF_8));
        }
        if (name != null) {
            body.write(("--" + BOUNDARY + CRLF).getBytes(StandardCharsets.UTF_8));
            body.write(("Content-Disposition: form-data; name=\"name\"" + CRLF + CRLF)
                    .getBytes(StandardCharsets.UTF_8));
            body.write(name.getBytes(StandardCharsets.UTF_8));
            body.write((CRLF).getBytes(StandardCharsets.UTF_8));
        }
        body.write(("--" + BOUNDARY + "--" + CRLF).getBytes(StandardCharsets.UTF_8));

        return httpClient.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .header("Content-Type", "multipart/form-data; boundary=" + BOUNDARY)
                .header("Accept", "application/json")
                .build(), HttpResponse.BodyHandlers.ofString());
    }
}
