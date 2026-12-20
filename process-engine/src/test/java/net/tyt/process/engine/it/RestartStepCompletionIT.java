package net.tyt.process.engine.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.common.PartitionInfo;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.camunda.bpm.engine.RuntimeService;
import org.camunda.bpm.engine.TaskService;
import org.camunda.bpm.engine.task.Task;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.http.HttpStatus;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.context.ActiveProfiles;

import net.tyt.process.engine.EngineApplication;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Интеграционный тест <b>AC-05 (TASK-012, FR-05)</b>: безопасность перезапуска.
 *
 * <p>«Перезапуск движка» моделируется <b>двумя последовательными жизнями
 * Spring-контекста на одной БД</b> ({@code spring.datasource.url=
 * jdbc:h2:mem:engine-restart-it;DB_CLOSE_DELAY=-1} — именованная in-memory БД
 * переживает закрытие контекста в пределах JVM; ожидающий шаг — персистентная
 * user-задача {@code ACT_RU_TASK} + execution'ы, wait-state по построению
 * ADR-001). Bootstrap Kafka — встроенный брокер ({@code @EmbeddedKafka}) —
 * передаётся вручную запущенным контекстам явно.
 *
 * <p>Сценарий (оба кейса):
 * <ol>
 *   <li><b>контекст 1</b>: деплой схемы с serviceTask <b>через REST</b>
 *       (нормализация: serviceTask → userTask) + старт → 202; инстанс
 *       ожидает на шаге (task с {@code taskDefinitionKey == id} активен) →
 *       <b>close</b>;</li>
 *   <li><b>контекст 2</b>: ожидающий шаг <b>активен</b> (состояние не потеряно);
 *       завершение: <b>кейс 1</b> — REST {@code POST .../steps/complete},
 *       <b>кейс 2</b> — сообщение во входной топик {@code step-completions}
 *       → процесс доходит до {@code PROCESS_COMPLETED} (активных инстансов нет,
 *       event в {@code task-events}).</li>
 * </ol>
 *
 * <p><b>Якорь чтения (важно):</b> топик {@code task-events} — общий для всех
 * IT-классов модуля (общий встроенный брокер). У процессов других классов
 * {@code processInstanceId} может <b>совпасть</b> с нашим (свежая in-memory
 * БД на тестовый контекст → счётчик ID Camunda у всех начинается с одного
 * значения; первый процесс каждого контекста получает одинаковый id).
 * Поэтому чтение событий начинается с конца топика, зафиксированного
 * <b>до</b> деплоя/старта собственного процесса ({@link #anchorToTopicEnd()}):
 * иначе {@code PROCESS_COMPLETED} чужого процесса с тем же pi останавливал бы
 * чтение до собственных событий процесса.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EmbeddedKafka(partitions = 1, topics = {"task-events", "task-events-non-assert", "step-completions"})
@ActiveProfiles("test")
class RestartStepCompletionIT {

    private static final String BOUNDARY = "----opencode-tester-boundary";
    private static final String CRLF = "\r\n";

    /** Одна БД для «двух жизней» движка (AC-05): имя фиксирует сценарий. */
    private static final String DB_URL = "jdbc:h2:mem:engine-restart-it;DB_CLOSE_DELAY=-1";

    private static final String STEP_ID = "restartStep";
    private static final String STEP_NAME = "Restart step";
    private static final String TOPIC = "task-events";
    private static final TopicPartition TASK_EVENTS_PARTITION = new TopicPartition(TOPIC, 0);
    private static final String INPUT_TOPIC = "step-completions";
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(15);
    private static final long COMPLETION_TIMEOUT_MS = 90_000;
    /** После такого числа подряд пустых поллов — одноразовая перемотка на якорь
     *  (конец топика до старта процесса; защита от потерянной пачки при
     *  client-гонке KIP-744, см. setUp). */
    private static final int EMPTY_POLLS_BEFORE_RESEEK = 4;

    @Autowired
    private EmbeddedKafkaBroker embeddedKafkaBroker;

    @Autowired
    private ObjectMapper objectMapper;

    private Consumer<String, String> consumer;
    private HttpClient httpClient;
    /** Конец топика, зафиксированный до деплоя/старта процесса (якорь чтения,
     *  см. {@link #anchorToTopicEnd()}). */
    private long anchorOffset;

    @BeforeEach
    void setUp() throws Exception {
        httpClient = HttpClient.newHttpClient();
        Map<String, Object> props = KafkaTestUtils.consumerProps(
                "it-group-" + UUID.randomUUID(), "false", embeddedKafkaBroker);
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        consumer = new DefaultKafkaConsumerFactory<String, String>(props).createConsumer();
        // Статическое назначение + seekToEnd: без consumer-группы/координатора
        // (subscribe). ВАЖНО: перед первым fetch довести кэш метаданных клиента до
        // состояния «топик с topic-id» (KIP-516) синхронным partitionsFor(): в
        // kafka-clients 4.1.2, если первый fetch (KIP-744 fetch session) готовился
        // ДО того, как id топика оказался в кэше метаданных, клиент шлёт fetch
        // без topic-id, а ответ брокера (с topic-id) отбрасывается как
        // «invalid full fetch response with extraIds» — записи теряются (см. также
        // StandardStepEventsIT#setUp).
        List<PartitionInfo> parts;
        long deadline = System.currentTimeMillis() + 10_000;
        do {
            parts = consumer.partitionsFor(TOPIC);
        } while (parts.isEmpty() && System.currentTimeMillis() < deadline);
        assertThat(parts)
                .as("метаданные топика %s должны быть доступны до первого fetch", TOPIC)
                .isNotEmpty();
        consumer.assign(java.util.List.of(TASK_EVENTS_PARTITION));
        // Стартовая позиция — конец топика; на каждый тест переустанавливается
        // якорем до деплоя/старта процесса (anchorToTopicEnd).
        consumer.seekToEnd(java.util.List.of(TASK_EVENTS_PARTITION));
    }

    @AfterEach
    void stopConsumer() {
        if (consumer != null) {
            consumer.close(Duration.ofMillis(200));
        }
    }

    /**
     * AC-05, кейс 1: после «перезапуска» (новая жизнь контекста на той же БД)
     * ожидающий шаг активен и завершается по REST-эндпоинту
     * {@code POST .../steps/complete} → процесс доходит до
     * {@code PROCESS_COMPLETED}, состояние не потеряно.
     */
    @Test
    void waitingStepSurvivesRestartAndCompletesViaRest() throws Exception {
        anchorToTopicEnd();
        String key = uniqueKey("restart-rest");
        String pi = deployStartAndAssertWaiting(key);

        // --- «перезапуск»: новая жизнь контекста на той же БД ---
        try (ConfigurableApplicationContext ctx2 = engineContext()) {
            int port2 = port(ctx2);
            TaskService taskService2 = ctx2.getBean(TaskService.class);
            RuntimeService runtimeService2 = ctx2.getBean(RuntimeService.class);

            // Ожидающий шаг пережил рестарт
            Task waiting = taskService2.createTaskQuery().processInstanceId(pi).singleResult();
            assertThat(waiting)
                    .as("ожидающий шаг должен пережить перезапуск движка (wait-state в БД)")
                    .isNotNull();
            assertThat(waiting.getTaskDefinitionKey()).isEqualTo(STEP_ID);
            assertThat(waiting.getName()).isEqualTo(STEP_NAME);
            assertThat(runtimeService2.createProcessInstanceQuery()
                            .processInstanceId(pi).count())
                    .as("активный инстанс пережил перезапуск")
                    .isEqualTo(1);

            // Завершение REST — «закончить шаг»
            HttpResponse<String> complete = post(port2,
                    "/api/v1/processes/" + pi + "/steps/complete",
                    "{\"step\":{\"id\":\"" + STEP_ID + "\",\"name\":\"" + STEP_NAME + "\"}}");
            assertThat(complete.statusCode()).isEqualTo(HttpStatus.NO_CONTENT.value());

            // Процесс дошёл до конца
            assertThat(runtimeService2.createProcessInstanceQuery()
                            .processInstanceId(pi).count())
                    .as("после завершения REST процесс должен дойти до end")
                    .isZero();

            // PROCESS_COMPLETED опубликован (event-контракт не потерялся после рестарта)
            List<JsonNode> events = readEventsUpToProcessCompleted(pi);
            assertThat(nodeEvents(events, STEP_ID, "STARTED"))
                    .as("STARTED(step) опубликован до рестарта (контекст 1)")
                    .hasSize(1);
            assertThat(nodeEvents(events, STEP_ID, "COMPLETED"))
                    .as("COMPLETED(step) опубликован после завершения (контекст 2)")
                    .hasSize(1);
            assertThat(processCompleted(events)).as("PROCESS_COMPLETED опубликован").hasSize(1);
        }
    }

    /**
     * AC-05, кейс 2: после «перезапуска» ожидающий шаг активен и завершается по
     * сообщению {@code {"processInstanceId","step":{"id","name"}}} во входном
     * топике {@code step-completions} → процесс доходит до
     * {@code PROCESS_COMPLETED}.
     */
    @Test
    void waitingStepSurvivesRestartAndCompletesViaTopic() throws Exception {
        anchorToTopicEnd();
        String key = uniqueKey("restart-topic");
        String pi = deployStartAndAssertWaiting(key);

        // --- «перезапуск»: новая жизнь контекста на той же БД ---
        try (ConfigurableApplicationContext ctx2 = engineContext()) {
            TaskService taskService2 = ctx2.getBean(TaskService.class);
            RuntimeService runtimeService2 = ctx2.getBean(RuntimeService.class);

            // Ожидающий шаг пережил рестарт
            Task waiting = taskService2.createTaskQuery().processInstanceId(pi).singleResult();
            assertThat(waiting)
                    .as("ожидающий шаг должен пережить перезапуск движка (wait-state в БД)")
                    .isNotNull();
            assertThat(waiting.getTaskDefinitionKey()).isEqualTo(STEP_ID);

            // Завершение — сообщение во входной топик (консьюмер контекста 2)
            publishStepCompletion(pi);

            // Попадание сообщения в консьюмер асинхронно — polling до завершения процесса
            long deadline = System.currentTimeMillis() + COMPLETION_TIMEOUT_MS;
            while (System.currentTimeMillis() < deadline
                    && runtimeService2.createProcessInstanceQuery()
                            .processInstanceId(pi).count() > 0) {
                Thread.sleep(500);
            }
            assertThat(runtimeService2.createProcessInstanceQuery()
                            .processInstanceId(pi).count())
                    .as("сообщение из step-completions после рестарта должно завершить шаг, процесс — до end")
                    .isZero();

            // PROCESS_COMPLETED опубликован
            List<JsonNode> events = readEventsUpToProcessCompleted(pi);
            assertThat(nodeEvents(events, STEP_ID, "COMPLETED"))
                    .as("COMPLETED(step) опубликован после завершения по топiku")
                    .hasSize(1);
            assertThat(processCompleted(events)).as("PROCESS_COMPLETED опубликован").hasSize(1);
        }
    }

    // ---------------------------------------------------------------
    // Хелперы
    // ---------------------------------------------------------------

    /**
     * Жизнь контекста 1: деплой схемы с serviceTask через REST (нормализация
     * применяется) + старт + проверка, что инстанс ожидает на шаге →
     * <b>close</b>. Возвращает {@code processInstanceId}.
     */
    private String deployStartAndAssertWaiting(String key) throws Exception {
        try (ConfigurableApplicationContext ctx1 = engineContext()) {
            int port1 = port(ctx1);
            TaskService taskService1 = ctx1.getBean(TaskService.class);

            HttpResponse<String> deploy = postMultipart(port1, "/api/v1/processes",
                    key + ".bpmn", bpmnXml(key).getBytes(StandardCharsets.UTF_8), null);
            assertThat(deploy.statusCode())
                    .as("деплой serviceTask через REST (контекст 1) должен быть успешным (201)")
                    .isEqualTo(HttpStatus.CREATED.value());

            HttpResponse<String> start = post(port1, "/api/v1/processes/" + key + "/start", null);
            assertThat(start.statusCode()).isEqualTo(HttpStatus.ACCEPTED.value());
            String pi = objectMapper.readTree(start.body()).get("processInstanceId").asText();
            assertThat(pi).isNotBlank();

            // Инстанс остановился на нормализованном шаге (ожидает)
            Task waiting = taskService1.createTaskQuery().processInstanceId(pi).singleResult();
            assertThat(waiting)
                    .as("инстанс (контекст 1) должен остановиться на нормализованном шаге")
                    .isNotNull();
            assertThat(waiting.getTaskDefinitionKey()).isEqualTo(STEP_ID);
            return pi;
        } // close: «перезапуск» движка
    }

    /**
     * Новая жизнь контекста движка: та же БД ({@code engine-restart-it}),
     * bootstrap Kafka — встроенный брокер, <b>уникальная consumer-группа</b>
     * (чтобы консьюмеры разных жизней/контекстов не делили партицию входного
     * топика между собой в пределах одной группы), случайный порт.
     *
     * <p>Оверрайды заданы {@code ApplicationContextInitializer} с
     * {@code addFirst(MapPropertySource)} — это <b>выше по приоритету</b>, чем
     * {@code application*.yml} (в т.ч. {@code spring.datasource.url} тестового
     * профиля со {@code ${random.uuid}}). {@code SpringApplicationBuilder.properties()}
     * не подходит: это default-свойства — самый низкий приоритет.
     */
    private ConfigurableApplicationContext engineContext() {
        Map<String, Object> overrides = Map.of(
                "spring.datasource.url", DB_URL,
                "server.port", "0",
                "spring.kafka.bootstrap-servers", embeddedKafkaBroker.getBrokersAsString(),
                "spring.kafka.consumer.group-id", "restart-it-" + UUID.randomUUID());
        return new SpringApplicationBuilder(EngineApplication.class)
                .web(WebApplicationType.SERVLET)
                .properties("spring.profiles.active=test")
                .initializers(ctx -> ctx.getEnvironment().getPropertySources()
                        .addFirst(new MapPropertySource("restart-it-overrides", overrides)))
                .run();
    }

    private int port(ConfigurableApplicationContext ctx) {
        Environment env = ctx.getEnvironment();
        Integer p = env.getProperty("local.server.port", Integer.class);
        assertThat(p).as("local.server.port должен быть задан у RANDOM_PORT-контекста").isNotNull();
        return p;
    }

    /** Публикация «закончить шаг» во входной топик {@code step-completions}. */
    private void publishStepCompletion(String processInstanceId) throws Exception {
        String json = "{\"processInstanceId\":\"" + processInstanceId + "\","
                + "\"step\":{\"id\":\"" + STEP_ID + "\",\"name\":\"" + STEP_NAME + "\"}}";
        Map<String, Object> props = KafkaTestUtils.producerProps(embeddedKafkaBroker);
        props.put(org.apache.kafka.clients.producer.ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG,
                org.apache.kafka.common.serialization.StringSerializer.class);
        props.put(org.apache.kafka.clients.producer.ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG,
                org.apache.kafka.common.serialization.StringSerializer.class);
        try (org.apache.kafka.clients.producer.KafkaProducer<String, String> producer =
                     new org.apache.kafka.clients.producer.KafkaProducer<>(props)) {
            producer.send(new org.apache.kafka.clients.producer.ProducerRecord<>(
                            INPUT_TOPIC, processInstanceId, json))
                    .get(10, java.util.concurrent.TimeUnit.SECONDS);
        }
    }

    /** BPMN-схема: start → serviceTask (нормализуется в userTask) → end. */
    private String bpmnXml(String key) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n");
        sb.append("<definitions xmlns=\"http://www.omg.org/spec/BPMN/20100524/MODEL\"\n")
                .append("             xmlns:camunda=\"http://camunda.org/schema/1.0/bpmn\"\n")
                .append("             targetNamespace=\"http://net.tyt.process/bpmn-test\">\n");
        sb.append("  <process id=\"").append(key).append("\" name=\"IT Restart Step Completion\"")
                .append(" isExecutable=\"true\" camunda:historyTimeToLive=\"30\">\n");
        sb.append("    <extensionElements>\n");
        sb.append("      <!-- process-level: завершение процесса → PROCESS_COMPLETED (ADR-003, TASK-008) -->\n");
        sb.append("      <camunda:executionListener event=\"end\" delegateExpression=\"${processCompletionListener}\"/>\n");
        sb.append("    </extensionElements>\n");
        sb.append("    <startEvent id=\"startEvent\" name=\"Start\"/>\n");
        sb.append("    <sequenceFlow id=\"flow1\" sourceRef=\"startEvent\" targetRef=\"").append(STEP_ID).append("\"/>\n");
        sb.append("    <serviceTask id=\"").append(STEP_ID).append("\" name=\"").append(STEP_NAME).append("\"/>\n");
        sb.append("    <sequenceFlow id=\"flow2\" sourceRef=\"").append(STEP_ID).append("\" targetRef=\"endEvent\"/>\n");
        sb.append("    <endEvent id=\"endEvent\" name=\"End\"/>\n");
        sb.append("  </process>\n");
        sb.append("</definitions>\n");
        return sb.toString();
    }

    private List<JsonNode> nodeEvents(List<JsonNode> events, String key, String type) {
        List<JsonNode> result = new java.util.ArrayList<>();
        for (JsonNode event : events) {
            JsonNode data = event.path("data");
            if (key.equals(data.path("taskDefinitionKey").asText())
                    && type.equals(data.path("eventType").asText())) {
                result.add(event);
            }
        }
        return result;
    }

    private List<JsonNode> processCompleted(List<JsonNode> events) {
        List<JsonNode> result = new java.util.ArrayList<>();
        for (JsonNode event : events) {
            if ("PROCESS_COMPLETED".equals(event.path("data").path("eventType").asText())) {
                result.add(event);
            }
        }
        return result;
    }

    /**
     * Якорь чтения: фиксируем текущий конец топика и ставим консьюмер на
     * него — ДО деплоя/старта процесса (см. class javadoc: общий топик,
     * возможное совпадение pi у чужих процессов).
     */
    private void anchorToTopicEnd() {
        Map<TopicPartition, Long> endOffsets =
                consumer.endOffsets(java.util.List.of(TASK_EVENTS_PARTITION));
        anchorOffset = endOffsets.get(TASK_EVENTS_PARTITION);
        consumer.seek(TASK_EVENTS_PARTITION, anchorOffset);
    }

    /**
     * Читает события pi до {@code PROCESS_COMPLETED} (последнее событие процесса).
     * Стеночный дедлайн {@link #COMPLETION_TIMEOUT_MS} + одноразовая перемотка на
     * якорь (конец топика до старта процесса) после
     * {@link #EMPTY_POLLS_BEFORE_RESEEK} пустых поллов — защита от потерянной
     * пачки (client-гонка KIP-744, см. setUp); дубли после перемотки
     * фильтруются по offset.
     */
    private List<JsonNode> readEventsUpToProcessCompleted(String processInstanceId) throws Exception {
        List<JsonNode> matching = new java.util.ArrayList<>();
        java.util.Set<Long> consumedOffsets = new java.util.HashSet<>();
        boolean reseekDone = false;
        long deadline = System.currentTimeMillis() + COMPLETION_TIMEOUT_MS;
        int emptyPolls = 0;
        while (System.currentTimeMillis() < deadline) {
            ConsumerRecords<String, String> records =
                    KafkaTestUtils.getRecords(consumer, READ_TIMEOUT);
            if (records.isEmpty()) {
                if (++emptyPolls == EMPTY_POLLS_BEFORE_RESEEK && !reseekDone) {
                    // Одноразовая перемотка: если пачка потеряна (client-гонка на
                    // первом fetch), перечитываем с якоря — не с начала топика
                    // (там события чужих процессов, в т.ч. с тем же pi).
                    consumer.seek(TASK_EVENTS_PARTITION, anchorOffset);
                    reseekDone = true;
                    emptyPolls = 0;
                }
                continue;
            }
            emptyPolls = 0;
            boolean sawProcessCompleted = false;
            for (ConsumerRecord<String, String> record : records) {
                if (!consumedOffsets.add(record.offset())) {
                    continue; // уже прочитана (перемотка)
                }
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
            if (sawProcessCompleted) {
                return matching;
            }
        }
        return matching;
    }

    private String uniqueKey(String base) {
        String suffix = UUID.randomUUID().toString()
                .replace("-", "").substring(0, 8).toLowerCase(java.util.Locale.ROOT);
        return base + "-" + suffix;
    }

    private HttpResponse<String> post(int port, String path, String body) throws Exception {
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

    private HttpResponse<String> postMultipart(int port, String path, String filename,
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
