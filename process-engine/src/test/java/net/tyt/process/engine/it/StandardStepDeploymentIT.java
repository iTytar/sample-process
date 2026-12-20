package net.tyt.process.engine.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.camunda.bpm.engine.RepositoryService;
import org.camunda.bpm.engine.TaskService;
import org.camunda.bpm.engine.task.Task;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Интеграционный тест <b>AC-01 (TASK-012)</b>: единая стандартная реализация
 * шагов — процесс с {@code serviceTask} без (и с «чужой» вручную заданной)
 * реализации успешно деплоится через REST (201); движок нормализует схему
 * ({@code serviceTask} → {@code userTask} с тем же id/name, camunda-реализации
 * не переносятся — {@code StepNormalizationService}, ADR-002 рев. 2, DEC-001);
 * запущенный инстанс остаётся на шаге (ожидает «закончить шаг»).
 *
 * <p><b>Демо (DEC-008 п.1):</b> {@code sampleProcess} нормализуется и
 * classpath-путём автодеплоя ({@code EngineDeployer}):
 * {@code GET /api/v1/processes/sampleProcess/bpmn} → {@code sampleTask} —
 * {@code userTask} без {@code delegateExpression}; старт → 202; инстанс
 * <b>ожидает</b> (task с {@code taskDefinitionKey=sampleTask} активен) —
 * само-завершения <b>нет</b> (intended, DEC-008).
 *
 * <p>Схемы деплоятся <b>только через REST</b> (нормализация применяется —
 * конвенция T-07). {@code @EmbeddedKafka} не требуется: контракты AC-01 от
 * брокера не зависят (ленивый KafkaTemplate, фоновый consumer-контейнер).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class StandardStepDeploymentIT {

    private static final String BOUNDARY = "----opencode-tester-boundary";
    private static final String CRLF = "\r\n";

    private static final String PROCESS_KEY = "itStandardStepProcess";
    private static final String BARE_STEP_ID = "bareStep";
    private static final String BARE_STEP_NAME = "Bare step";
    private static final String CUSTOM_STEP_ID = "customStep";
    private static final String FOREIGN_CLASS = "net.tyt.process.engine.delegate.NoOpTestDelegate";

    private static final String DEMO_PROCESS_KEY = "sampleProcess";
    private static final String SAMPLE_TASK_ID = "sampleTask";
    private static final String SAMPLE_TASK_NAME = "Sample auto task (demo)";

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private TaskService taskService;

    @Autowired
    private RepositoryService repositoryService;

    private HttpClient httpClient;

    @BeforeEach
    void setUp() {
        httpClient = HttpClient.newHttpClient();
    }

    // ---------- AC-01: serviceTask без реализации ----------

    /**
     * AC-01: REST-деплой процесса с serviceTask <b>без</b> реализации → 201
     * (деплой не блокируется, DEC-001); {@code GET .../bpmn} — хранимая модель
     * нормализована: {@code userTask} с тем же id/name, без camunda-реализаций.
     */
    @Test
    void deployServiceTaskWithoutImplementationReturns201AndNormalizedBpmn() throws Exception {
        HttpResponse<String> deploy = deployResource("standard-step-process.bpmn");
        assertThat(deploy.statusCode())
                .as("serviceTask без реализации должен деплоиться через REST (201, DEC-001)")
                .isEqualTo(HttpStatus.CREATED.value());
        JsonNode created = objectMapper.readTree(deploy.body());
        assertThat(created.get("processKey").asText()).isEqualTo(PROCESS_KEY);
        assertThat(created.get("version").asInt()).isGreaterThanOrEqualTo(1);

        String xml = getBpmnXml(PROCESS_KEY);
        assertThat(xml)
                .as("serviceTask без реализации нормализован в userTask (id сохранён)")
                .contains("<userTask id=\"" + BARE_STEP_ID + "\"");
        assertThat(xml)
                .as("имя узла сохранено при нормализации")
                .contains("name=\"" + BARE_STEP_NAME + "\"");
        assertThat(xml)
                .as("serviceTask в хранимой модели отсутствует")
                .doesNotContain("<serviceTask");
        // Претензия — к атрибутам реализаций (camunda:attr="значение"); текст
        // XML-комментариев (в т.ч. «camunda:class» в описании сценария) не считается.
        assertThat(xml)
                .as("camunda-реализации не переносятся при нормализации")
                .doesNotContain("camunda:class=")
                .doesNotContain("camunda:delegateExpression=")
                .doesNotContain(FOREIGN_CLASS);
    }

    /**
     * AC-01/DEC-001: serviceTask с «чужой» вручную заданной реализацией
     * ({@code camunda:class}) тоже деплоится (201), а реализация <b>не
     * используется</b> — в хранимой модели узел нормализован в {@code userTask}
     * без camunda-атрибутов.
     */
    @Test
    void deployServiceTaskWithForeignImplementationReturns201AndDropsImplementation() throws Exception {
        HttpResponse<String> deploy = deployResource("standard-step-process.bpmn");
        assertThat(deploy.statusCode()).isEqualTo(HttpStatus.CREATED.value());

        String xml = getBpmnXml(PROCESS_KEY);
        assertThat(xml)
                .as("serviceTask с «чужей» реализацией нормализован в userTask (id сохранён)")
                .contains("<userTask id=\"" + CUSTOM_STEP_ID + "\"");
        assertThat(xml)
                .as("«чужая» реализация camunda:class не используется (сброшена нормализацией)")
                .doesNotContain("camunda:class=")
                .doesNotContain("camunda:delegateExpression=")
                .doesNotContain(FOREIGN_CLASS);
    }

    /**
     * AC-01 (инвариант репозитория): повторный деплой того же ресурса через REST
     * → 201, <b>без инкремента версии</b> (нормализованные байты детерминированы →
     * {@code enableDuplicateFiltering} срабатывает).
     */
    @Test
    void redeploySameResourceDoesNotIncrementVersion() throws Exception {
        HttpResponse<String> first = deployResource("standard-step-process.bpmn");
        assertThat(first.statusCode()).isEqualTo(HttpStatus.CREATED.value());
        JsonNode firstDto = objectMapper.readTree(first.body());
        int firstVersion = firstDto.get("version").asInt();
        String firstDeploymentId = firstDto.get("deploymentId").asText();

        HttpResponse<String> second = deployResource("standard-step-process.bpmn");
        assertThat(second.statusCode()).isEqualTo(HttpStatus.CREATED.value());
        JsonNode secondDto = objectMapper.readTree(second.body());

        assertThat(secondDto.get("version").asInt())
                .as("повторный деплой идентичной схемы не создаёт новую версию")
                .isEqualTo(firstVersion);
        assertThat(secondDto.get("deploymentId").asText()).isEqualTo(firstDeploymentId);
        assertThat(repositoryService.createProcessDefinitionQuery()
                        .processDefinitionKey(PROCESS_KEY).count())
                .as("в реестре одна версия определения")
                .isEqualTo(1);
    }

    /**
     * AC-01: старт процесса с нормализованными шагами → 202; инстанс
     * <b>останавливается на первом шаге</b> (нормализованный serviceTask —
     * ожидающая user-задача с taskDefinitionKey == id узла).
     */
    @Test
    void startProcessWaitsAtNormalizedStep() throws Exception {
        deployResource("standard-step-process.bpmn");

        HttpResponse<String> start = post("/api/v1/processes/" + PROCESS_KEY + "/start");
        assertThat(start.statusCode()).isEqualTo(HttpStatus.ACCEPTED.value());
        String pi = objectMapper.readTree(start.body()).get("processInstanceId").asText();
        assertThat(pi).isNotBlank();

        List<Task> tasks = taskService.createTaskQuery().processInstanceId(pi).list();
        assertThat(tasks)
                .as("инстанс должен остановиться на первом шаге (нормализованный serviceTask)")
                .hasSize(1);
        assertThat(tasks.get(0).getTaskDefinitionKey()).isEqualTo(BARE_STEP_ID);
        assertThat(tasks.get(0).getName()).isEqualTo(BARE_STEP_NAME);
    }

    // ---------- AC-01 + демо (DEC-008 п.1): sampleProcess нормализован, не само-завершается ----------

    /**
     * AC-01/DEC-008 п.1: демо-процесс, автодеплой classpath-ресурса, тоже
     * нормализуется: {@code GET /api/v1/processes/sampleProcess/bpmn} →
     * {@code sampleTask} — {@code userTask} (id/name сохранены), без
     * {@code delegateExpression} (реализация удалена, T-02).
     */
    @Test
    void demoBpmnIsNormalizedSampleTaskIsUserTaskWithoutDelegateExpression() throws Exception {
        String xml = getBpmnXml(DEMO_PROCESS_KEY);
        assertThat(xml)
                .as("sampleTask демо нормализован в userTask (id сохранён)")
                .contains("<userTask id=\"" + SAMPLE_TASK_ID + "\"");
        assertThat(xml)
                .as("имя демо-узла сохранено")
                .contains("name=\"" + SAMPLE_TASK_NAME + "\"");
        assertThat(xml)
                .as("demo: serviceTask в хранимой модели отсутствует")
                .doesNotContain("<serviceTask");
        // Ручная реализация ШАГА удалена (T-02): удалённый демо-делегат не
        // упоминается нигде. process-level {@code delegateExpression="${processCompletionListener}"}
        // на <process> — легитимный (ADR-003, PROCESS_COMPLETED) и на шаг не влияет;
        // текст XML-комментариев не считается.
        assertThat(xml)
                .as("demo: удалённый демо-делегат не ссылается нигде")
                .doesNotContain("sampleAutoCompleteDelegate");
        assertThat(xml)
                .as("process-level listener (PROCESS_COMPLETED, ADR-003) на месте")
                .contains("delegateExpression=\"${processCompletionListener}\"");
    }

    /**
     * AC-01/DEC-008: старт демо → 202; инстанс <b>ожидает</b> на
     * {@code sampleTask} (task с {@code taskDefinitionKey=sampleTask} активен);
     * само-завершения <b>нет</b> (intended, DEC-008) — инстанс остаётся активным
     * и через короткий интервал после старта.
     */
    @Test
    void demoStartWaitsAtSampleTaskWithoutSelfCompletion() throws Exception {
        HttpResponse<String> start = post("/api/v1/processes/" + DEMO_PROCESS_KEY + "/start");
        assertThat(start.statusCode()).isEqualTo(HttpStatus.ACCEPTED.value());
        String pi = objectMapper.readTree(start.body()).get("processInstanceId").asText();
        assertThat(pi).isNotBlank();

        Task task = taskService.createTaskQuery().processInstanceId(pi).singleResult();
        assertThat(task)
                .as("демо-инстанс должен остановиться на sampleTask (userTask после нормализации)")
                .isNotNull();
        assertThat(task.getTaskDefinitionKey()).isEqualTo(SAMPLE_TASK_ID);
        assertThat(task.getName()).isEqualTo(SAMPLE_TASK_NAME);

        // Само-завершения нет (DEC-008): спустя интервал инстанс всё ещё активен
        // и ждёт на том же шаге (внешний сигнал «закончить шаг» не поступал).
        Thread.sleep(1500);
        assertThat(taskService.createTaskQuery().processInstanceId(pi).singleResult())
                .as("само-завершения демо-инстанса нет (intended, DEC-008)")
                .isNotNull();
        assertThat(taskService.createTaskQuery().processInstanceId(pi).singleResult()
                        .getTaskDefinitionKey())
                .isEqualTo(SAMPLE_TASK_ID);
    }

    // ---------- хелперы ----------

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

    /**
     * Multipart-деплой через {@code POST /api/v1/processes} (конвенция существующих
     * IT: JDK HttpClient, тело строится вручную).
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

        return httpClient.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .header("Content-Type", "multipart/form-data; boundary=" + BOUNDARY)
                .header("Accept", "application/json")
                .build(), HttpResponse.BodyHandlers.ofString());
    }
}
