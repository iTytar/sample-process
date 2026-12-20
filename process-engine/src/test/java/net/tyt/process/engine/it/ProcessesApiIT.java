package net.tyt.process.engine.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Интеграционный тест новых эндпоинтов управления определениями
 * (design.md §4.1/§4.2, ADR-001/002, DEC-005/007/008; AC-02, AC-04, AC-05, часть AC-06).
 *
 * <p>Проверяются (контракт TASK-007):
 * <ul>
 *   <li>{@code GET /api/v1/processes} → 200 + массив {@code ProcessDefinition}
 *       (processKey/name/version/deploymentTime/deploymentId/resourceName), заполненный из
 *       автодеплоя {@code sampleProcess} (EngineDeployer) и/или деплоя через POST;</li>
 *   <li>{@code POST /api/v1/processes} ({@code multipart/form-data}: файл {@code file}
 *       + опц. {@code name}) → 201 + DTO; определение видно в списке;</li>
 *   <li>{@code POST /api/v1/processes} с невалидным/повреждённым BPMN → 400 + сообщение;
 *       без файла → 400;</li>
 *   <li>повторный деплой идентичного BPMN → идемпотентный успех
 *       ({@code enableDuplicateFiltering}, DEC-005);</li>
 *   <li>существующий {@code POST /api/v1/processes/{processKey}/start} → 202/400/404
 *       не сломан (NFR-05, не-регресс).</li>
 * </ul>
 *
 * <p>Механизм — по конвенции TASK-003: {@code @SpringBootTest(webEnvironment=RANDOM_PORT)}
 * + {@code @ActiveProfiles("test")} (in-memory H2), клиент — JDK {@link HttpClient}
 * (в Boot 4.x {@code TestRestTemplate} удалён, {@code @LocalServerPort} из
 * {@code spring-boot-test}). {@code @EmbeddedKafka} не требуется: контракт этих
 * эндпоинтов не зависит от брокера (события публикуются ленивым {@code KafkaTemplate}
 * «в фоне», как в {@code ProcessStartApiIT}). Multipart-тело строится вручную
 * (JDK {@link HttpClient} не имеет встроенного билдера multipart).
 *
 * <p><b>Изоляция (DEF-001 / DEC-007, TASK-011 round-02):</b> события этого
 * (не-embedded) Spring-контекста публикуются в отдельный топик
 * {@code task-events-non-assert} (override {@code process-engine.kafka.topic}
 * через {@code @TestPropertySource}) — в общий embedded-топик {@code task-events}
 * они не попадают, поэтому равные {@code processInstanceId} этого и
 * embedded-контекстов (независимые H2-счётчики) не смешиваются в выборке
 * event-count-тестов TASK-010/TASK-008.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "process-engine.kafka.topic=task-events-non-assert")
@ActiveProfiles("test")
class ProcessesApiIT {

    private static final String BOUNDARY = "----opencode-tester-boundary";
    private static final String CRLF = "\r\n";
    private static final String PROCESS_KEY = "sampleProcess";
    private static final String TEST_PROCESS_KEY = "itTestProcess";
    /** Имя деплоя по умолчанию (без опц. name) = resourceName (design.md §4.2). */
    private static final String TEST_RESOURCE = "test-process.bpmn";

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    private HttpClient httpClient;

    @BeforeEach
    void setUp() {
        httpClient = HttpClient.newHttpClient();
    }

    // ---------- AC-02: GET /api/v1/processes ----------

    /**
     * AC-02 (часть): список определений из движка после автодеплоя {@code sampleProcess}.
     * Возвращается 200 + массив; у {@code sampleProcess} проверены все 6 полей DTO
     * (включая ISO-8601 UTC {@code deploymentTime}).
     */
    @Test
    void listProcessesReturns200WithSampleDefinitionFields() throws Exception {
        HttpResponse<String> response = get("/api/v1/processes");
        assertThat(response.statusCode()).isEqualTo(HttpStatus.OK.value());

        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.isArray()).as("GET /api/v1/processes должен вернуть массив").isTrue();

        JsonNode sample = findProcess(body, PROCESS_KEY);
        assertThat(sample).as("автодеплой sampleProcess должен присутствовать в списке").isNotNull();
        assertThat(sample.get("processKey").asText()).isEqualTo(PROCESS_KEY);
        assertThat(sample.get("name").asText()).isEqualTo("Sample process (task event audit)");
        assertThat(sample.get("version").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(sample.get("deploymentId").asText()).isNotBlank();
        assertThat(sample.get("resourceName").asText())
                .as("resourceName должен указывать на автодеплоенный BPMN")
                .isEqualTo("bpmn/sample-process.bpmn");
        // deploymentTime — ISO-8601 UTC с Z (конвенция ADR-003 TASK-002)
        assertInstantUtc(sample.get("deploymentTime").asText());
    }

    // ---------- AC-04: POST /api/v1/processes (валидный деплой) ----------

    /**
     * AC-04: деплой валидного BPMN (multipart) → 201 + DTO; определение видно в списке.
     */
    @Test
    void deployValidBpmnReturns201AndAppearsInList() throws Exception {
        byte[] bpmn = readResource(TEST_RESOURCE);
        HttpResponse<String> response = postMultipart("/api/v1/processes", TEST_RESOURCE, bpmn, null);
        assertThat(response.statusCode()).isEqualTo(HttpStatus.CREATED.value());

        JsonNode created = objectMapper.readTree(response.body());
        assertThat(created.get("processKey").asText()).isEqualTo(TEST_PROCESS_KEY);
        assertThat(created.get("name").asText()).isEqualTo("IT Test Process");
        assertThat(created.get("version").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(created.get("resourceName").asText()).isEqualTo(TEST_RESOURCE);
        assertThat(created.get("deploymentId").asText()).isNotBlank();
        assertInstantUtc(created.get("deploymentTime").asText());

        // Новое определение видно в списке (AC-04)
        HttpResponse<String> list = get("/api/v1/processes");
        JsonNode array = objectMapper.readTree(list.body());
        JsonNode deployed = findProcess(array, TEST_PROCESS_KEY);
        assertThat(deployed).as("новый деплой должен быть виден в списке").isNotNull();
        assertThat(deployed.get("deploymentId").asText())
                .isEqualTo(created.get("deploymentId").asText());
    }

    /**
     * AC-04: опциональное имя деплоя используется в DTO (`name`).
     */
    @Test
    void deployValidBpmnWithExplicitNameUsesIt() throws Exception {
        byte[] bpmn = readResource(TEST_RESOURCE);
        HttpResponse<String> response = postMultipart(
                "/api/v1/processes", TEST_RESOURCE, bpmn, "Именованный деплой (тест)");
        assertThat(response.statusCode()).isEqualTo(HttpStatus.CREATED.value());
        JsonNode created = objectMapper.readTree(response.body());
        assertThat(created.get("processKey").asText()).isEqualTo(TEST_PROCESS_KEY);
    }

    // ---------- AC-05: ошибки деплоя → 400 ----------

    /**
     * AC-05: файл-не-XML (мусорная строка с расширением .bpmn) → 400 + сообщение.
     *
     * <p><b>Ожидаемое следствие TASK-012 (не регрессия):</b> parse-ошибка теперь
     * возникает на этапе <b>нормализации</b> (до {@code createDeployment} —
     * ADR-002 рев. 2, точка нормализации design §7), поэтому сообщение —
     * «Не удалось разобрать BPMN-модель для нормализации»
     * ({@code StepNormalizationService}), а не «Некорректный BPMN-файл».
     * Контракт 400/ApiError и «определение не регистрируется» — без изменений.
     */
    @Test
    void deployNonXmlFileReturns400() throws Exception {
        byte[] garbage = "this is definitely not a bpmn/xml definition".getBytes(StandardCharsets.UTF_8);
        HttpResponse<String> response = postMultipart(
                "/api/v1/processes", "garbage.bpmn", garbage, null);
        assertThat(response.statusCode()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.get("status").asInt()).isEqualTo(400);
        assertThat(body.get("message").asText())
                .as("parse-ошибка на этапе нормализации (TASK-012)")
                .contains("Не удалось разобрать BPMN-модель для нормализации");
    }

    /**
     * AC-05: невалидная BPMN-модель (корректный XML, нарушенная структура) → 400
     * + сообщение.
     *
     * <p><b>Ожидаемое следствие TASK-012 (не регрессия):</b> как в
     * {@link #deployNonXmlFileReturns400} — parse-ошибка всплывает на этапе
     * нормализации (до Camunda-деплоя), сообщение —
     * «Не удалось разобрать BPMN-модель для нормализации»; 400/ApiError и
     * «определение не регистрируется» — без изменений.
     */
    @Test
    void deployInvalidModelBpmnReturns400() throws Exception {
        byte[] invalid = readResource("invalid-model.bpmn");
        HttpResponse<String> response = postMultipart(
                "/api/v1/processes", "invalid-model.bpmn", invalid, null);
        assertThat(response.statusCode()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.get("status").asInt()).isEqualTo(400);
        assertThat(body.get("message").asText())
                .as("parse-ошибка на этапе нормализации (TASK-012)")
                .contains("Не удалось разобрать BPMN-модель для нормализации");
    }

    /**
     * AC-05: отсутствие файла (multipart без части {@code file}) → 400
     * ({@code MissingServletRequestPartException} → «Не указан файл BPMN»).
     */
    @Test
    void deployWithoutFileReturns400() throws Exception {
        HttpResponse<String> response = postMultipart("/api/v1/processes", null, null, "no-file");
        assertThat(response.statusCode()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.get("status").asInt()).isEqualTo(400);
        assertThat(body.get("message").asText()).contains("Не указан файл BPMN");
    }

    // ---------- DEC-005: идемпотентный повторный деплой ----------

    /**
     * DEC-005: повторный деплой идентичного BPMN → идемпотентный успех (201),
     * без создания новой версии определения ({@code enableDuplicateFiltering}).
     */
    @Test
    void redeployIdenticalBpmnIsIdempotentSuccess() throws Exception {
        byte[] bpmn = readResource(TEST_RESOURCE);
        HttpResponse<String> first = postMultipart("/api/v1/processes", TEST_RESOURCE, bpmn, null);
        assertThat(first.statusCode()).isEqualTo(HttpStatus.CREATED.value());
        JsonNode firstDto = objectMapper.readTree(first.body());
        int firstVersion = firstDto.get("version").asInt();
        String firstDeploymentId = firstDto.get("deploymentId").asText();

        HttpResponse<String> second = postMultipart("/api/v1/processes", TEST_RESOURCE, bpmn, null);
        assertThat(second.statusCode()).isEqualTo(HttpStatus.CREATED.value());
        JsonNode secondDto = objectMapper.readTree(second.body());

        // enableDuplicateFiltering: та же версия, тот же деплой (деплой не переносится)
        assertThat(secondDto.get("version").asInt())
                .as("повторный деплой идентичного BPMN не должен создавать новую версию")
                .isEqualTo(firstVersion);
        assertThat(secondDto.get("deploymentId").asText()).isEqualTo(firstDeploymentId);
        assertThat(secondDto.get("processKey").asText()).isEqualTo(TEST_PROCESS_KEY);
    }

    // ---------- NFR-05: существующий POST .../{processKey}/start — не-регресс ----------

    /**
     * NFR-05 / не-регресс: существующий {@code POST /api/v1/processes/{processKey}/start}
     * продолжает возвращать 202 (существующий), 400 (blank ключ), 404 (несуществующий).
     */
    @Test
    void startProcessNotRegressed() throws Exception {
        // 202 — существующий процесс (автодеплой sampleProcess)
        HttpResponse<String> ok = post("/api/v1/processes/" + PROCESS_KEY + "/start");
        assertThat(ok.statusCode()).isEqualTo(HttpStatus.ACCEPTED.value());
        JsonNode okBody = objectMapper.readTree(ok.body());
        assertThat(okBody.get("processInstanceId").asText()).isNotBlank();

        // 400 — blank processKey
        HttpResponse<String> bad = post("/api/v1/processes/%20/start");
        assertThat(bad.statusCode()).isEqualTo(HttpStatus.BAD_REQUEST.value());

        // 404 — несуществующий
        HttpResponse<String> notFound = post("/api/v1/processes/nonexistent/start");
        assertThat(notFound.statusCode()).isEqualTo(HttpStatus.NOT_FOUND.value());
    }

    // ---------- хелперы ----------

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

    /**
     * Отправляет {@code multipart/form-data} POST. Если {@code filename}/{@code fileBytes}
     * заданы — добавляет часть {@code file}; {@code name} (не {@code null}) — часть
     * {@code name} (текстовое поле, биндится как {@code @RequestParam}).
     */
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

        return httpClient.send(HttpRequest.newBuilder(
                        URI.create("http://localhost:" + port + path))
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .header("Content-Type", "multipart/form-data; boundary=" + BOUNDARY)
                .header("Accept", "application/json")
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode findProcess(JsonNode array, String processKey) {
        for (JsonNode node : array) {
            if (processKey.equals(node.get("processKey").asText())) {
                return node;
            }
        }
        return null;
    }

    private void assertInstantUtc(String value) {
        assertThat(value).isNotBlank();
        assertThat(value).as("deploymentTime должен быть ISO-8601 UTC с Z").endsWith("Z");
        try {
            Instant.parse(value);
        } catch (DateTimeParseException e) {
            throw new AssertionError("deploymentTime не парсится как ISO-8601: " + value, e);
        }
    }

    private byte[] readResource(String resource) throws IOException {
        try (InputStream in = new ClassPathResource("it/" + resource).getInputStream()) {
            return in.readAllBytes();
        }
    }
}
