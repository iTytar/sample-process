package net.tyt.process.engine.it;

import static org.assertj.core.api.Assertions.assertThat;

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
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.PartitionInfo;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.camunda.bpm.engine.RuntimeService;
import org.camunda.bpm.engine.TaskService;
import org.camunda.bpm.engine.task.Task;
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
 * Интеграционный тест <b>AC-02 и AC-03 (TASK-012)</b>: сквозная цепочка
 * «вход в шаг → выход из шага» для процесса
 * {@code start → serviceTask «А» (id stepA) → userTask «Б» (id stepB) → end}.
 *
 * <ul>
 *   <li><b>AC-02</b> (FR-02): при входе в шаг (нормализованный serviceTask
 *       <b>и</b> родной userTask) в {@code task-events} публикуется node-level
 *       {@code STARTED} с идентификацией инстанса и шага:
 *       {@code data.processInstanceId}, {@code data.taskDefinitionKey} == id узла,
 *       {@code data.taskName} == имя узла (механизм TASK-010, без изменений —
 *       покрытие для нормализованных шагов, DEC-001/DEC-008);</li>
 *   <li><b>AC-03</b> (FR-03, DEC-008 п.2): сообщение «закончить шаг»
 *       {@code {"processInstanceId","step":{"id","name"}}} во входном топике
 *       {@code step-completions} завершает <b>первый активный</b> ожидающий шаг
 *       по {@code step.id} (activity id / taskDefinitionKey); процесс
 *       продолжается до следующего узла (до {@code PROCESS_COMPLETED}, если шаг
 *       был последним); сообщение с чужим id — без эффекта (WARN + ack); дубль —
 *       без двойного эффекта (идемпотентный пропуск).</li>
 * </ul>
 *
 * <p>Схема деплоится <b>только через REST</b> (нормализация применяется —
 * конвенция T-07). Завершение шагов — через новый механизм: топик
 * {@code step-completions} (главный кейс AC-03) и REST
 * {@code POST .../steps/complete} (переход на следующий шаг).
 *
 * <p>Механизм: {@code @SpringBootTest(RANDOM_PORT)} +
 * {@code @EmbeddedKafka(partitions=1, topics={"task-events",
 * "task-events-non-assert", "step-completions"})} + тестовый профиль
 * (in-memory H2). {@code @EmbeddedKafka} перевязывает
 * {@code spring.kafka.bootstrap-servers} (атрибут {@code bootstrapServersProperty})
 * на встроенный брокер, поэтому продюсер {@code task-events} <b>и</b> консьюмер
 * {@code step-completions} приложения работают с ним. Чтение —
 * {@link KafkaTestUtils}; публикация в {@code step-completions} —
 * {@link KafkaProducer} на встроенный брокер; REST-клиент — JDK
 * {@link HttpClient}.
 *
 * <p><b>Якорь чтения (важно):</b> топик {@code task-events} — общий для всех
 * IT-классов модуля (встроенные брокеры делятся на 2 «семьи» тестовых
 * контекстов). У процессов других классов, запущенных до данного теста,
 * {@code processInstanceId} может <b>совпасть</b> с нашим (свежая in-memory
 * БД на тестовый контекст → счётчик ID Camunda у всех контекстов начинается с
 * одного значения; первый процесс каждого контекста получает одинаковый id).
 * Поэтому чтение событий начинается с конца топика, зафиксированного
 * <b>до</b> старта собственного процесса ({@link #anchorToTopicEnd()}), —
 * иначе условие остановки (напр. {@code PROCESS_COMPLETED} для нашего pi)
 * могло сработать на событии чужого процесса с тем же pi.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EmbeddedKafka(partitions = 1, topics = {"task-events", "task-events-non-assert", "step-completions"})
@ActiveProfiles("test")
class StandardStepEventsIT {

    private static final String BOUNDARY = "----opencode-tester-boundary";
    private static final String CRLF = "\r\n";

    private static final String PROCESS_KEY = "itStandardStepEventsProcess";
    private static final String STEP_A_ID = "stepA";
    private static final String STEP_A_NAME = "Шаг А";
    private static final String STEP_B_ID = "stepB";
    private static final String STEP_B_NAME = "Шаг Б";

    private static final String TOPIC = "task-events";
    private static final TopicPartition TASK_EVENTS_PARTITION = new TopicPartition(TOPIC, 0);
    private static final String INPUT_TOPIC = "step-completions";
    /** Полл в циклах ожидания событий. */
    private static final Duration READ_POLL = Duration.ofSeconds(5);
    /** Общий дедлайн ожидания события (защита от «слепых» поллов — без 30-мин. зависания). */
    private static final long READ_DEADLINE_MS = 60_000;
    /** После такого числа подряд пустых поллов — одноразовая перемотка на якорь
     *  (конец топика до старта процесса; защита от потерянной пачки при
     *  client-гонке KIP-744, см. setUp). */
    private static final int EMPTY_POLLS_BEFORE_RESEEK = 6;
    /** Короткий полл для «окна тишины» (негативные кейсы: новых событий не ожидается). */
    private static final Duration QUIET_POLL = Duration.ofSeconds(2);
    /** Число «тихих» партий (по 2 с) в негативном кейсе — окно ~14 с. */
    private static final int QUIET_BATCHES = 7;

    @LocalServerPort
    private int port;

    @Autowired
    private TaskService taskService;

    @Autowired
    private RuntimeService runtimeService;

    @Autowired
    private EmbeddedKafkaBroker embeddedKafkaBroker;

    @Autowired
    private ObjectMapper objectMapper;

    private Consumer<String, String> consumer;
    private HttpClient httpClient;
    /** Накопитель всех событий данного pi, прочитанных тестом (позиция
     *  консьюмера монотонно растёт — повторной «перемотки» назад нет). */
    private List<JsonNode> seen;
    /** Offsets прочитанных записей (дедупликация при одноразовой перемотке). */
    private Set<Long> consumedOffsets;
    /** Одноразовая перемотка на якорь уже выполнена. */
    private boolean reseekDone;
    /** Конец топика, зафиксированный до старта процесса (якорь чтения,
     *  см. {@link #anchorToTopicEnd()}). */
    private long anchorOffset;

    @BeforeEach
    void setUp() throws Exception {
        seen = new ArrayList<>();
        consumedOffsets = new HashSet<>();
        reseekDone = false;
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
        // «invalid full fetch response with extraIds» — записи теряются, и
        // клиент не запрашивает обновление метаданных (только через
        // metadata.max.age.ms, 5 мин по умолчанию) — консьюмер остаётся «слепым».
        // partitionsFor() блокирующе дожидается метаданные топика и снимает гонку.
        List<PartitionInfo> parts;
        long deadline = System.currentTimeMillis() + 10_000;
        do {
            parts = consumer.partitionsFor(TOPIC);
        } while (parts.isEmpty() && System.currentTimeMillis() < deadline);
        assertThat(parts)
                .as("метаданные топика %s должны быть доступны до первого fetch", TOPIC)
                .isNotEmpty();
        consumer.assign(List.of(TASK_EVENTS_PARTITION));
        // Стартовая позиция — конец топика; на каждый тест позиция
        // переустанавливается якорем до старта процесса (anchorToTopicEnd).
        consumer.seekToEnd(List.of(TASK_EVENTS_PARTITION));
    }

    @AfterEach
    void stopConsumer() {
        if (consumer != null) {
            consumer.close(Duration.ofMillis(200));
        }
    }

    /**
     * AC-02 + AC-03 (happy path): старт → {@code STARTED(stepA)} (нормализованный
     * serviceTask) → шаг А завершается REST-эндпоинтом → {@code COMPLETED(stepA)}
     * + {@code STARTED(stepB)} (родной userTask) → сообщение «закончить шаг»
     * {@code {"step":{"id":"stepB","name":"Шаг Б"}}} во входном топике
     * {@code step-completions} → {@code COMPLETED(stepB)} +
     * {@code PROCESS_COMPLETED}; процесс доходит до конца, активных инстансов/задач
     * нет. Для обоих шагов {@code taskDefinitionKey} == id узла, {@code taskName}
     * == имя, {@code data.processInstanceId} заполнен.
     */
    @Test
    void startedEventsForBothStepsAndTopicCompletionContinuesProcess() throws Exception {
        String pi = startProcessAndReturnId();

        // Инстанс остановился на stepA (нормализованный serviceTask);
        // STARTED(stepA) опубликован с идентификацией инстанса и шага (AC-02).
        Task waitingA = taskService.createTaskQuery().processInstanceId(pi).singleResult();
        assertThat(waitingA).as("инстанс должен остановиться на stepA").isNotNull();
        assertThat(waitingA.getTaskDefinitionKey()).isEqualTo(STEP_A_ID);
        assertThat(waitingA.getName()).isEqualTo(STEP_A_NAME);

        // AC-02: STARTED(stepA) опубликован при входе в шаг (ровно один раз)
        List<JsonNode> eventsUpToAStarted = readEventsUpToNodeEvent(pi, "STARTED", STEP_A_ID);
        assertExactlyOneNodeEvent(eventsUpToAStarted, STEP_A_ID, "STARTED", STEP_A_NAME);

        // stepA завершается REST-эндпоинтом «закончить шаг» (та же обработка, что топик)
        HttpResponse<String> completeA = post("/api/v1/processes/" + pi + "/steps/complete",
                "{\"step\":{\"id\":\"" + STEP_A_ID + "\",\"name\":\"" + STEP_A_NAME + "\"}}");
        assertThat(completeA.statusCode()).isEqualTo(HttpStatus.NO_CONTENT.value());

        // Процесс продолжился: stepB (родной userTask) активен, STARTED(stepB) опубликован
        Task waitingB = taskService.createTaskQuery().processInstanceId(pi).singleResult();
        assertThat(waitingB).as("после завершения stepA процесс должен быть на stepB").isNotNull();
        assertThat(waitingB.getTaskDefinitionKey()).isEqualTo(STEP_B_ID);
        assertThat(waitingB.getName()).isEqualTo(STEP_B_NAME);

        // AC-03: сообщение «закончить шаг» по step.id во входном топике
        publishStepCompletion(pi, STEP_B_ID, STEP_B_NAME);

        // COMPLETED(stepB) + PROCESS_COMPLETED; процесс завершён
        List<JsonNode> all = readEventsUpToProcessCompleted(pi);
        assertExactlyOneNodeEvent(all, STEP_A_ID, "STARTED", STEP_A_NAME);
        assertExactlyOneNodeEvent(all, STEP_A_ID, "COMPLETED", STEP_A_NAME);
        assertExactlyOneNodeEvent(all, STEP_B_ID, "STARTED", STEP_B_NAME);
        assertExactlyOneNodeEvent(all, STEP_B_ID, "COMPLETED", STEP_B_NAME);
        assertExactlyOneProcessCompleted(all);
        assertThat(runtimeService.createProcessInstanceQuery()
                        .processInstanceId(pi).count())
                .as("активных инстансов после PROCESS_COMPLETED нет")
                .isZero();
    }

    /**
     * AC-03 (негатив): сообщение «закончить шаг» с <b>чужим</b> {@code step.id}
     * (активного шага с таким id в инстансе нет) → шаг <b>не завершён</b>
     * (404-семантика консьюмера: WARN + ack, идемпотентный пропуск); процесс
     * остаётся на ожидающем шаге, {@code COMPLETED} для него не публикуется,
     * {@code PROCESS_COMPLETED} не публикуется.
     */
    @Test
    void completionWithForeignStepIdDoesNotCompleteStep() throws Exception {
        String pi = startProcessAndReturnId();

        // Чужой id — такого шага в инстансе нет
        publishStepCompletion(pi, "ghostStepId", null);

        // Окно «тишины» (~14 с): консьюмер успевает обработать сообщение
        // (WARN + ack); если бы шаг был (ошибочно) завершён — события пришли бы
        // в это окно
        List<JsonNode> events = readEventsUntilQuiet(pi, QUIET_BATCHES);

        // Шаг не завершён: инстанс всё ещё ожидает на stepA
        Task waitingA = taskService.createTaskQuery().processInstanceId(pi).singleResult();
        assertThat(waitingA)
                .as("сообщение с чужим step.id не должно завершать ожидающий шаг")
                .isNotNull();
        assertThat(waitingA.getTaskDefinitionKey()).isEqualTo(STEP_A_ID);

        // COMPLETED(stepA) не публиковался; PROCESS_COMPLETED тоже нет
        assertThat(nodeEvents(events, STEP_A_ID, "COMPLETED"))
                .as("COMPLETED для stepA публиковаться не должен (чужой id)")
                .isEmpty();
        assertThat(taskEvents(events, "PROCESS_COMPLETED"))
                .as("PROCESS_COMPLETED публиковаться не должен (шаг не завершён)")
                .isEmpty();
    }

    /**
     * AC-03 (дубль): повторное сообщение «закончить шаг» на уже завершённый шаг
     * (инстанс завершён) → <b>без двойного эффекта</b>: идемпотентный пропуск
     * («инстанс не найден» → WARN + ack); событий не дублируется
     * (ровно один {@code COMPLETED(stepB)} и один {@code PROCESS_COMPLETED}).
     */
    @Test
    void duplicateCompletionMessageHasNoDoubleEffect() throws Exception {
        String pi = startProcessAndReturnId();

        // Завершаем оба шага: stepA — REST, stepB — топик
        HttpResponse<String> completeA = post("/api/v1/processes/" + pi + "/steps/complete",
                "{\"step\":{\"id\":\"" + STEP_A_ID + "\",\"name\":\"" + STEP_A_NAME + "\"}}");
        assertThat(completeA.statusCode()).isEqualTo(HttpStatus.NO_CONTENT.value());
        publishStepCompletion(pi, STEP_B_ID, STEP_B_NAME);

        List<JsonNode> all = readEventsUpToProcessCompleted(pi);
        assertExactlyOneNodeEvent(all, STEP_B_ID, "COMPLETED", STEP_B_NAME);
        assertExactlyOneProcessCompleted(all);

        // Дубль: то же сообщение ещё раз (активного инстанса уже нет → WARN + ack)
        publishStepCompletion(pi, STEP_B_ID, STEP_B_NAME);

        // Без двойного эффекта: новых событий данного pi (второй COMPLETED(stepB),
        // второй PROCESS_COMPLETED) не должно быть — «хвост» топика за окном
        // «тишины» (позиция консьюмера уже за PROCESS_COMPLETED)
        List<JsonNode> tail = readEventsUntilQuiet(pi, QUIET_BATCHES);
        assertThat(nodeEvents(tail, STEP_B_ID, "COMPLETED"))
                .as("дубль сообщения не должен публиковать второй COMPLETED(stepB)")
                .isEmpty();
        assertThat(taskEvents(tail, "PROCESS_COMPLETED"))
                .as("дубль сообщения не должен публиковать второй PROCESS_COMPLETED")
                .isEmpty();
        assertThat(nodeEvents(tail, STEP_B_ID, "STARTED"))
                .as("дубль сообщения не должен запускать шаг повторно")
                .isEmpty();
        assertThat(runtimeService.createProcessInstanceQuery()
                        .processInstanceId(pi).count())
                .as("дубль сообщения не должен создавать/оживлять инстансы")
                .isZero();
    }

    // ---------------------------------------------------------------
    // Хелперы
    // ---------------------------------------------------------------

    /** REST-деплой ресурса + старт процесса → {@code processInstanceId}. */
    private String startProcessAndReturnId() throws Exception {
        anchorToTopicEnd();
        HttpResponse<String> deploy = postMultipart("/api/v1/processes",
                "standard-step-events-process.bpmn",
                readResource("standard-step-events-process.bpmn"), null);
        assertThat(deploy.statusCode())
                .as("процесс с serviceTask должен деплоиться через REST (201, DEC-001)")
                .isEqualTo(HttpStatus.CREATED.value());

        HttpResponse<String> start = post("/api/v1/processes/" + PROCESS_KEY + "/start");
        assertThat(start.statusCode()).isEqualTo(HttpStatus.ACCEPTED.value());
        String pi = objectMapper.readTree(start.body()).get("processInstanceId").asText();
        assertThat(pi).isNotBlank();
        return pi;
    }

    /** Публикация «закончить шаг» во входной топик {@code step-completions}. */
    private void publishStepCompletion(String processInstanceId, String stepId, String stepName)
            throws Exception {
        String step = stepName == null
                ? "{\"id\":\"" + stepId + "\"}"
                : "{\"id\":\"" + stepId + "\",\"name\":\"" + stepName + "\"}";
        String json = "{\"processInstanceId\":\"" + processInstanceId + "\",\"step\":" + step + "}";
        Map<String, Object> props = KafkaTestUtils.producerProps(embeddedKafkaBroker);
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(props)) {
            producer.send(new ProducerRecord<>(INPUT_TOPIC, processInstanceId, json))
                    .get(10, TimeUnit.SECONDS);
        }
    }

    private void assertExactlyOneNodeEvent(List<JsonNode> events, String key, String type,
                                           String expectedTaskName) {
        List<JsonNode> matching = nodeEvents(events, key, type);
        assertThat(matching)
                .as("%s/%s должен публиковаться ровно один раз", key, type)
                .hasSize(1);
        JsonNode data = matching.get(0).path("data");
        assertThat(data.path("taskName").asText())
                .as("%s/%s: data.taskName == имя узла", key, type)
                .isEqualTo(expectedTaskName);
        assertThat(data.path("taskDefinitionKey").asText())
                .as("%s/%s: data.taskDefinitionKey == id узла", key, type)
                .isEqualTo(key);
        // AC-02: идентификация инстанса в событии
        assertThat(data.path("processInstanceId").isTextual())
                .as("%s/%s: data.processInstanceId заполнен", key, type)
                .isTrue();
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

    /**
     * Якорь чтения: фиксируем текущий конец топика и ставим консьюмер на
     * него — ДО старта процесса. Топик {@code task-events} общий для всех
     * IT-классов модуля (общий встроенный брокер), и у процессов других
     * классов {@code processInstanceId} может совпасть с нашим (свежая
     * in-memory БД на тестовый контекст → счётчик ID начинается с одного
     * значения; первый процесс каждого контекста получает одинаковый id).
     * Без якоря условие остановки (напр. {@code PROCESS_COMPLETED} для
     * нашего pi) могло сработать на событии чужого процесса с тем же pi.
     */
    private void anchorToTopicEnd() {
        Map<TopicPartition, Long> endOffsets =
                consumer.endOffsets(List.of(TASK_EVENTS_PARTITION));
        anchorOffset = endOffsets.get(TASK_EVENTS_PARTITION);
        consumer.seek(TASK_EVENTS_PARTITION, anchorOffset);
    }

    /**
     * Полл-цикл: читает топик, пока {@code stopCondition} не выполнится на событии
     * данного {@code processInstanceId} (или дедлайн {@link #READ_DEADLINE_MS}).
     * После {@link #EMPTY_POLLS_BEFORE_RESEEK} подряд пустых поллов — одноразовая
     * перемотка на якорь (конец топика до старта процесса; защита от потерянной
     * пачки при client-гонке KIP-744, см. setUp); дубли после перемотки
     * фильтруются по offset.
     * События процесса накапливаются в {@link #seen}.
     *
     * @return true, если условие остановки выполнено
     */
    private boolean pollUntil(String processInstanceId,
                              Predicate<JsonNode> stopCondition)
            throws Exception {
        long deadline = System.currentTimeMillis() + READ_DEADLINE_MS;
        int emptyPolls = 0;
        while (System.currentTimeMillis() < deadline) {
            ConsumerRecords<String, String> records =
                    KafkaTestUtils.getRecords(consumer, READ_POLL);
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
            boolean stop = false;
            for (ConsumerRecord<String, String> record : records) {
                if (consumedOffsets.add(record.offset())) {
                    JsonNode event = objectMapper.readTree(record.value());
                    if (processInstanceId.equals(
                            event.path("data").path("processInstanceId").asText(null))) {
                        seen.add(event);
                        if (stopCondition.test(event)) {
                            stop = true;
                        }
                    }
                }
            }
            if (stop) {
                return true;
            }
        }
        return false;
    }

    /**
     * Читает события данного {@code processInstanceId}, пока не встретит
     * {@code eventType} с указанным {@code taskDefinitionKey} (или дедлайн).
     */
    private List<JsonNode> readEventsUpToNodeEvent(String processInstanceId, String eventType,
                                                   String taskDefinitionKey) throws Exception {
        pollUntil(processInstanceId, event -> {
            JsonNode data = event.path("data");
            return eventType.equals(data.path("eventType").asText())
                    && taskDefinitionKey.equals(data.path("taskDefinitionKey").asText(null));
        });
        return new ArrayList<>(seen);
    }

    /**
     * Читает события данного {@code processInstanceId} до «тишины»: {@code maxBatches}
     * партий без новых сообщений процесса (негативные кейсы — завершение не
     * ожидается). Полл короткий ({@link #QUIET_POLL}) — окно «тишины» ~2 с на
     * партию. Если {@code PROCESS_COMPLETED} встретился — завершает раньше.
     * Возвращает <b>только новые события, прочитанные за этот вызов</b> («хвост»);
     * уже прочитанные (в т.ч. после перемотки) не включаются.
     */
    private List<JsonNode> readEventsUntilQuiet(String processInstanceId, int maxBatches)
            throws Exception {
        List<JsonNode> matching = new ArrayList<>();
        int quietBatches = 0;
        int readBatches = 0;
        while (readBatches < 60 && quietBatches < maxBatches) {
            ConsumerRecords<String, String> records =
                    KafkaTestUtils.getRecords(consumer, QUIET_POLL);
            boolean sawProcessCompleted = false;
            int seenForPi = 0;
            for (ConsumerRecord<String, String> record : records) {
                if (!consumedOffsets.add(record.offset())) {
                    continue; // уже прочитана (перемотка) — не «хвост»
                }
                JsonNode event = objectMapper.readTree(record.value());
                if (processInstanceId.equals(
                        event.path("data").path("processInstanceId").asText(null))) {
                    matching.add(event);
                    seenForPi++;
                    if ("PROCESS_COMPLETED".equals(
                            event.path("data").path("eventType").asText())) {
                        sawProcessCompleted = true;
                    }
                }
            }
            readBatches++;
            if (sawProcessCompleted) {
                return matching;
            }
            quietBatches = seenForPi > 0 ? 0 : quietBatches + 1;
        }
        return matching;
    }

    /** Читает события pi до {@code PROCESS_COMPLETED} (последнее событие процесса). */
    private List<JsonNode> readEventsUpToProcessCompleted(String processInstanceId) throws Exception {
        pollUntil(processInstanceId, event -> "PROCESS_COMPLETED"
                .equals(event.path("data").path("eventType").asText()));
        return new ArrayList<>(seen);
    }

    private HttpResponse<String> post(String path, String body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("http://localhost:" + port + path))
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("http://localhost:" + port + path))
                .POST(HttpRequest.BodyPublishers.noBody())
                .header("Accept", "application/json")
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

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

    private byte[] readResource(String resourceName) throws Exception {
        try (InputStream in = new ClassPathResource("it/" + resourceName).getInputStream()) {
            return in.readAllBytes();
        }
    }
}
