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
import net.tyt.process.model.event.CloudEvent;
import net.tyt.process.model.event.TaskEventPayload;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * End-to-end сценарий AC-04 (TASK-008, ADR-004/005/009, DEC-001/DEC-003/DEC-012/DEC-014):
 * статус задачи проставляется <b>из события движка</b> через Kafka-потребитель
 * {@code process-model} (topic {@code task-events}, embedded-брокер) и
 * корреляцию по {@code data.businessKey} (== id задачи).
 *
 * <p>Так как {@code process-engine} и {@code process-model} — отдельные
 * Spring Boot-приложения в отдельных Maven-модулях, сквозной сценарий AC-04
 * воспроизводится публикацией в topic {@code task-events} тех же
 * structured-CloudEvents, которые публикует движок (зеркальный контракт
 * {@code event.CloudEvent}/{@code event.TaskEventPayload}). Проверяется:
 * <ul>
 *   <li>задача создаётся в состоянии «СОЗДАНА»; <b>состояние задачи — явный
 *       маппинг по типу события</b> (ADR-009, ревизия 5, DEC-020/DEC-020-a):
 *       {@code PROCESS_COMPLETED} → <b>«ЗАВЕРШЕНО»</b> (DEC-019/020 — всегда,
 *       независимо от {@code taskStatus}); {@code COMPLETED} →
 *       <b>«НЕ ОПРЕДЕЛЕНО»</b> (DEC-020 — всегда, без фолбэка {@code ! <key>});
 *       прочие промежуточные ({@code STARTED}/{@code TASK_*}) → {@code taskStatus}
 *       при непустом (например «На согласовании», DEC-013), при пустом +
 *       {@code taskDefinitionKey} → <b>{@code "! " + taskDefinitionKey}</b>
 *       (DEC-020-a — фолбэк только для {@code STARTED}); <b>постоянного
 *       «НЕ ОПРЕДЕЛЕНО» больше нет</b> (DEC-012/DEC-015);</li>
 *   <li>демо-цепочка {@code STARTED → COMPLETED → PROCESS_COMPLETED} (DEC-016,
 *       ADR-010) с непустым {@code taskStatus} (DEC-013) — состояние
 *       <b>«На согласовании» → «НЕ ОПРЕДЕЛЕНО» → «ЗАВЕРШЕНО»</b> (ревизия 5,
 *       DEC-020); {@code sourceEventId} не выводится в DTO (NFR-05);</li>
 *   <li>корреляция по {@code businessKey} (только задача с совпавшим id
 *       обновляется) + <b>резервная ветка по {@code processInstanceId}</b>
 *       (ADR-007 §5.3), когда {@code businessKey} не разрешил задачу;</li>
 *   <li><b>резервная запись {@code processInstanceId}</b> на задачу, если он
 *       ещё {@code null} (ADR-007 §5.5, AC-08); {@code processKey} при этом
 *       остаётся {@code null} (в событии его нет);</li>
 *   <li>дедупликация по {@code sourceEventId} (повторная публикация события не
 *       создаёт дубль записи состояния).</li>
 * </ul>
 *
 * <p>Файловый H2 во временном каталоге ({@code @DynamicPropertySource}); топик —
 * {@code task-events} (@EmbeddedKafka, {@code auto-offset-reset=earliest}).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EmbeddedKafka(partitions = 1, topics = "task-events")
class TaskEventConsumerIT {

    private static final String TOPIC = "task-events";
    private static final Duration AWAIT_TIMEOUT = Duration.ofSeconds(20);
    /** processVariable {@code taskStatus} демо-процесса (DEC-013). */
    private static final String TASK_STATUS = "На согласовании";
    private static final String TASK_DEFINITION_KEY = "sampleTask";
    private static final String COMPLETED_STATE = "ЗАВЕРШЕНО";

    @TempDir
    static Path itDir;

    @LocalServerPort
    int port;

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
                () -> "jdbc:h2:file:" + itDir.resolve("it").resolve("tasks") + ";DB_CLOSE_DELAY=-1");
    }

    /**
     * AC-04/AC-09 (основной сценарий, ревизия 5 — DEC-020/DEC-020-a, ADR-009):
     * задача «СОЗДАНА»; применяется демо-цепочка событий
     * (STARTED → COMPLETED → PROCESS_COMPLETED) с {@code businessKey} == id задачи
     * и непустым {@code data.taskStatus} == «На согласовании». По ревизии 5
     * (DEC-020/DEC-020-a) состояние по каждому событию — <b>явный маппинг по типу
     * события</b>: {@code STARTED} → «На согласовании» ({@code taskStatus}),
     * {@code COMPLETED} → «НЕ ОПРЕДЕЛЕНО», {@code PROCESS_COMPLETED} → «ЗАВЕРШЕНО»
     * (DEC-019/020). История содержит 4 записи (СОЗДАНА + 3 события) в корректном
     * порядке; {@code sourceEventId} не выводится в DTO.
     */
    @Test
    void consumerAppliesProcessEventsUpToCompletedState() throws Exception {
        UUID taskId = createTask("Сквозной сценарий", Urgency.MEDIUM);

        // Начальное состояние «СОЗДАНА» (seq=1)
        assertState(taskId, "СОЗДАНА", 1L);

        String pi = UUID.randomUUID().toString();
        publish("started-1", pi, taskId, "STARTED", true, TASK_STATUS);
        publish("completed-1", pi, taskId, "COMPLETED", true, TASK_STATUS);
        publish("process-completed-1", pi, taskId, "PROCESS_COMPLETED", true, TASK_STATUS);

        // Ждём применения всех 4 записей (СОЗДАНА + STARTED + COMPLETED +
        // PROCESS_COMPLETED): seq == 4L. По rev5 состояния событий различны, но
        // ожидание по seq остаётся наиболее надёжным (устраняет race condition,
        // DEC-018).
        awaitSeq(taskId, 4L);
        JsonNode current = getState(taskId);
        assertThat(current.get("seq").asLong()).isEqualTo(4L);
        // sourceEventId не выводится в DTO (NFR-05)
        assertThat(current.has("sourceEventId")).isFalse();

        // История — корректный порядок и содержимое (ревизия 5, AC-09/DEC-020):
        // СОЗДАНА → «На согласовании» (STARTED) → «НЕ ОПРЕДЕЛЕНО» (COMPLETED) →
        // «ЗАВЕРШЕНО» (PROCESS_COMPLETED).
        JsonNode history = getHistory(taskId);
        assertThat(history.size()).isEqualTo(4);
        assertHistoryState(history, 0, "СОЗДАНА");
        assertHistoryState(history, 1, TASK_STATUS);
        assertHistoryState(history, 2, "НЕ ОПРЕДЕЛЕНО");
        assertHistoryState(history, 3, COMPLETED_STATE);
        // sourceEventId не выводится ни в одной записи истории (NFR-05)
        for (JsonNode record : history) {
            assertThat(record.has("sourceEventId")).isFalse();
        }

        // Резервная запись processInstanceId (ADR-007 §5.5): задача не была
        // привязана эндпоинтом, потребитель записал инстанс из события (AC-08).
        JsonNode task = getTask(taskId);
        assertThat(task.get("processInstanceId").asText()).isEqualTo(pi);
        // processKey из события недоступен → null (ADR-007 §5.5)
        assertThat(task.get("processKey").isNull()).isTrue();
    }

    /**
     * AC-09 (ревизия 3, DEC-012): источник состояния — {@code data.taskStatus}.
     * Событие с непустым {@code taskStatus} → состояние задачи = {@code taskStatus}
     * (смысловой статус вместо имени {@code eventType} / «НЕ ОПРЕДЕЛЕНО»).
     */
    @Test
    void consumerUsesTaskStatusAsStateWhenPresent() throws Exception {
        UUID taskId = createTask("Источник taskStatus", Urgency.MEDIUM);
        String pi = UUID.randomUUID().toString();

        publish("status-1", pi, taskId, "STARTED", true, TASK_STATUS);

        awaitState(taskId, TASK_STATUS);
        assertHistoryState(getHistory(taskId), 1, TASK_STATUS);
    }

    /**
     * AC-09 (ревизия 5, DEC-020-a): fallback — при пустом/отсутствующем
     * {@code taskStatus} на событии <b>{@code STARTED}</b>, но заданном
     * {@code taskDefinitionKey} → состояние <b>{@code "! " + taskDefinitionKey}</b>
     * (не имя {@code eventType}, не «НЕ ОПРЕДЕЛЕНО»). По DEC-020-a фолбэк
     * {@code ! <key>} применяется <b>только</b> к {@code STARTED}.
     */
    @Test
    void consumerFallsBackToNotDefinitionKeyWhenTaskStatusBlank() throws Exception {
        UUID taskId = createTask("Fallback !ключ", Urgency.LOW);
        String pi = UUID.randomUUID().toString();

        // Событие STARTED с taskStatus = null, taskDefinitionKey = sampleTask → «! sampleTask»
        publish("fallback-1", pi, taskId, "STARTED", true, (String) null);

        awaitState(taskId, "! " + TASK_DEFINITION_KEY);
        assertHistoryState(getHistory(taskId), 1, "! " + TASK_DEFINITION_KEY);
    }

    /**
     * AC-09 (ревизия 3, DEC-014): при пустых {@code taskStatus} <b>и</b>
     * {@code taskDefinitionKey} (процесс-уровневое {@code PROCESS_COMPLETED}) →
     * состояние <b>«ЗАВЕРШЕНО»</b> (не {@code ! null}, не «НЕ ОПРЕДЕЛЕНО»,
     * не сохранять предыдущее).
     */
    @Test
    void consumerUsesCompletedWhenTaskStatusAndKeyBlank() throws Exception {
        UUID taskId = createTask("Завершено", Urgency.LOW);
        String pi = UUID.randomUUID().toString();

        // process-уровневое PROCESS_COMPLETED: taskStatus=null, taskDefinitionKey=null
        publish("pc-blank-1", pi, taskId, "PROCESS_COMPLETED", true, null, null);

        awaitState(taskId, COMPLETED_STATE);
        assertHistoryState(getHistory(taskId), 1, COMPLETED_STATE);
    }

    /**
     * ADR-004: дедупликация по {@code sourceEventId} — повторная публикация того
     * же события не создаёт дубль записи состояния.
     */
    @Test
    void consumerDeduplicatesByIdempotentEventId() throws Exception {
        UUID taskId = createTask("Дедупликация", Urgency.LOW);

        String pi = UUID.randomUUID().toString();
        publish("dup-event-1", pi, taskId, "STARTED", true, TASK_STATUS);
        awaitState(taskId, TASK_STATUS);

        // Повторная доставка того же события (тот же CloudEvent.id)
        publish("dup-event-1", pi, taskId, "STARTED", true, TASK_STATUS);

        // уже применилось — статус не изменился, дубля записи нет
        JsonNode state = getState(taskId);
        assertThat(state.get("seq").asLong()).isEqualTo(2L);
        assertThat(getHistory(taskId).size()).isEqualTo(2);
    }

    /**
     * DEC-003 / ADR-002: корреляция по {@code businessKey} — событие обновляет
     * только задачу с совпавшим id, другие задачи не затрагиваются.
     */
    @Test
    void consumerCorrelatesByBusinessKeyOnly() throws Exception {
        UUID targetId = createTask("Целевая задача", Urgency.HIGH);
        UUID otherId = createTask("Другая задача", Urgency.HIGH);

        String pi = UUID.randomUUID().toString();
        publish("corr-event-1", pi, targetId, "STARTED", true, TASK_STATUS);
        awaitState(targetId, TASK_STATUS);

        // Только целевая задача обновлена
        assertThat(getState(targetId).get("seq").asLong()).isEqualTo(2L);
        assertThat(getState(otherId).get("seq").asLong()).isEqualTo(1L);
        assertThat(getState(otherId).get("state").asText()).isEqualTo("СОЗДАНА");
    }

    /**
     * ADR-007 §5.3 (ревизия 2, AC-04): <b>резервная корреляция по
     * {@code processInstanceId}</b>. Событие приходит с {@code businessKey == null}
     * (сценарий §5.6 п.2 — переменная {@code taskId} не попала в слушатель), но
     * у задачи уже записан {@code processInstanceId} (обратная связь
     * {@code POST /api/v1/tasks/{id}/process}, AC-08). Потребитель резолвит задачу
     * по {@code processInstanceId} и применяет событие → статус меняется.
     *
     * <p>Ревизия 3 (DEC-012/DEC-015): привязка эндпоинтом <b>не</b> создаёт запись
     * «НЕ ОПРЕДЕЛЕНО» — состояние остаётся «СОЗДАНА» (seq=1) до первого события.
     */
    @Test
    void consumerUsesReserveCorrelationByProcessInstanceIdWhenBusinessKeyMissing() throws Exception {
        UUID taskId = createTask("Резервная корреляция", Urgency.MEDIUM);
        String pi = UUID.randomUUID().toString();

        // Обратная связь: привязка задачи к инстансу (AC-08) — без записи состояния
        associateProcess(taskId, "sampleProcess", pi);
        assertState(taskId, "СОЗДАНА", 1L);

        // Событие с businessKey == null, но корректным processInstanceId
        publish("reserve-1", pi, null, "STARTED", true, TASK_STATUS);

        // Резервная ветка нашла задачу по processInstanceId → состояние обновилось
        awaitState(taskId, TASK_STATUS);
        assertState(taskId, TASK_STATUS, 2L);
    }

    /**
     * ADR-007 §5.5 (ревизия 2, AC-08): <b>резервная запись {@code processInstanceId}</b>
     * на задачу при первом событии, если синхронная обратная связь не дошла
     * (задача ещё не привязана). {@code processKey} из события недоступен → остаётся
     * {@code null}. После этого {@code launchable} у задачи — {@code false}
     * ({@code processInstanceId != null}), повторный запуск заблокирован (AC-08).
     */
    @Test
    void consumerWritesReserveProcessInstanceIdWhenTaskNotAssociated() throws Exception {
        UUID taskId = createTask("Резервная запись инстанса", Urgency.LOW);
        String pi = UUID.randomUUID().toString();

        publish("reserve-write-1", pi, taskId, "STARTED", true, TASK_STATUS);
        awaitState(taskId, TASK_STATUS);

        JsonNode task = getTask(taskId);
        assertThat(task.get("processInstanceId").asText()).isEqualTo(pi);
        assertThat(task.get("processKey").isNull()).isTrue();
        // резервно записанный инстанс → задача перестаёт быть запускаемой (AC-08)
        assertThat(task.get("launchable").asBoolean()).isFalse();
    }

    // ---------------------------------------------------------------
    // Хелперы
    // ---------------------------------------------------------------

    /**
     * Публикует structured-CloudEvents (зеркало контракта движка, ADR-004) с
     * заданным {@code taskStatus} и {@code taskDefinitionKey=sampleTask}
     * (node/task-уровень). {@code businessKey} == {@code null} — сценарий
     * «переменная taskId не попала в слушатель» (ADR-007 §5.6 п.2) для проверки
     * резервной ветки корреляции.
     */
    private void publish(String eventId, String processInstanceId, UUID businessKey,
                         String eventType, boolean nodeLevel, String taskStatus) throws Exception {
        publish(eventId, processInstanceId, businessKey, eventType, nodeLevel,
                TASK_DEFINITION_KEY, taskStatus);
    }

    /**
     * Публикует structured-CloudEvents с явно заданным {@code taskDefinitionKey}
     * (в т.ч. {@code null} — для процесс-уровневого {@code PROCESS_COMPLETED}).
     */
    private void publish(String eventId, String processInstanceId, UUID businessKey,
                         String eventType, boolean nodeLevel, String taskDefinitionKey,
                         String taskStatus) throws Exception {
        String taskId = nodeLevel ? null : UUID.randomUUID().toString();
        TaskEventPayload data = new TaskEventPayload(
                processInstanceId, taskId, taskDefinitionKey, eventType,
                Instant.now(), businessKey == null ? null : businessKey.toString(), taskStatus);
        CloudEvent event = new CloudEvent(
                "1.0", eventId, "process-engine",
                "net.tyt.process.task." + typeSuffix(eventType),
                processInstanceId + ":" + (taskDefinitionKey == null ? "null" : taskDefinitionKey),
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

    private UUID createTask(String name, Urgency urgency) throws Exception {
        String body = "{\"name\":\"" + name + "\",\"urgency\":\"" + urgency.name()
                + "\",\"assignee\":null}";
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create(base() + "/api/v1/tasks"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response = http.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertThat(response.statusCode()).isEqualTo(201);
        return UUID.fromString(objectMapper.readTree(response.body()).get("id").asText());
    }

    private JsonNode getState(UUID taskId) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create(base() + "/api/v1/tasks/" + taskId + "/state"))
                .GET().build();
        HttpResponse<String> response = http.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertThat(response.statusCode()).isEqualTo(200);
        return objectMapper.readTree(response.body());
    }

    private JsonNode getHistory(UUID taskId) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create(base() + "/api/v1/tasks/" + taskId + "/history"))
                .GET().build();
        HttpResponse<String> response = http.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertThat(response.statusCode()).isEqualTo(200);
        return objectMapper.readTree(response.body());
    }

    /** Читает задачу целиком (GET /api/v1/tasks/{id}) — поля процесса (AC-08/AC-10). */
    private JsonNode getTask(UUID taskId) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create(base() + "/api/v1/tasks/" + taskId))
                .GET().build();
        HttpResponse<String> response = http.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertThat(response.statusCode()).isEqualTo(200);
        return objectMapper.readTree(response.body());
    }

    /**
     * Обратная связь {@code POST /api/v1/tasks/{id}/process} (ADR-007 §4.3):
     * привязывает задачу к инстансу процесса (AC-08). По ревизии 3 (DEC-012/DEC-015)
     * <b>не</b> создаёт запись состояния — состояние до первого события остаётся
     * «СОЗДАНА». Ожидается 200.
     */
    private void associateProcess(UUID taskId, String processKey, String processInstanceId)
            throws Exception {
        String body = "{\"processKey\":\"" + processKey + "\",\"processInstanceId\":\""
                + processInstanceId + "\"}";
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create(base() + "/api/v1/tasks/" + taskId + "/process"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response = http.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertThat(response.statusCode()).isEqualTo(200);
    }

    private void assertState(UUID taskId, String state, long seq) throws Exception {
        JsonNode current = getState(taskId);
        assertThat(current.get("state").asText()).as("текущее состояние задачи").isEqualTo(state);
        assertThat(current.get("seq").asLong()).as("seq текущего состояния").isEqualTo(seq);
    }

    private void awaitState(UUID taskId, String expectedState) throws Exception {
        long deadline = System.nanoTime() + AWAIT_TIMEOUT.toNanos();
        while (System.nanoTime() < deadline) {
            try {
                JsonNode current = getState(taskId);
                if (expectedState.equals(current.get("state").asText())) {
                    return;
                }
            } catch (Exception ignore) {
                // потребитель ещё не применил событие — повторяем
            }
            Thread.sleep(200);
        }
        JsonNode current = getState(taskId);
        throw new AssertionError("Задача " + taskId + " не достигла состояния "
                + expectedState + "; фактически: " + current.get("state").asText());
    }

    /**
     * Ожидание применения заданного количества записей состояния (по {@code seq}).
     * Полезно, когда несколько событий (демо-цепочка STARTED → COMPLETED →
     * PROCESS_COMPLETED, DEC-016) несут один и тот же {@code taskStatus} (DEC-013):
     * метка состояния наступает уже на первом событии, а {@code seq} — единственный
     * надёжный признак, что <b>все</b> события применены (устраняет race condition,
     * DEC-018). Ожидается {@code seq == expectedSeq}.
     */
    private void awaitSeq(UUID taskId, long expectedSeq) throws Exception {
        long deadline = System.nanoTime() + AWAIT_TIMEOUT.toNanos();
        while (System.nanoTime() < deadline) {
            try {
                JsonNode current = getState(taskId);
                if (current.get("seq").asLong() == expectedSeq) {
                    return;
                }
            } catch (Exception ignore) {
                // потребитель ещё не применил событие — повторяем
            }
            Thread.sleep(200);
        }
        JsonNode current = getState(taskId);
        throw new AssertionError("Задача " + taskId + " не достигла seq=" + expectedSeq
                + "; фактически: " + current.get("seq").asLong() + " (state="
                + current.get("state").asText() + ")");
    }

    private void assertHistoryState(JsonNode history, int index, String expectedState) {
        JsonNode record = history.get(index);
        assertThat(record.get("seq").asLong()).isEqualTo(index + 1L);
        assertThat(record.get("state").asText()).isEqualTo(expectedState);
    }

    private String base() {
        return "http://127.0.0.1:" + port;
    }
}
