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
import org.camunda.bpm.model.bpmn.instance.BusinessRuleTask;
import org.camunda.bpm.model.bpmn.instance.ExtensionElements;
import org.camunda.bpm.model.bpmn.instance.ManualTask;
import org.camunda.bpm.model.bpmn.instance.Process;
import org.camunda.bpm.model.bpmn.instance.ReceiveTask;
import org.camunda.bpm.model.bpmn.instance.ScriptTask;
import org.camunda.bpm.model.bpmn.instance.SendTask;
import org.camunda.bpm.model.bpmn.instance.ServiceTask;
import org.camunda.bpm.model.bpmn.instance.UserTask;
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
 * Интеграционный тест <b>DEC-011 (TASK-013 round-03, ADR-008, T-11)</b>:
 * «каждый шаг останавливается и ожидает продолжения по клику» — нормализация
 * деплоя конвертирует в {@code userTask} (wait-state) ВСЕ task-узлы, кроме
 * {@code userTask}: plain {@code task} (палитра bpmn.io), {@code serviceTask}
 * (нерегрессия TASK-012), {@code scriptTask}, {@code businessRuleTask},
 * {@code sendTask}, {@code manualTask}, {@code receiveTask}.
 *
 * <ul>
 *   <li>модель со смешанными типами → все кроме {@code userTask} —
 *       {@code userTask} (id/name/documentation сохранены;
 *       camunda-реализации, {@code script}/{@code implementation}/
 *       {@code messageRef} — отсутствуют); {@code userTask} — intact;</li>
 *   <li><b>сквозной</b>: каждый шаг любого типа ждёт «закончить шаг»
 *       (task активен, {@code taskDefinitionKey} == id узла) →
 *       {@code steps/complete} → следующий → в конце ровно 1
 *       {@code PROCESS_COMPLETED}, активных инстансов 0;</li>
 *   <li>plain {@code task} (кейс пользователя) — <b>не автозавершается</b>:
 *       после старта шаг активен и спустя интервал (до round-03 проскакивал
 *       started→completed за миллисекунды);</li>
 *   <li>редеплой конвертируемой модели (без {@code <documentation>}) — без
 *       инкремента версии (детерминизм нормализованных байтов, R16; модели
 *       с documentation — см. DEF-001 round-03);</li>
 *   <li>модель только из {@code userTask} + listener'ы → <b>исходные байты</b>
 *       без пересериализации (расширенная идемпотентность, ADR-008 п.4):
 *       {@code GET .../bpmn} == исходный XML, redeploy — без новой версии.</li>
 * </ul>
 *
 * <p>Механизм — по конвенции TASK-012/round-02: {@code @SpringBootTest(
 * RANDOM_PORT)} + {@code @ActiveProfiles("test")} (in-memory H2) + JDK
 * {@link HttpClient}; схема деплоится только через REST. Сквозной кейс —
 * {@code @EmbeddedKafka(partitions=1, topics={"task-events",
 * "task-events-non-assert"})} (механизм чтения — по конвенции
 * {@link StandardStepEventsIT}, в т.ч. якорь чтения до старта процесса).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EmbeddedKafka(partitions = 1, topics = {"task-events", "task-events-non-assert"})
@ActiveProfiles("test")
class AllTaskTypesWaitStateIT {

    private static final String BOUNDARY = "----opencode-tester-boundary";
    private static final String CRLF = "\r\n";

    private static final String MIXED_KEY = "itAllTaskTypesProcess";
    /** Шаги смешанной модели в порядке процесса: id → имя. */
    private static final List<String[]> MIXED_STEPS = List.of(
            new String[]{"plainTask", "Plain шаг"},
            new String[]{"scriptStep", "Script шаг"},
            new String[]{"ruleStep", "Rule шаг"},
            new String[]{"sendStep", "Send шаг"},
            new String[]{"manualStep", "Manual шаг"},
            new String[]{"receiveStep", "Receive шаг"},
            new String[]{"serviceStep", "Service шаг"},
            new String[]{"userStep", "User шаг"});

    private static final String PLAIN_KEY = "itPlainTaskProcess";
    private static final String PLAIN_STEP_ID = "plainStep";
    private static final String PLAIN_STEP_NAME = "Plain шаг (палитра)";

    private static final String USER_ONLY_KEY = "itUserTaskOnlyProcess";

    private static final String LISTENER_DELEGATE = "${processCompletionListener}";
    private static final String LISTENER_EVENT = "end";

    private static final String TOPIC = "task-events";
    private static final TopicPartition TASK_EVENTS_PARTITION = new TopicPartition(TOPIC, 0);
    private static final Duration READ_POLL = Duration.ofSeconds(5);
    private static final long READ_DEADLINE_MS = 60_000;
    private static final int EMPTY_POLLS_BEFORE_RESEEK = 6;
    /** Интервал «доказательства ожидания»: plain task автозавершается мгновенно
     *  (старое поведение) — 2 с достаточно, чтобы автозавершение проявилось,
     *  если бы было. */
    private static final long WAIT_PROOF_MS = 2_000;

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
                "all-types-group-" + UUID.randomUUID(), "false", embeddedKafkaBroker);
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

    // ---------- DEC-011: нормализация ВСЕХ task-типов ----------

    /**
     * DEC-011: REST-деплой модели со ВСЕМИ task-типами → 201; в хранимой
     * модели ВСЕ узлы, кроме {@code userTask}, — {@code userTask} (id/name/
     * documentation сохранены); camunda-реализации, {@code script},
     * {@code implementation}, {@code messageRef} — отсутствуют;
     * {@code userTask} — intact (documentation сохранена); process-level
     * завершающий listener — ровно 1 (ADR-007).
     */
    @Test
    void deployMixedTaskTypesConvertsAllToUserTaskAndStripsImplementationAttributes()
            throws Exception {
        HttpResponse<String> deploy = deployResource("all-task-types-process.bpmn");
        assertThat(deploy.statusCode()).isEqualTo(HttpStatus.CREATED.value());
        JsonNode created = objectMapper.readTree(deploy.body());
        assertThat(created.get("processKey").asText()).isEqualTo(MIXED_KEY);

        String xml = getBpmnXml(MIXED_KEY);

        // Текстовые проверки: специализированные типы/атрибуты отсутствуют
        assertThat(xml).as("plain task сконвертирован").contains("<userTask id=\"plainTask\"");
        assertThat(xml).as("id шага сохранён").contains("name=\"Plain шаг\"");
        assertThat(xml).as("documentation сохранён (ADR-008 п.2)")
                .contains("Doc plain");
        assertThat(xml).doesNotContain("<task id=");
        assertThat(xml).doesNotContain("<serviceTask");
        assertThat(xml).doesNotContain("<scriptTask");
        assertThat(xml).doesNotContain("<businessRuleTask");
        assertThat(xml).doesNotContain("<sendTask");
        assertThat(xml).doesNotContain("<manualTask");
        assertThat(xml).doesNotContain("<receiveTask");
        // Специфичные атрибуты/реализации НЕ перенесены на сконвертированные
        // узлы (правило DEC-001). Примечание: нативный userTask (intact) в
        // сериализации moddle несёт атрибут по умолчанию
        // implementation="##unspecified" — претензия только к специфичным
        // значениям конвертируемых узлов (DMN/script/messageRef/class).
        assertThat(xml).doesNotContain("scriptFormat");
        assertThat(xml).doesNotContain("dec011-script");
        assertThat(xml).doesNotContain("implementation=\"DMN\"");
        assertThat(xml).doesNotContain("messageRef=");
        assertThat(xml).doesNotContain("NoOpTestDelegate");
        // userTask intact (documentation сохранена)
        assertThat(xml).contains("name=\"User шаг\"");
        assertThat(xml).contains("Doc user");
        // listener гарантирован (ADR-007, round-02 — нерегрессия)
        assertThat(countProcessLevelCompletionListeners(xml)).isEqualTo(1);

        // Структурные проверки (moddle): ровно 8 userTask, non-userTask task-узлов нет
        BpmnModelInstance model =
                Bpmn.readModelFromStream(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        List<UserTask> userTasks = new ArrayList<>(model.getModelElementsByType(UserTask.class));
        assertThat(userTasks.size())
                .as("все 8 шагов — userTask (7 сконвертировано + 1 нативный)")
                .isEqualTo(8);
        Set<String> ids = userTasks.stream().map(UserTask::getId).collect(java.util.stream.Collectors.toSet());
        for (String[] step : MIXED_STEPS) {
            assertThat(ids).as("id шага %s сохранён", step[0]).contains(step[0]);
        }
        assertThat(model.getModelElementsByType(ServiceTask.class)).isEmpty();
        assertThat(model.getModelElementsByType(ScriptTask.class)).isEmpty();
        assertThat(model.getModelElementsByType(BusinessRuleTask.class)).isEmpty();
        assertThat(model.getModelElementsByType(SendTask.class)).isEmpty();
        assertThat(model.getModelElementsByType(ManualTask.class)).isEmpty();
        assertThat(model.getModelElementsByType(ReceiveTask.class)).isEmpty();
    }

    // ---------- DEC-011: сквозной — каждый шаг любого типа ждёт клик ----------

    /**
     * DEC-011 (сквозной, ключевой): процесс со смешанными типами — <b>каждый</b>
     * шаг по очереди (plain task → script → rule → send → manual → receive →
     * service → user) <b>ожидает</b> (task активен, taskDefinitionKey == id
     * узла, автозавершения нет) и продолжается только по
     * {@code steps/complete} (204). В конце — ровно 1 {@code PROCESS_COMPLETED}
     * (ADR-007) + по STARTED/COMPLETED на каждый шаг, активных инстансов 0.
     */
    @Test
    void everyStepOfAnyTaskTypeWaitsForCompletionUntilProcessEnds() throws Exception {
        String pi = startProcessOfMixedModel();

        for (String[] step : MIXED_STEPS) {
            String stepId = step[0];
            String stepName = step[1];

            Task waiting = taskService.createTaskQuery().processInstanceId(pi).singleResult();
            assertThat(waiting)
                    .as("процесс должен остановиться на шаге %s (тип любого значения — wait-state)", stepId)
                    .isNotNull();
            assertThat(waiting.getTaskDefinitionKey())
                    .as("активная tasklist-задача — шаг %s", stepId).isEqualTo(stepId);

            HttpResponse<String> complete = post("/api/v1/processes/" + pi + "/steps/complete",
                    "{\"step\":{\"id\":\"" + stepId + "\",\"name\":\"" + stepName + "\"}}");
            assertThat(complete.statusCode())
                    .as("закончить шаг %s (204)", stepId).isEqualTo(HttpStatus.NO_CONTENT.value());
        }

        // PROCESS_COMPLETED — ровно 1; node-события — по STARTED/COMPLETED на каждый шаг
        List<JsonNode> all = readEventsUpToProcessCompleted(pi);
        for (String[] step : MIXED_STEPS) {
            assertExactlyOneNodeEvent(all, step[0], "STARTED", step[1]);
            assertExactlyOneNodeEvent(all, step[0], "COMPLETED", step[1]);
        }
        assertThat(taskEvents(all, "PROCESS_COMPLETED"))
                .as("PROCESS_COMPLETED опубликован ровно один раз")
                .hasSize(1);
        assertThat(runtimeService.createProcessInstanceQuery()
                        .processInstanceId(pi).count())
                .as("активных инстансов после PROCESS_COMPLETED нет")
                .isZero();
    }

    /**
     * DEC-011 (кейс пользователя): plain {@code task} (палитра bpmn.io)
     * <b>не автозавершается</b>: после старта задача активна на шаге, и спустя
     * интервал (до round-03 plain task проскакивал started→completed за
     * миллисекунды) всё ещё активна; «закончить шаг» (204) → процесс доходит
     * до конца (PROCESS_COMPLETED).
     */
    @Test
    void plainTaskStepWaitsInsteadOfAutoCompleting() throws Exception {
        String pi = startProcessOfPlainModel();

        Task waiting = taskService.createTaskQuery().processInstanceId(pi).singleResult();
        assertThat(waiting).as("plain task должен остановиться (wait-state)").isNotNull();
        assertThat(waiting.getTaskDefinitionKey()).isEqualTo(PLAIN_STEP_ID);
        assertThat(waiting.getName()).isEqualTo(PLAIN_STEP_NAME);

        // Доказательство ожидания: plain task автозавершается мгновенно —
        // если бы конверсии не было, инстанс уже был бы завершён.
        Thread.sleep(WAIT_PROOF_MS);
        Task stillWaiting = taskService.createTaskQuery().processInstanceId(pi).singleResult();
        assertThat(stillWaiting)
                .as("спустя %d мс plain task ВСЁ ЕЩЕ ожидает (автозавершения нет, DEC-011)",
                        WAIT_PROOF_MS)
                .isNotNull();
        assertThat(stillWaiting.getTaskDefinitionKey()).isEqualTo(PLAIN_STEP_ID);

        HttpResponse<String> complete = post("/api/v1/processes/" + pi + "/steps/complete",
                "{\"step\":{\"id\":\"" + PLAIN_STEP_ID + "\",\"name\":\"" + PLAIN_STEP_NAME + "\"}}");
        assertThat(complete.statusCode()).isEqualTo(HttpStatus.NO_CONTENT.value());

        List<JsonNode> all = readEventsUpToProcessCompleted(pi);
        assertExactlyOneNodeEvent(all, PLAIN_STEP_ID, "STARTED", PLAIN_STEP_NAME);
        assertExactlyOneNodeEvent(all, PLAIN_STEP_ID, "COMPLETED", PLAIN_STEP_NAME);
        assertThat(taskEvents(all, "PROCESS_COMPLETED")).hasSize(1);
        assertThat(runtimeService.createProcessInstanceQuery()
                        .processInstanceId(pi).count())
                .as("инстанс завершён после «закончить шаг»")
                .isZero();
    }

    // ---------- Идемпотентность / нерегрессия ----------

    /**
     * DEC-011 / R16: повторный REST-деплой конвертируемой модели (plain
     * {@code task}, без {@code <documentation>} — см. DEF-001 round-03: модели
     * с documentation без id дают недетерминированные байты) — нормализованные
     * байты детерминированы → <b>без инкремента версии</b>
     * (enableDuplicateFiltering). Деплой в этом тесте — второй для модели
     * (первый — в {@link #plainTaskStepWaitsInsteadOfAutoCompleting}): в
     * реестре ровно одна версия.
     */
    @Test
    void redeployConvertedModelDoesNotIncrementVersion() throws Exception {
        HttpResponse<String> first = deployResource("plain-task-process.bpmn");
        assertThat(first.statusCode()).isEqualTo(HttpStatus.CREATED.value());
        JsonNode firstDto = objectMapper.readTree(first.body());

        HttpResponse<String> second = deployResource("plain-task-process.bpmn");
        assertThat(second.statusCode()).isEqualTo(HttpStatus.CREATED.value());
        JsonNode secondDto = objectMapper.readTree(second.body());

        assertThat(secondDto.get("version").asInt())
                .as("повторный деплой не создаёт новую версию (R16)")
                .isEqualTo(firstDto.get("version").asInt());
        assertThat(secondDto.get("deploymentId").asText())
                .isEqualTo(firstDto.get("deploymentId").asText());
        assertThat(repositoryService.createProcessDefinitionQuery()
                        .processDefinitionKey(PLAIN_KEY).count())
                .as("в реестре одна версия определения")
                .isEqualTo(1);
    }

    /**
     * DEC-011 / ADR-008 п.4 (расширенная байтовая идемпотентность): модель
     * <b>без</b> task-узлов, требующих конверсии (только {@code userTask}),
     * <b>и</b> со всеми process-level listener'ами → исходные байты без
     * пересериализации: {@code GET .../bpmn} == исходный XML; userTask intact
     * (id/name); ровно 1 listener; redeploy — без новой версии.
     */
    @Test
    void userTaskOnlyModelWithListenerKeepsOriginalBytes() throws Exception {
        String originalXml = new String(readResource("user-task-only-listener.bpmn"),
                StandardCharsets.UTF_8);

        HttpResponse<String> first = deployResource("user-task-only-listener.bpmn");
        assertThat(first.statusCode()).isEqualTo(HttpStatus.CREATED.value());
        JsonNode firstDto = objectMapper.readTree(first.body());

        String storedXml = getBpmnXml(USER_ONLY_KEY);
        assertThat(storedXml)
                .as("без конвертируемых task-узлов и со listener'ами — исходные байты (ADR-008 п.4)")
                .isEqualTo(originalXml);
        assertThat(storedXml).contains("<userTask id=\"utStep\"");
        assertThat(countProcessLevelCompletionListeners(storedXml))
                .as("listener не дублируется").isEqualTo(1);

        HttpResponse<String> second = deployResource("user-task-only-listener.bpmn");
        assertThat(second.statusCode()).isEqualTo(HttpStatus.CREATED.value());
        JsonNode secondDto = objectMapper.readTree(second.body());
        assertThat(secondDto.get("version").asInt())
                .as("идемпотентный деплой — без новой версии")
                .isEqualTo(firstDto.get("version").asInt());
    }

    // ---------------------------------------------------------------
    // Хелперы
    // ---------------------------------------------------------------

    /** Якорь чтения (конвенция StandardStepEventsIT): конец топика ДО старта процесса. */
    private void anchorToTopicEnd() {
        Map<TopicPartition, Long> endOffsets =
                consumer.endOffsets(List.of(TASK_EVENTS_PARTITION));
        anchorOffset = endOffsets.get(TASK_EVENTS_PARTITION);
        consumer.seek(TASK_EVENTS_PARTITION, anchorOffset);
    }

    /** REST-деплой mixed-модели + старт → {@code processInstanceId}. */
    private String startProcessOfMixedModel() throws Exception {
        return startProcessOf("all-task-types-process.bpmn", MIXED_KEY);
    }

    /** REST-деплой plain-task-модели + старт → {@code processInstanceId}. */
    private String startProcessOfPlainModel() throws Exception {
        return startProcessOf("plain-task-process.bpmn", PLAIN_KEY);
    }

    private String startProcessOf(String resource, String processKey) throws Exception {
        anchorToTopicEnd();
        HttpResponse<String> deploy = deployResource(resource);
        assertThat(deploy.statusCode()).isEqualTo(HttpStatus.CREATED.value());

        HttpResponse<String> start = post("/api/v1/processes/" + processKey + "/start");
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
                .as("PROCESS_COMPLETED должен быть опубликован для pi=" + processInstanceId)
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

    private byte[] readResource(String resourceName) throws Exception {
        try (InputStream in = new ClassPathResource("it/" + resourceName).getInputStream()) {
            return in.readAllBytes();
        }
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
