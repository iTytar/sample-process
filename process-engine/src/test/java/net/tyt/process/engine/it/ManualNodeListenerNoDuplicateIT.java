package net.tyt.process.engine.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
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
 * Интеграционный тест <b>«ровно одно node-событие на узел»</b> для фикса двойной
 * публикации (TASK-010, developer round-05, риск №6 ADR-013 / DEC-013).
 *
 * <p>Сценарий дубликата из {@code 00-devops/round-03/diagnostics.md} §5: во внешне
 * задеплоенной модели (например {@code user-v5-process.bpmn}) на узле остался <b>ручной
 * {@code camunda:executionListener delegateExpression="${taskEventPublishingListener}"}
 * (start/end)</b>. До фикса глобальный
 * {@code GlobalActivityNodeEventPublishingBpmnParseListener} добавлял СВОЙ слушатель
 * поверх ручного (проверка по тождеству {@code List.contains(bean)} «пропускала»
 * Camunda-обёртку {@code DelegateExpressionExecutionListener}) → узел публиковал
 * {@code STARTED}/{@code COMPLETED} <b>дважды</b>.
 *
 * <p>Фикс round-05: {@code hasTaskEventPublishingListener} распознаёт уже
 * присутствующего ручного публикующего слушателя (как по тождеству с бинком, так и по
 * тексту delegate-выражения {@code ${bean}}/{@code #{bean}}/голое имя) и <b>не</b>
 * добавляет повторно. Здесь деплоится процесс {@code itManualNodeListenerProcess}
 * (ресурс {@code it/manual-node-listener-process.bpmn}), где:
 * <ul>
 *   <li>{@code manualStepA} (serviceTask) — <b>с ручным</b> node-listener'ом на
 *       {@code start}/{@code end} (имитация остатка в задеплоенной модели);</li>
 *   <li>{@code globalStepB} (serviceTask) — <b>без ручного</b> node-listener'а
 *       (глобальный parse-listener автопроставляет сам).</li>
 * </ul>
 * Проверяется, что для <b>обоих</b> узлов node-level {@code STARTED}/{@code COMPLETED}
 * публикуются <b>ровно один раз</b> (итоговый счётчик одинаковых событий на узел == 1),
 * с корректным {@code data.taskName} и {@code data.taskDefinitionKey}, а
 * {@code PROCESS_COMPLETED} — единственное завершающее событие.
 *
 * <p>Механизм идентичен {@link GlobalNodeEventPublishingIT}: {@code @SpringBootTest}
 * (RANDOM_PORT) + {@code @EmbeddedKafka(partitions=1, topics={"task-events",
 * "task-events-non-assert"})} + тестовый профиль (in-memory H2); консумер —
 * {@code KafkaTestUtils}; REST-клиент — JDK {@link HttpClient}.
 *
 * <p><b>Изоляция (DEF-001 / DEC-007, TASK-011 round-02):</b> события
 * <i>не-embedded</i> Spring-контекста (свой {@code @TestPropertySource} с
 * {@code process-engine.kafka.topic=task-events-non-assert}) уходят во второй
 * топик; тесты данного контекста читают только {@code task-events}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EmbeddedKafka(partitions = 1, topics = {"task-events", "task-events-non-assert"})
@ActiveProfiles("test")
class ManualNodeListenerNoDuplicateIT {

    private static final String PROCESS_KEY = "itManualNodeListenerProcess";
    private static final String TOPIC = "task-events";
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(15);

    private static final String MANUAL_STEP_KEY = "manualStepA";
    private static final String MANUAL_STEP_NAME = "Manual step A";
    private static final String GLOBAL_STEP_KEY = "globalStepB";
    private static final String GLOBAL_STEP_NAME = "Global step B";

    @LocalServerPort
    private int port;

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
     * Риск №6 ADR-013 (developer round-05): узел <b>с ручным</b>
     * {@code camunda:executionListener} (имитация задеплоенной модели с остатком) должен
     * публиковать node {@code STARTED}/{@code COMPLETED} <b>ровно один раз</b> — фикс
     * распознаёт ручного публикующего слушателя и не добавляет глобальный повторно.
     * Узел <b>без ручного</b> node-listener'а — публикует один раз за счёт глобального
     * parse-listener'а. Итоговый счётчик одинаковых node-событий на узел == 1.
     */
    @Test
    void manualAndGlobalNodesPublishExactlyOnce() throws Exception {
        repositoryService.createDeployment()
                .addClasspathResource("it/manual-node-listener-process.bpmn")
                .enableDuplicateFiltering()
                .name("manual-node-listener (TASK-010 round-05 IT)")
                .deploy();

        HttpResponse<String> start = postStart(PROCESS_KEY);
        assertThat(start.statusCode()).isEqualTo(HttpStatus.ACCEPTED.value());
        String pi = objectMapper.readTree(start.body()).get("processInstanceId").asText();
        assertThat(pi).isNotBlank();

        // Собираем все события процесса вплоть до PROCESS_COMPLETED.
        List<JsonNode> events = readEventsUpToProcessCompleted(pi);
        // manualStepA(2) + globalStepB(2) + PROCESS_COMPLETED(1) = 5
        assertThat(events)
                .as("ожидается полный набор: 2 node-узла * (STARTED+COMPLETED) + PROCESS_COMPLETED")
                .hasSize(5);

        // Узел С РУЧНЫМ node-listener'ом — ровно один раз, без дубля (фикс round-05).
        assertExactlyOneNodeEvent(events, MANUAL_STEP_KEY, "STARTED", MANUAL_STEP_NAME);
        assertExactlyOneNodeEvent(events, MANUAL_STEP_KEY, "COMPLETED", MANUAL_STEP_NAME);

        // Узел БЕЗ ручного node-listener'а — ровно один раз (глобальная автопростановка).
        assertExactlyOneNodeEvent(events, GLOBAL_STEP_KEY, "STARTED", GLOBAL_STEP_NAME);
        assertExactlyOneNodeEvent(events, GLOBAL_STEP_KEY, "COMPLETED", GLOBAL_STEP_NAME);

        // Ровно один PROCESS_COMPLETED; taskName == null (DEC-003).
        assertExactlyOneProcessCompleted(events);
        assertThat(events.stream()
                .filter(e -> "PROCESS_COMPLETED".equals(
                        e.path("data").path("eventType").asText()))
                .findFirst().orElseThrow()
                .path("data").path("taskName").isNull()).isTrue();
    }

    // ---------------------------------------------------------------
    // Хелперы (идентичны GlobalNodeEventPublishingIT)
    // ---------------------------------------------------------------

    private void assertExactlyOneNodeEvent(List<JsonNode> events, String key, String type,
                                            String expectedTaskName) {
        List<JsonNode> matching = nodeEvents(events, key, type);
        assertThat(matching)
                .as("%s/%s должен публиковаться ровно ОДИН раз (без дубля, фикс round-05)",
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
