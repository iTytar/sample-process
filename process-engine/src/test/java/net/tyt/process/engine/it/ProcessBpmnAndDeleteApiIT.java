package net.tyt.process.engine.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;

import org.camunda.bpm.engine.HistoryService;
import org.camunda.bpm.engine.RuntimeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Интеграционный тест новых backend-эндпоинтов {@code process-engine} (design.md
 * §4.1/§4.2, ADR-002/003, DEC-003/004, AC-03/AC-04/AC-05/AC-06, NFR-05):
 *
 * <ul>
 *   <li>{@code GET /api/v1/processes/{processKey}/bpmn} → {@code 200 ProcessBpmnDto}
 *       (bpmnXml последней версии), {@code 404} (незадеплоенный/несуществующий ключ),
 *       {@code 400} (пустой/blank ключ); возврат <b>последней</b> версии после
 *       повторного деплоя изменённого BPMN (ADEC-003);</li>
 *   <li>{@code DELETE /api/v1/processes/{processKey}} → {@code 204} + каскадное
 *       удаление <b>всех</b> версий и инстансов/истории (ADR-003, DEC-004),
 *       {@code 404} при повторном/несуществующем ключе, {@code 400} при пустом;</li>
 *   <li>не-регресс (NFR-05): существующие {@code POST /api/v1/processes} (201/400)
 *       и {@code POST /api/v1/processes/{processKey}/start} (202/400/404) — не сломаны;
 *       {@code process-gateway}, {@code process-model}, {@code pom.xml} — не тронуты.</li>
 * </ul>
 *
 * <p>Каждый тест использует <b>уникальный</b> {@code processKey} (UUID-суффикс),
 * поэтому тесты не зависят от порядка и не конфликтуют с другими {@code *IT}
 * (общий Spring-контекст + in-memory H2 {@code jdbc:h2:mem:...${random.uuid}}).
 *
 * <p>Механизм — по конвенции TASK-007/TASK-008: {@code @SpringBootTest(
 * webEnvironment=RANDOM_PORT)} + {@code @ActiveProfiles("test")}, клиент — JDK
 * {@link HttpClient} (в Boot 4.x {@code TestRestTemplate} удалён,
 * {@code @LocalServerPort} из {@code spring-boot-test}). {@code @EmbeddedKafka} не
 * требуется: контракт этих эндпоинтов от брокера не зависит. Multipart-тело
 * строится вручную.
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
class ProcessBpmnAndDeleteApiIT {

    private static final String BOUNDARY = "----opencode-tester-boundary";
    private static final String CRLF = "\r\n";
    private static final String BPMN_NS = "http://www.omg.org/spec/BPMN/20100524/MODEL";

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private HistoryService historyService;

    @Autowired
    private RuntimeService runtimeService;

    private HttpClient httpClient;

    @BeforeEach
    void setUp() {
        httpClient = HttpClient.newHttpClient();
    }

    // ---------- GET /api/v1/processes/{processKey}/bpmn ----------

    /**
     * AC-03: валидный ключ деплоенного процесса → {@code 200} + {@code ProcessBpmnDto}:
     * {@code processKey}/{@code version}/{@code deploymentId}/{@code resourceName}/
     * {@code bpmnXml} (BPMN 2.0 XML, непустой, содержит {@code <process id="...">} и BPMN-namespace).
     */
    @Test
    void getBpmnValidKeyReturns200WithProcessBpmnDto() throws Exception {
        String key = uniqueKey("bpmnOk");
        deploy(key, "Get bpmn OK", false);

        HttpResponse<String> response = get("/api/v1/processes/" + key + "/bpmn");
        assertThat(response.statusCode()).isEqualTo(HttpStatus.OK.value());

        JsonNode dto = objectMapper.readTree(response.body());
        assertThat(dto.get("processKey").asText()).isEqualTo(key);
        assertThat(dto.get("version").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(dto.get("deploymentId").asText()).isNotBlank();
        assertThat(dto.get("resourceName").asText()).isEqualTo(key + ".bpmn");
        assertBpmnXml(dto.get("bpmnXml").asText(), key);
    }

    /**
     * AC-03/DEC-003: после повторного деплоя <b>изменённого</b> BPMN того же ключа
     * {@code GET .../bpmn} возвращает <b>последнюю</b> версию (version инкрементирован,
     * bpmnXml соответствует новой версии).
     */
    @Test
    void getBpmnReturnsLatestVersionAfterRedeploy() throws Exception {
        String key = uniqueKey("bpmnVer");

        int v1 = deploy(key, "Get bpmn v1", false).statusCode();
        assertThat(v1).isEqualTo(HttpStatus.CREATED.value());
        HttpResponse<String> first = get("/api/v1/processes/" + key + "/bpmn");
        assertThat(first.statusCode()).isEqualTo(HttpStatus.OK.value());
        JsonNode firstDto = objectMapper.readTree(first.body());
        int firstVersion = firstDto.get("version").asInt();
        assertThat(firstDto.get("bpmnXml").asText()).doesNotContain("markerEvent");

        deploy(key, "Get bpmn v2", true); // то же ключ, но изменённое содержимое → новая версия

        HttpResponse<String> second = get("/api/v1/processes/" + key + "/bpmn");
        assertThat(second.statusCode()).isEqualTo(HttpStatus.OK.value());
        JsonNode secondDto = objectMapper.readTree(second.body());
        assertThat(secondDto.get("version").asInt())
                .as("после повторного деплоя изменённого BPMN версия должна быть инкрементирована")
                .isEqualTo(firstVersion + 1);
        assertThat(secondDto.get("processKey").asText()).isEqualTo(key);
        assertThat(secondDto.get("bpmnXml").asText()).contains("markerEvent");
    }

    /**
     * AC-05: несуществующий/незадеплоенный ключ → {@code 404} + {@code ApiError}
     * (status 404, message «Процесс не найден: {key}»).
     */
    @Test
    void getBpmnNonexistentKeyReturns404() throws Exception {
        String key = "nonexistent-" + UUID.randomUUID();
        HttpResponse<String> response = get("/api/v1/processes/" + key + "/bpmn");
        assertThat(response.statusCode()).isEqualTo(HttpStatus.NOT_FOUND.value());

        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.get("status").asInt()).isEqualTo(404);
        assertThat(body.get("error").asText()).isEqualTo("Not Found");
        assertThat(body.get("message").asText()).isEqualTo("Процесс не найден: " + key);
    }

    /**
     * AC-05: пустой/blank {@code processKey} → {@code 400} (не 500; «не маскировать»).
     * Пробел (URL-encoded {@code %20}) — непустой сегмент пути, доходит до сервиса
     * (та же конвенция, что у {@code POST .../start}).
     */
    @Test
    void getBpmnBlankKeyReturns400() throws Exception {
        HttpResponse<String> response = get("/api/v1/processes/%20/bpmn");
        assertThat(response.statusCode()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.get("status").asInt()).isEqualTo(400);
        assertThat(body.get("message").asText()).contains("processKey не может быть пустым");
    }

    // ---------- DELETE /api/v1/processes/{processKey} ----------

    /**
     * AC-04: валидный ключ → {@code 204} (тело пустое); после удаления процесс
     * исчезает из списка + {@code GET .../bpmn} → 404; инстансы/история удалены
     * (каскад, ADR-003/DEC-004) — проверяется через {@link HistoryService}/
     * {@link RuntimeService}.
     */
    @Test
    void deleteValidKeyReturns204AndRemovesProcessCascade() throws Exception {
        String key = uniqueKey("delOk");
        deploy(key, "Delete ok", false);

        // Запускаем инстанс, чтобы проверить каскадное удаление инстанса/истории (ADR-003)
        HttpResponse<String> start = post("/api/v1/processes/" + key + "/start");
        assertThat(start.statusCode()).isEqualTo(HttpStatus.ACCEPTED.value());
        int beforeHistory = (int) historyService.createHistoricProcessInstanceQuery()
                .processDefinitionKey(key).count();
        assertThat(beforeHistory).isGreaterThanOrEqualTo(1);

        HttpResponse<String> response = delete("/api/v1/processes/" + key);
        assertThat(response.statusCode()).isEqualTo(HttpStatus.NO_CONTENT.value());
        assertThat(response.body()).isEmpty();

        // Процесс исчез из списка (AC-04) и GET .../bpmn → 404
        HttpResponse<String> list = get("/api/v1/processes");
        JsonNode array = objectMapper.readTree(list.body());
        assertThat(findProcess(array, key)).as("после каскадного удаления ключа нет в списке").isNull();

        HttpResponse<String> bpmnAfter = get("/api/v1/processes/" + key + "/bpmn");
        assertThat(bpmnAfter.statusCode()).isEqualTo(HttpStatus.NOT_FOUND.value());

        // Каскад: история и runtime-инстансы удалены вместе с деплоем (ADR-003/DEC-004)
        assertThat(historyService.createHistoricProcessInstanceQuery()
                .processDefinitionKey(key).count())
                .as("исторические инстансы должны быть удалены каскадом")
                .isZero();
        assertThat(runtimeService.createProcessInstanceQuery()
                .processDefinitionKey(key).count())
                .as("runtime-инстансы должны быть удалены каскадом")
                .isZero();
    }

    /**
     * AC-04/ADR-003: каскадное удаление удаляет <b>все</b> версии определения
     * (деплой по одному ключу создаёт несколько деплоев): после {@code 204} ключ
     * отсутствует в списке (старых версий не осталось).
     */
    @Test
    void deleteRemovesAllVersions() throws Exception {
        String key = uniqueKey("delVersions");
        deploy(key, "Delete v1", false);
        deploy(key, "Delete v2", true); // новый деплой, новая версия того же ключа

        HttpResponse<String> response = delete("/api/v1/processes/" + key);
        assertThat(response.statusCode()).isEqualTo(HttpStatus.NO_CONTENT.value());

        HttpResponse<String> list = get("/api/v1/processes");
        JsonNode array = objectMapper.readTree(list.body());
        assertThat(findProcess(array, key))
                .as("все версии (деплои) процесса должны быть удалены")
                .isNull();
    }

    /**
     * AC-04: повторный {@code DELETE} того же ключа (уже удалён) → {@code 404} +
     * понятное сообщение (не 500).
     */
    @Test
    void deleteAlreadyDeletedKeyReturns404() throws Exception {
        String key = uniqueKey("delRepeat");
        deploy(key, "Delete repeat", false);

        HttpResponse<String> first = delete("/api/v1/processes/" + key);
        assertThat(first.statusCode()).isEqualTo(HttpStatus.NO_CONTENT.value());

        HttpResponse<String> second = delete("/api/v1/processes/" + key);
        assertThat(second.statusCode()).isEqualTo(HttpStatus.NOT_FOUND.value());
        JsonNode body = objectMapper.readTree(second.body());
        assertThat(body.get("status").asInt()).isEqualTo(404);
        assertThat(body.get("message").asText()).isEqualTo("Процесс не найден: " + key);
    }

    /**
     * AC-05: удаление несуществующего ключа → {@code 404} (не 500).
     */
    @Test
    void deleteNonexistentKeyReturns404() throws Exception {
        String key = "nonexistent-" + UUID.randomUUID();
        HttpResponse<String> response = delete("/api/v1/processes/" + key);
        assertThat(response.statusCode()).isEqualTo(HttpStatus.NOT_FOUND.value());
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.get("status").asInt()).isEqualTo(404);
    }

    /**
     * AC-05: пустой/blank {@code processKey} → {@code 400} (не 500).
     */
    @Test
    void deleteBlankKeyReturns400() throws Exception {
        HttpResponse<String> response = delete("/api/v1/processes/%20");
        assertThat(response.statusCode()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.get("status").asInt()).isEqualTo(400);
    }

    // ---------- NFR-05: не-регресс существующих контрактов ----------

    /**
     * NFR-05: существующий {@code POST /api/v1/processes} (multipart) → {@code 201}
     * (валидный BPMN), {@code 400} (отсутствие файла) — не сломан.
     */
    @Test
    void deployProcessNotRegressed() throws Exception {
        String key = uniqueKey("deployNFR");
        // 201 — валидный деплой
        HttpResponse<String> ok = postMultipart("/api/v1/processes", key + ".bpmn",
                bpmnXml(key, "NFR deploy", false).getBytes(StandardCharsets.UTF_8), null);
        assertThat(ok.statusCode()).isEqualTo(HttpStatus.CREATED.value());
        JsonNode created = objectMapper.readTree(ok.body());
        assertThat(created.get("processKey").asText()).isEqualTo(key);

        // 400 — без файла
        HttpResponse<String> bad = postMultipart("/api/v1/processes", null, null, "no-file");
        assertThat(bad.statusCode()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        JsonNode body = objectMapper.readTree(bad.body());
        assertThat(body.get("status").asInt()).isEqualTo(400);
    }

    /**
     * NFR-05: существующий {@code POST /api/v1/processes/{processKey}/start} →
     * {@code 202} (существующий), {@code 400} (blank ключ), {@code 404} (несуществующий)
     * — не сломан (разные пути от новых эндпоинтов).
     */
    @Test
    void startProcessNotRegressed() throws Exception {
        // 202 — существующий процесс (автодеплой sampleProcess)
        HttpResponse<String> ok = post("/api/v1/processes/sampleProcess/start");
        assertThat(ok.statusCode()).isEqualTo(HttpStatus.ACCEPTED.value());
        assertThat(objectMapper.readTree(ok.body()).get("processInstanceId").asText()).isNotBlank();

        // 400 — blank processKey
        HttpResponse<String> blank = post("/api/v1/processes/%20/start");
        assertThat(blank.statusCode()).isEqualTo(HttpStatus.BAD_REQUEST.value());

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

    private HttpResponse<String> delete(String path) throws Exception {
        return httpClient.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .DELETE()
                .header("Accept", "application/json")
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    /**
     * Отправляет {@code multipart/form-data} POST. Если {@code filename}/{@code fileBytes}
     * заданы — добавляет часть {@code file}; {@code name} (не {@code null}) — часть
     * {@code name}. Возвращает {@code HttpResponse}.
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

    /**
     * Деплоит BPMN-файл с данным ключом через {@code POST /api/v1/processes} и
     * возвращает {@code HttpResponse} (ожидается {@code 201}).
     *
     * @param key  ключ процесса (используется как имя файла {@code key + ".bpmn"})
     * @param name имя процесса (BPMN {@code name})
     * @param v2   {@code true} — генерирует вариант с {@code intermediateThrowEvent}
     *             {@code markerEvent} (изменённое содержимое → новая версия); {@code false} —
     *             простой {@code start → end}.
     */
    private HttpResponse<String> deploy(String key, String name, boolean v2) throws Exception {
        String filename = (v2 ? key + "-v2.bpmn" : key + ".bpmn");
        return postMultipart("/api/v1/processes", filename,
                bpmnXml(key, name, v2).getBytes(StandardCharsets.UTF_8), null);
    }

    /**
     * Уникальный ключ процесса для теста: {@code base + "-" + короткий UUID}.
     */
    private String uniqueKey(String base) {
        String suffix = UUID.randomUUID().toString()
                .replace("-", "").substring(0, 8).toLowerCase(Locale.ROOT);
        return base + "-" + suffix;
    }

    /**
     * Допустимый executable BPMN 2.0 XML с заданным {@code process id}/{@code name}.
     * При {@code v2=true} — к более простому {@code start → end} добавляется
     * {@code intermediateThrowEvent markerEvent} (иной XML → новая версия при деплое).
     */
    private String bpmnXml(String key, String name, boolean v2) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n");
        sb.append("<definitions xmlns=\"").append(BPMN_NS).append("\"\n")
                .append("             xmlns:camunda=\"http://camunda.org/schema/1.0/bpmn\"\n")
                .append("             xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\"\n")
                .append("             targetNamespace=\"http://net.tyt.process/bpmn-test\">\n");
        sb.append("  <process id=\"").append(key).append("\" name=\"").append(name)
                .append("\" isExecutable=\"true\" camunda:historyTimeToLive=\"30\">\n");
        if (v2) {
            sb.append("    <startEvent id=\"startEvent\" name=\"Start\"/>\n");
            sb.append("    <sequenceFlow id=\"flow1\" sourceRef=\"startEvent\" targetRef=\"markerEvent\"/>\n");
            sb.append("    <intermediateThrowEvent id=\"markerEvent\" name=\"Marker\"/>\n");
            sb.append("    <sequenceFlow id=\"flow2\" sourceRef=\"markerEvent\" targetRef=\"endEvent\"/>\n");
            sb.append("    <endEvent id=\"endEvent\" name=\"End\"/>\n");
        } else {
            sb.append("    <startEvent id=\"startEvent\" name=\"Start\"/>\n");
            sb.append("    <sequenceFlow id=\"flow1\" sourceRef=\"startEvent\" targetRef=\"endEvent\"/>\n");
            sb.append("    <endEvent id=\"endEvent\" name=\"End\"/>\n");
        }
        sb.append("  </process>\n");
        sb.append("</definitions>\n");
        return sb.toString();
    }

    /**
     * Проверяет, что {@code bpmnXml} — непустой BPMN 2.0 XML: содержит BPMN-namespace,
     * корневой элемент {@code <definitions} и {@code <process id="{key}">}.
     */
    private void assertBpmnXml(String bpmnXml, String key) {
        assertThat(bpmnXml).as("bpmnXml должен быть непустым").isNotBlank();
        assertThat(bpmnXml).as("bpmnXml должен содержать BPMN 2.0 namespace").contains(BPMN_NS);
        assertThat(bpmnXml).as("bpmnXml должен содержать элемент definitions").contains("<definitions");
        assertThat(bpmnXml).as("bpmnXml должен содержать process с заданным id")
                .contains("id=\"" + key + "\"");
    }

    private JsonNode findProcess(JsonNode array, String processKey) {
        for (JsonNode node : array) {
            if (processKey.equals(node.get("processKey").asText())) {
                return node;
            }
        }
        return null;
    }
}
