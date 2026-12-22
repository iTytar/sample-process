package net.tyt.process.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import net.tyt.process.model.domain.Urgency;
import net.tyt.process.common.event.CloudEvent;
import net.tyt.process.common.event.TaskEventPayload;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.env.Environment;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * TASK-013 (FR-03, ADR-002/ADR-006, DEC-005 п.2): <b>state-машина
 * {@code ProcessStep{id, name}}</b> — состояние задачи в JSON-контракте —
 * объект {@code {"id","name"}}, а не строка; id — activity id
 * ({@code taskDefinitionKey}) для процессных шагов и системные id
 * ({@code initial}/{@code undefined}/{@code completed}/{@code unknown})
 * для не-шаговых состояний.
 *
 * <p>События движка приходят через Kafka-потребитель
 * ({@code @EmbeddedKafka}, topic {@code task-events}) — те же
 * structured-CloudEvents, что публикует process-engine (зеркальный
 * контракт {@code event.CloudEvent}/{@code event.TaskEventPayload},
 * конвенция {@link TaskEventConsumerIT}).
 *
 * <p>Проверяется (tasks.md T-07):
 * <ul>
 *   <li>{@code STARTED} → {@code {id: "stepA", name: «Шаг А»}} в
 *       {@code GET /api/v1/tasks/{id}/state} и
 *       {@code GET /api/v1/tasks} ({@code TaskEntry.currentState});</li>
 *   <li>{@code STARTED} без имени → {@code {stepA, "! stepA"}};</li>
 *   <li>{@code COMPLETED} (одиночный) → {@code {undefined, «НЕ ОПРЕДЕЛЕНО»}};</li>
 *   <li>две ветки: после {@code STARTED} обоих — {@code state.id == stepB};
 *       {@code COMPLETED(stepA)} → <b>остаточный</b> {@code {stepB, …}}
 *       (DEC-005, новая семантика); {@code COMPLETED(stepB)} →
 *       {@code {undefined, …}};</li>
 *   <li>{@code PROCESS_COMPLETED} при активных шагах →
 *       {@code {completed, «ЗАВЕРШЕНО»}};</li>
 *   <li>дедупликация повторного {@code STARTED} (тот же CloudEvent.id) —
 *       трекер считает один активный шаг (одиночный последующий
 *       {@code COMPLETED} → {@code undefined}, т.е. activeCount == 1);</li>
 *   <li>цикл {@code STARTED X → COMPLETED X → STARTED X} → снова X;</li>
 *   <li>{@code TASK_*} → {@code {unknown, "! key"}}, трекер не трогает;</li>
 *   <li>задача без процесса → {@code state.id == "initial"};</li>
 *   <li>история ({@code GET /history}) — форма {@code state: {id, name}}
 *       во всех записях, append-only порядок.</li>
 * </ul>
 *
 * <p>Файловый H2 во временном каталоге ({@code @DynamicPropertySource},
 * конвенция {@link TaskApiIT}); каждый тест создаёт свою задачу.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EmbeddedKafka(partitions = 1, topics = "task-events")
class ProcessStepStateIT {

    private static final String TOPIC = "task-events";
    private static final Duration AWAIT_TIMEOUT = Duration.ofSeconds(20);
    private static final String STEP_A = "stepA";
    private static final String STEP_B = "stepB";
    private static final String STEP_A_NAME = "Шаг А";
    private static final String STEP_B_NAME = "Шаг Б";

    @TempDir
    static Path itDir;

    @LocalServerPort
    int port;

    @Autowired
    private Environment environment;

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    private HttpClient http;

    @BeforeEach
    void setUp() {
        this.http = HttpClient.newHttpClient();
    }

    @DynamicPropertySource
    static void itDatasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",
                () -> "jdbc:h2:file:" + itDir.resolve("it").resolve("state-machine")
                        + ";DB_CLOSE_DELAY=-1");
    }

    // ---------------------------------------------------------------
    // Защита окружения (конвенция TaskApiIT, DEC-007)
    // ---------------------------------------------------------------

    @Test
    void usesOnlyFileH2InTempDir() {
        String url = environment.getProperty("spring.datasource.url");
        assertThat(url).startsWith("jdbc:h2:file:");
        assertThat(url).contains(itDir.toString());
        assertThat(url).doesNotContain("./data/h2/tasks");
        assertThat(url).doesNotContain("mem:");
    }

    // ---------------------------------------------------------------
    // FR-03/ADR-006: STARTED → {key, taskName}
    // ---------------------------------------------------------------

    @Test
    @DisplayName("STARTED → state = {id: stepA, name: «Шаг А»} в /state и в списке /tasks")
    void startedEventSetsProcessStepStateInStateEndpointAndList() throws Exception {
        UUID taskId = createTask("STARTED (id+имя)", Urgency.MEDIUM);
        String pi = UUID.randomUUID().toString();

        publishNodeEvent("ps-started-1", pi, taskId, "STARTED", STEP_A, STEP_A_NAME);

        // GET /api/v1/tasks/{id}/state — currentState в новой форме
        awaitState(taskId, STEP_A, STEP_A_NAME);
        JsonNode current = getState(taskId);
        assertThat(current.get("seq").asLong()).isEqualTo(2L);
        assertThat(current.get("taskId").asText()).isEqualTo(taskId.toString());
        JsonNode state = current.get("state");
        assertThat(state.isObject()).isTrue();
        assertThat(state.get("id").asText()).isEqualTo(STEP_A);
        assertThat(state.get("name").asText()).isEqualTo(STEP_A_NAME);
        // sourceEventId не выводится в DTO (NFR-05, конвенция TaskEventConsumerIT)
        assertThat(current.has("sourceEventId")).isFalse();

        // GET /api/v1/tasks — TaskEntry.currentState в той же форме
        JsonNode entry = findEntryById(exchange("GET",
                base() + "/api/v1/tasks?size=100", null).body(), taskId.toString());
        assertThat(entry).isNotNull();
        JsonNode listState = entry.get("currentState").get("state");
        assertThat(listState.get("id").asText()).isEqualTo(STEP_A);
        assertThat(listState.get("name").asText()).isEqualTo(STEP_A_NAME);
    }

    @Test
    @DisplayName("STARTED без имени шага → state = {id: stepA, name: «! stepA»}")
    void startedWithoutTaskNameFallsBackToExclamationKey() throws Exception {
        UUID taskId = createTask("STARTED (без имени)", Urgency.LOW);
        String pi = UUID.randomUUID().toString();

        publishNodeEvent("ps-blank-1", pi, taskId, "STARTED", STEP_A, null);

        awaitState(taskId, STEP_A, "! " + STEP_A);
        JsonNode state = getState(taskId).get("state");
        assertThat(state.get("id").asText()).isEqualTo(STEP_A);
        assertThat(state.get("name").asText()).isEqualTo("! " + STEP_A);
    }

    // ---------------------------------------------------------------
    // COMPLETED: одиночная цепочка и параллельные ветки (DEC-005)
    // ---------------------------------------------------------------

    @Test
    @DisplayName("COMPLETED (одиночный шаг) → state = {id: undefined, name: «НЕ ОПРЕДЕЛЕНО»}")
    void completedSingleChainMapsToUndefined() throws Exception {
        UUID taskId = createTask("COMPLETED одиночный", Urgency.LOW);
        String pi = UUID.randomUUID().toString();

        publishNodeEvent("ps-c1-1", pi, taskId, "STARTED", STEP_A, STEP_A_NAME);
        awaitState(taskId, STEP_A, STEP_A_NAME);

        publishNodeEvent("ps-c1-2", pi, taskId, "COMPLETED", STEP_A, STEP_A_NAME);

        awaitState(taskId, "undefined", "НЕ ОПРЕДЕЛЕНО");
        JsonNode state = getState(taskId).get("state");
        assertThat(state.get("id").asText()).isEqualTo("undefined");
        assertThat(state.get("name").asText()).isEqualTo("НЕ ОПРЕДЕЛЕНО");
    }

    @Test
    @DisplayName("две ветки: после STARTED обоих state.id == stepB (последний event)")
    void parallelBranchesLastStartedBecomesState() throws Exception {
        UUID taskId = createTask("Две ветки (оба STARTED)", Urgency.LOW);
        String pi = UUID.randomUUID().toString();

        publishNodeEvent("ps-pb-1", pi, taskId, "STARTED", STEP_A, STEP_A_NAME);
        awaitState(taskId, STEP_A, STEP_A_NAME);
        publishNodeEvent("ps-pb-2", pi, taskId, "STARTED", STEP_B, STEP_B_NAME);

        // append-only: каждое событие добавляет запись; текущая = последний STARTED
        awaitState(taskId, STEP_B, STEP_B_NAME);
    }

    @Test
    @DisplayName("две ветки: COMPLETED(stepA) → state = остаточный шаг {id: stepB, name: «Шаг Б»} (DEC-005)")
    void completedOfFirstBranchKeepsRemainingStepAsState() throws Exception {
        UUID taskId = createTask("Две ветки (COMPLETED первой)", Urgency.LOW);
        String pi = UUID.randomUUID().toString();

        publishNodeEvent("ps-br-1", pi, taskId, "STARTED", STEP_A, STEP_A_NAME);
        awaitState(taskId, STEP_A, STEP_A_NAME);
        publishNodeEvent("ps-br-2", pi, taskId, "STARTED", STEP_B, STEP_B_NAME);
        awaitState(taskId, STEP_B, STEP_B_NAME);

        publishNodeEvent("ps-br-3", pi, taskId, "COMPLETED", STEP_A, STEP_A_NAME);

        // Новая семантика DEC-005: не «НЕ ОПРЕДЕЛЕНО», а остаточный активный шаг.
        // Имя совпадает с предыдущей записью, поэтому ждём по seq (4 = СОЗДАНА
        // + 2×STARTED + COMPLETED), а не по name.
        awaitSeq(taskId, 4L);
        JsonNode state = getState(taskId).get("state");
        assertThat(state.get("id").asText())
                .as("остаточный активный шаг (DEC-005)").isEqualTo(STEP_B);
        assertThat(state.get("name").asText()).isEqualTo(STEP_B_NAME);
    }

    @Test
    @DisplayName("две ветки: COMPLETED(stepB) после COMPLETED(stepA) → state = {undefined, «НЕ ОПРЕДЕЛЕНО»}")
    void completedOfLastBranchFallsBackToUndefined() throws Exception {
        UUID taskId = createTask("Две ветки (оба COMPLETED)", Urgency.LOW);
        String pi = UUID.randomUUID().toString();

        publishNodeEvent("ps-bl-1", pi, taskId, "STARTED", STEP_A, STEP_A_NAME);
        awaitState(taskId, STEP_A, STEP_A_NAME);
        publishNodeEvent("ps-bl-2", pi, taskId, "STARTED", STEP_B, STEP_B_NAME);
        awaitState(taskId, STEP_B, STEP_B_NAME);
        publishNodeEvent("ps-bl-3", pi, taskId, "COMPLETED", STEP_A, STEP_A_NAME);
        awaitSeq(taskId, 4L); // {stepB, «Шаг Б»}
        publishNodeEvent("ps-bl-4", pi, taskId, "COMPLETED", STEP_B, STEP_B_NAME);

        awaitState(taskId, "undefined", "НЕ ОПРЕДЕЛЕНО");
        assertThat(getState(taskId).get("seq").asLong()).isEqualTo(5L);
    }

    // ---------------------------------------------------------------
    // PROCESS_COMPLETED, дедупликация, цикл
    // ---------------------------------------------------------------

    @Test
    @DisplayName("PROCESS_COMPLETED при активных шагах → state = {id: completed, name: «ЗАВЕРШЕНО»}")
    void processCompletedWithActiveStepsMapsToCompleted() throws Exception {
        UUID taskId = createTask("PROCESS_COMPLETED (есть активные)", Urgency.LOW);
        String pi = UUID.randomUUID().toString();

        publishNodeEvent("ps-pc-1", pi, taskId, "STARTED", STEP_A, STEP_A_NAME);
        awaitState(taskId, STEP_A, STEP_A_NAME);

        publishProcessCompleted("ps-pc-2", pi, taskId);

        awaitState(taskId, "completed", "ЗАВЕРШЕНО");
        JsonNode state = getState(taskId).get("state");
        assertThat(state.get("id").asText()).isEqualTo("completed");
        assertThat(state.get("name").asText()).isEqualTo("ЗАВЕРШЕНО");
    }

    @Test
    @DisplayName("повторный STARTED (тот же CloudEvent.id) не дублирует: activeCount == 1 (одиночный COMPLETED → undefined)")
    void duplicateStartedEventIsDeduplicatedTrackerCountsOnce() throws Exception {
        UUID taskId = createTask("Дедупликация STARTED", Urgency.LOW);
        String pi = UUID.randomUUID().toString();

        publishNodeEvent("ps-dup-1", pi, taskId, "STARTED", STEP_A, STEP_A_NAME);
        awaitState(taskId, STEP_A, STEP_A_NAME);

        // Повторная доставка того же события (тот же CloudEvent.id, at-least-once)
        publishNodeEvent("ps-dup-1", pi, taskId, "STARTED", STEP_A, STEP_A_NAME);
        // дубль не применяется: seq == 2 (СОЗДАНА + STARTED), дубля записи нет
        Thread.sleep(500);
        JsonNode state = getState(taskId);
        assertThat(state.get("seq").asLong()).isEqualTo(2L);
        assertThat(getHistory(taskId).size()).isEqualTo(2);

        // Одиночный COMPLETED снимает единственный активный шаг → «НЕ ОПРЕДЕЛЕНО».
        // Если бы дубликат увеличил activeCount до 2, состояние осталось бы
        // {stepA, …} — это и есть проверка activeCount == 1.
        publishNodeEvent("ps-dup-2", pi, taskId, "COMPLETED", STEP_A, STEP_A_NAME);
        awaitState(taskId, "undefined", "НЕ ОПРЕДЕЛЕНО");
    }

    @Test
    @DisplayName("цикл: STARTED X → COMPLETED X → STARTED X → снова state = {X, …}")
    void stepCanBeStartedAgainAfterCompletion() throws Exception {
        UUID taskId = createTask("Цикл шага", Urgency.LOW);
        String pi = UUID.randomUUID().toString();

        publishNodeEvent("ps-cycle-1", pi, taskId, "STARTED", STEP_A, STEP_A_NAME);
        awaitState(taskId, STEP_A, STEP_A_NAME);
        publishNodeEvent("ps-cycle-2", pi, taskId, "COMPLETED", STEP_A, STEP_A_NAME);
        awaitState(taskId, "undefined", "НЕ ОПРЕДЕЛЕНО");

        // повторный вход в тот же шаг (цикл процесса)
        publishNodeEvent("ps-cycle-3", pi, taskId, "STARTED", STEP_A, STEP_A_NAME);

        awaitState(taskId, STEP_A, STEP_A_NAME);
        assertThat(getState(taskId).get("seq").asLong()).isEqualTo(4L);
    }

    // ---------------------------------------------------------------
    // TASK_* → unknown, трекер не трогает
    // ---------------------------------------------------------------

    @Test
    @DisplayName("TASK_* → state = {id: unknown, name: «! key»}; трекер не трогает (последующий COMPLETED → undefined)")
    void taskLevelEventMapsToUnknownStateAndDoesNotTouchTracker() throws Exception {
        UUID taskId = createTask("Task-level event", Urgency.LOW);
        String pi = UUID.randomUUID().toString();

        // task-уровневое событие (taskId Camunda не null, taskName нет)
        publishTaskLevelEvent("ps-tl-1", pi, taskId, "TASK_CREATED", STEP_A);

        awaitState(taskId, "unknown", "! " + STEP_A);

        // TASK_* не добавляет шагу в трекер: COMPLETED(X) без предшествующего
        // STARTED не оставляет активного шага → «НЕ ОПРЕДЕЛЕНО» (no-op трекера)
        publishNodeEvent("ps-tl-2", pi, taskId, "COMPLETED", STEP_A, null);

        awaitState(taskId, "undefined", "НЕ ОПРЕДЕЛЕНО");
    }

    // ---------------------------------------------------------------
    // Задача без процесса, форма истории
    // ---------------------------------------------------------------

    @Test
    @DisplayName("новая задача без процесса: state = {id: initial, name: «СОЗДАНА»}, acknoledged=true")
    void newTaskHasInitialStateWithIdInitial() throws Exception {
        UUID taskId = createTask("Без процесса", Urgency.LOW);

        JsonNode current = getState(taskId);
        assertThat(current.get("seq").asLong()).isEqualTo(1L);
        JsonNode state = current.get("state");
        assertThat(state.get("id").asText()).isEqualTo("initial");
        assertThat(state.get("name").asText()).isEqualTo("СОЗДАНА");

        // клик-сигнал — только из state.id (отдельного флага нет, ADR-004 superseded):
        // id системный → UI рендерит обычный текст; acknoledged — по state.id (ADR-006 §4)
        JsonNode task = getTask(taskId);
        assertThat(task.get("acknoledged").asBoolean()).isTrue();
        assertThat(task.has("hasActiveStep")).isFalse();
    }

    @Test
    @DisplayName("GET /history: форма state {id, name} во всех записях, append-only порядок (СОЗДАНА → шаг → НЕ ОПРЕДЕЛЕНО → ЗАВЕРШЕНО)")
    void historyCarriesProcessStepShapeInAppendOnlyOrder() throws Exception {
        UUID taskId = createTask("История в форме ProcessStep", Urgency.MEDIUM);
        String pi = UUID.randomUUID().toString();

        publishNodeEvent("ps-h-1", pi, taskId, "STARTED", STEP_A, STEP_A_NAME);
        publishNodeEvent("ps-h-2", pi, taskId, "COMPLETED", STEP_A, STEP_A_NAME);
        publishProcessCompleted("ps-h-3", pi, taskId);

        awaitSeq(taskId, 4L);
        JsonNode history = getHistory(taskId);
        assertThat(history.size()).isEqualTo(4);
        // append-only: seq 1..4, форма state = объект {id, name} в каждой записи
        assertHistoryState(history, 0, "initial", "СОЗДАНА");
        assertHistoryState(history, 1, STEP_A, STEP_A_NAME);
        assertHistoryState(history, 2, "undefined", "НЕ ОПРЕДЕЛЕНО");
        assertHistoryState(history, 3, "completed", "ЗАВЕРШЕНО");
        for (JsonNode record : history) {
            assertThat(record.get("taskId").asText()).isEqualTo(taskId.toString());
            assertThat(record.has("sourceEventId")).isFalse();
        }
    }

    // ---------------------------------------------------------------
    // Хелперы: события (конвенция TaskEventConsumerIT)
    // ---------------------------------------------------------------

    /** Node-level событие ({@code STARTED}/{@code COMPLETED}) с taskName. */
    private void publishNodeEvent(String eventId, String pi, UUID businessKey,
                                  String eventType, String taskDefinitionKey,
                                  String taskName) throws Exception {
        TaskEventPayload data = new TaskEventPayload(
                pi, null, taskDefinitionKey, eventType, Instant.now(),
                businessKey.toString(), taskName);
        publish(eventId, pi, taskDefinitionKey, eventType, data);
    }

    /** Task-level событие ({@code TASK_*}): taskId Camunda не null, taskName нет. */
    private void publishTaskLevelEvent(String eventId, String pi, UUID businessKey,
                                       String eventType, String taskDefinitionKey)
            throws Exception {
        TaskEventPayload data = new TaskEventPayload(
                pi, UUID.randomUUID().toString(), taskDefinitionKey, eventType,
                Instant.now(), businessKey.toString(), null);
        publish(eventId, pi, taskDefinitionKey, eventType, data);
    }

    /** Process-level {@code PROCESS_COMPLETED}: key и taskName — null. */
    private void publishProcessCompleted(String eventId, String pi, UUID businessKey)
            throws Exception {
        TaskEventPayload data = new TaskEventPayload(
                pi, null, null, "PROCESS_COMPLETED", Instant.now(), businessKey.toString(), null);
        publish(eventId, pi, null, "PROCESS_COMPLETED", data);
    }

    private void publish(String eventId, String pi, String taskDefinitionKey,
                         String eventType, TaskEventPayload data) throws Exception {
        CloudEvent event = new CloudEvent(
                "1.0", eventId, "process-engine",
                "net.tyt.process.task." + typeSuffix(eventType),
                pi + ":" + (taskDefinitionKey == null ? "null" : taskDefinitionKey),
                Instant.now(), "application/json", data);
        kafkaTemplate.send(TOPIC, objectMapper.writeValueAsString(event)).get();
    }

    private static String typeSuffix(String eventType) {
        return switch (eventType) {
            case "STARTED" -> "started";
            case "TASK_CREATED" -> "task-created";
            case "TASK_COMPLETED" -> "task-completed";
            case "COMPLETED" -> "completed";
            case "PROCESS_COMPLETED" -> "process-completed";
            default -> eventType.toLowerCase();
        };
    }

    // ---------------------------------------------------------------
    // Хелперы: HTTP и ожидание состояний
    // ---------------------------------------------------------------

    private UUID createTask(String name, Urgency urgency) throws Exception {
        String body = "{\"name\":\"" + name + "\",\"urgency\":\"" + urgency.name()
                + "\",\"assignee\":null}";
        HttpExchange response = exchange("POST", base() + "/api/v1/tasks", body);
        assertThat(response.status()).isEqualTo(201);
        return UUID.fromString(response.body().get("id").asText());
    }

    private JsonNode getState(UUID taskId) throws Exception {
        HttpExchange response = exchange("GET",
                base() + "/api/v1/tasks/" + taskId + "/state", null);
        assertThat(response.status()).isEqualTo(200);
        return response.body();
    }

    private JsonNode getHistory(UUID taskId) throws Exception {
        HttpExchange response = exchange("GET",
                base() + "/api/v1/tasks/" + taskId + "/history", null);
        assertThat(response.status()).isEqualTo(200);
        return response.body();
    }

    private JsonNode getTask(UUID taskId) throws Exception {
        HttpExchange response = exchange("GET", base() + "/api/v1/tasks/" + taskId, null);
        assertThat(response.status()).isEqualTo(200);
        return response.body();
    }

    private JsonNode findEntryById(JsonNode page, String taskId) {
        for (JsonNode entry : page.get("content")) {
            if (entry.get("task").get("id").asText().equals(taskId)) {
                return entry;
            }
        }
        return null;
    }

    /** Ожидание состояния по id И name (id отличает состояния с одинаковым name). */
    private void awaitState(UUID taskId, String expectedStateId, String expectedStateName)
            throws Exception {
        long deadline = System.nanoTime() + AWAIT_TIMEOUT.toNanos();
        while (System.nanoTime() < deadline) {
            try {
                JsonNode state = getState(taskId).get("state");
                if (expectedStateId.equals(state.get("id").asText())
                        && expectedStateName.equals(state.get("name").asText())) {
                    return;
                }
            } catch (Exception ignore) {
                // потребитель ещё не применил событие — повторяем
            }
            Thread.sleep(200);
        }
        JsonNode current = getState(taskId);
        throw new AssertionError("Задача " + taskId + " не достигла состояния "
                + expectedStateId + "/" + expectedStateName + "; фактически: "
                + current.get("state"));
    }

    /** Ожидание применения заданного количества записей (по seq, конвенция
     *  {@code TaskEventConsumerIT#awaitSeq}). */
    private void awaitSeq(UUID taskId, long expectedSeq) throws Exception {
        long deadline = System.nanoTime() + AWAIT_TIMEOUT.toNanos();
        while (System.nanoTime() < deadline) {
            try {
                if (getState(taskId).get("seq").asLong() == expectedSeq) {
                    return;
                }
            } catch (Exception ignore) {
                // потребитель ещё не применил событие — повторяем
            }
            Thread.sleep(200);
        }
        JsonNode current = getState(taskId);
        throw new AssertionError("Задача " + taskId + " не достигла seq=" + expectedSeq
                + "; фактически: seq=" + current.get("seq").asLong()
                + ", state=" + current.get("state"));
    }

    private void assertHistoryState(JsonNode history, int index, String expectedStateId,
                                    String expectedStateName) {
        JsonNode record = history.get(index);
        assertThat(record.get("seq").asLong()).isEqualTo(index + 1L);
        JsonNode state = record.get("state");
        assertThat(state.isObject())
                .as("state записи %d — объект {id, name} (ADR-006)", index).isTrue();
        assertThat(state.get("id").asText()).isEqualTo(expectedStateId);
        assertThat(state.get("name").asText()).isEqualTo(expectedStateName);
    }

    private HttpExchange exchange(String method, String url, String jsonBody)
            throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .method(method, jsonBody == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8));
        if (jsonBody != null) {
            builder.header("Content-Type", "application/json");
        }
        HttpResponse<String> response = http.send(builder.build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        return new HttpExchange(response.statusCode(), objectMapper.readTree(response.body()));
    }

    private String base() {
        return "http://127.0.0.1:" + port;
    }

    private record HttpExchange(int status, JsonNode body) {
    }
}
