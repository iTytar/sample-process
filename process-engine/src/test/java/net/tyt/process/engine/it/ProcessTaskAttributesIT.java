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
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.camunda.bpm.engine.HistoryService;
import org.camunda.bpm.engine.RepositoryService;
import org.camunda.bpm.engine.RuntimeService;
import org.camunda.bpm.engine.TaskService;
import org.camunda.bpm.engine.task.IdentityLink;
import org.camunda.bpm.engine.task.Task;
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
 * Интеграционный тест TASK-011 (панель атрибутов задач) на уровне
 * «контракт UI-деплоя + поведение движка» (AC-01..AC-05).
 *
 * <p>Браузерные действия (работа в самой панель
 * {@code bpmn-js-properties-panel}) в headless-среде не выполняются — IT деплоят
 * BPMN-XML с тем же составом {@code camunda:}-атрибутов, который генерирует
 * {@code Modeler.saveXML} (в т.ч. с {@code bpmndi:BPMNDiagram} — как отдаёт UI),
 * и проверяют поведение движка Camunda 7.24 на этих XML. Браузерная часть
 * AC-01..05 закреплена чек-листом для DELIVERY (test-plan.md, self-check.md
 * frontend round-01, пункты 1–6).
 *
 * <p><b>Обновление под TASK-012 (DEC-001/DEC-007/DEC-008 — ожидаемое следствие,
 * не регрессия):</b> при REST-деплое схема нормализуется ({@code serviceTask} →
 * {@code userTask} с тем же id/name, camunda-реализации не переносятся,
 * {@code StepNormalizationService}); «единая стандартная реализация» — шаг
 * ждёт «закончить шаг» (REST/topик). Тесты (a)/(б)/(в) таблиц T-07 обновлены;
 * остальные (userTask-атрибуты, 201-деплой, версии, TTL) — без изменений.
 *
 * <ul>
 *   <li><b>AC-01</b> (в обновлённом виде): деплой XML с camunda-атрибутами задачи
 *       ({@code camunda:class} у serviceTask; {@code camunda:assignee}/
 *       {@code candidateUsers}/{@code candidateGroups}/{@code formKey} у userTask)
 *       → {@code GET /api/v1/processes/{key}/bpmn} — serviceTask нормализован
 *       (userTask, id/name, без camunda-реализаций); атрибуты userTask
 *       присутствуют в XML последней версии;</li>
 *   <li><b>AC-02</b> (новая семантика): serviceTask с реализацией
 *       ({@code camunda:delegateExpression} / {@code camunda:class}) — деплой
 *       успешен (201), определение регистрируется; реализация <b>не
 *       используется</b> (нормализация): инстанс ожидает на userTask и
 *       завершается стандартным механизмом (REST «закончить шаг»);</li>
 *   <li><b>AC-03:</b> userTask с {@code assignee}/{@code candidateUsers}/
 *       {@code candidateGroups} — атрибуты в XML деплоя; при запуске созданная
 *       задача в движке (через {@link TaskService}) несёт assignee и candidates;</li>
 *   <li><b>AC-04:</b> повторный деплой того же ресурса (изменённый атрибут) →
 *       версия определения инкрементируется, старая версия сохраняется
 *       (реестр {@link RepositoryService} + ресурс старой версии);</li>
 *   <li><b>AC-05</b> (в обновлённом виде, DEC-001): serviceTask <b>без</b>
 *       реализации → деплой успешен (201) и схема нормализуется (engine-защита
 *       TASK-011/DEC-014 отменена; клиентская блокировка отменена — T-06);</li>
 *   <li><b>DEC-008 (round-02):</b> движок с enforceTTL отклоняет модель <b>без</b>
 *       {@code camunda:historyTimeToLive} (400 «Некорректный BPMN-файл»,
 *       ENGINE-12018) — поведение, на которое опирается frontend-дефолт TTL
 *       ({@code ensureHistoryTtl}, дефолт "30").</li>
 * </ul>
 *
 * <p>Механизм — по конвенции TASK-007/TASK-009 IT: {@code @SpringBootTest(
 * webEnvironment=RANDOM_PORT)} + {@code @ActiveProfiles("test")} (in-memory H2),
 * REST-клиент — JDK {@link HttpClient}, multipart строится вручную; состояние
 * движка проверяется инжектом {@link TaskService}/{@link RuntimeService}/
 * {@link HistoryService}/{@link RepositoryService} (конвенция
 * {@code ProcessStartWithTaskIdIT}). Каждый тест — уникальный {@code processKey}
 * (UUID-суффикс) → независимость от порядка. {@code @EmbeddedKafka} не
 * требуется: контракты AC-01..05 от брокера не зависят (ленивый KafkaTemplate).
 *
 * <p><b>Изоляция (DEF-001 / DEC-007, TASK-011 round-02):</b> события этого
 * (не-embedded) Spring-контекста публикуются в отдельный топик
 * {@code task-events-non-assert} (override {@code process-engine.kafka.topic}
 * через {@code @TestPropertySource}) — в общий embedded-топик {@code task-events}
 * они не попадают, поэтому равные {@code processInstanceId} этого и
 * embedded-контекстов (независимые H2-счётчики) не смешиваются в выборке
 * event-count-тестов TASK-010/TASK-008.
 *
 * <p><b>DEC-008 (round-02):</b> все деплои в этом IT несут
 * {@code camunda:historyTimeToLive} (дефолт {@code "30"} — конвенция сервера и
 * дефолт frontend {@code ensureHistoryTtl}); дополнительно зафиксировано, что
 * движок <b>отклоняет</b> модель без TTL (400 «Некорректный BPMN-файл»,
 * ENGINE-12018) — поведение enforceTTL, на которое опирается frontend-дефолт.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "process-engine.kafka.topic=task-events-non-assert")
@ActiveProfiles("test")
class ProcessTaskAttributesIT {

    private static final String BOUNDARY = "----opencode-tester-boundary";
    private static final String CRLF = "\r\n";
    private static final String BPMN_NS = "http://www.omg.org/spec/BPMN/20100524/MODEL";

    /**
     * No-op-делегат test-scope (TASK-012, R11): main-делегат
     * {@code SampleAutoCompleteDelegate} удалён (ADR-002 рев. 2) — для «чужих»
     * реализаций в XML (обход нормализации не требуется: REST-деплой сбрасывает
     * camunda-атрибуты) бин в рантайме не резолвируется, константы сохранены
     * для генерации XML.
     */
    private static final String DELEGATE_BEAN = "noOpTestDelegate";
    /** FQCN test-scope JavaDelegate — для варианта {@code camunda:class}. */
    private static final String DELEGATE_CLASS =
            "net.tyt.process.engine.delegate.NoOpTestDelegate";

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private TaskService taskService;

    @Autowired
    private RuntimeService runtimeService;

    @Autowired
    private HistoryService historyService;

    @Autowired
    private RepositoryService repositoryService;

    private HttpClient httpClient;

    @BeforeEach
    void setUp() {
        httpClient = HttpClient.newHttpClient();
    }

    // ---------- AC-01: camunda-атрибуты задачи — в XML последней версии ----------

    /**
     * AC-01 (TASK-011) + <b>ожидаемое следствие DEC-001/DEC-008 (TASK-012, не
     * регрессия)</b>: деплой XML с camunda-атрибутами задач (как отдаёт UI:
     * {@code camunda:class} у serviceTask; {@code camunda:assignee}/
     * {@code candidateUsers}/{@code candidateGroups}/{@code formKey} у userTask)
     * → 201. Семантика TASK-012: serviceTask в REST-деплое <b>нормализуется</b>
     * (serviceTask → userTask с тем же id/name; camunda-реализации <b>не
     * переносятся</b>) — {@code GET /api/v1/processes/{key}/bpmn} отдаёт
     * нормализованную модель: {@code userTask} для serviceNode, без
     * {@code camunda:class}; атрибуты userTask (assignee и др.) — без изменений.
     */
    @Test
    void deployBpmnWithCamundaTaskAttributesServiceTaskNormalizedInLatestVersion()
            throws Exception {
        String key = uniqueKey("attr");
        // Одна цепочка: start → userTask (camunda-атрибуты) → serviceTask (camunda:class) → end
        String flowElements = "    <startEvent id=\"startEvent\" name=\"Start\"/>\n"
                + "    <sequenceFlow id=\"flow1\" sourceRef=\"startEvent\" targetRef=\"reviewTask\"/>\n"
                + "    <userTask id=\"reviewTask\" name=\"Review step\"\n"
                + "              camunda:assignee=\"jane\"\n"
                + "              camunda:candidateUsers=\"joe,jack\"\n"
                + "              camunda:candidateGroups=\"management,devops\"\n"
                + "              camunda:formKey=\"review-form\"/>\n"
                + "    <sequenceFlow id=\"flow2\" sourceRef=\"reviewTask\" targetRef=\"serviceNode\"/>\n"
                + "    <serviceTask id=\"serviceNode\" name=\"Service step\"\n"
                + "                 camunda:class=\"" + DELEGATE_CLASS + "\"/>\n"
                + "    <sequenceFlow id=\"flow3\" sourceRef=\"serviceNode\" targetRef=\"endEvent\"/>\n"
                + "    <endEvent id=\"endEvent\" name=\"End\"/>\n";
        HttpResponse<String> deploy = postMultipart("/api/v1/processes", key + ".bpmn",
                bpmn(key, "Task attributes (AC-01)", flowElements,
                        diLine("startEvent", "reviewTask", "serviceNode", "endEvent"))
                        .getBytes(StandardCharsets.UTF_8),
                null);
        assertThat(deploy.statusCode()).isEqualTo(HttpStatus.CREATED.value());
        JsonNode created = objectMapper.readTree(deploy.body());
        assertThat(created.get("processKey").asText()).isEqualTo(key);
        int version = created.get("version").asInt();
        assertThat(version).isGreaterThanOrEqualTo(1);

        HttpResponse<String> response = get("/api/v1/processes/" + key + "/bpmn");
        assertThat(response.statusCode()).isEqualTo(HttpStatus.OK.value());
        JsonNode dto = objectMapper.readTree(response.body());
        assertThat(dto.get("processKey").asText()).isEqualTo(key);
        assertThat(dto.get("version").asInt()).isEqualTo(version);

        String xml = dto.get("bpmnXml").asText();
        // TASK-012: serviceTask нормализован в userTask (id/name сохранены),
        // camunda-реализации не переносятся (ADR-002 рев. 2)
        assertThat(xml).as("serviceTask нормализован в userTask (id сохранён)")
                .contains("<userTask id=\"serviceNode\"");
        assertThat(xml).as("имя узла сохранено при нормализации")
                .contains("name=\"Service step\"");
        assertThat(xml).as("camunda:class сброшен при нормализации (DEC-001)")
                .doesNotContain("camunda:class");
        assertThat(xml).as("camunda:реализаций в хранимой модели нет")
                .doesNotContain("camunda:delegateExpression")
                .doesNotContain(DELEGATE_CLASS);
        assertThat(xml).as("serviceTask в хранимой модели отсутствует")
                .doesNotContain("<serviceTask");
        // userTask-атрибуты — без изменений (нормализация не трогает userTask)
        assertThat(xml).as("camunda:assignee userTask в XML последней версии")
                .contains("camunda:assignee=\"jane\"");
        assertThat(xml).as("camunda:candidateUsers userTask в XML последней версии")
                .contains("camunda:candidateUsers=\"joe,jack\"");
        assertThat(xml).as("camunda:candidateGroups userTask в XML последней версии")
                .contains("camunda:candidateGroups=\"management,devops\"");
        assertThat(xml).as("camunda:formKey userTask в XML последней версии")
                .contains("camunda:formKey=\"review-form\"");
    }

    // ---------- AC-02: serviceTask с реализацией — деплой успешен, движок применяет ----------

    /**
     * AC-02 (TASK-011) + <b>новая семантика TASK-012 (DEC-001/DEC-008, не
     * регрессия)</b>: serviceTask с {@code camunda:delegateExpression} — деплой
     * 201, определение регистрируется (видно в {@code GET /api/v1/processes});
     * запуск (202) → движок <b>не применяет</b> ручную реализацию (нормализация
     * REST-деплоя: serviceTask → userTask): инстанс <b>ожидает</b> на userTask
     * {@code autoService}; шаг завершается <b>стандартным механизмом</b>
     * (REST {@code POST .../steps/complete}) → процесс доходит до end
     * (PROCESS_COMPLETED), активных инстансов/задач нет.
     */
    @Test
    void deployServiceTaskWithDelegateExpressionNormalizedWaitsAndCompletesViaStandardMechanism()
            throws Exception {
        String key = uniqueKey("stDelegate");
        HttpResponse<String> deploy = postMultipart("/api/v1/processes", key + ".bpmn",
                bpmn(key, "Service task delegate (AC-02)",
                        serviceTaskWithDelegateExpression(),
                        diLine("startEvent", "autoService", null, "endEvent"))
                        .getBytes(StandardCharsets.UTF_8),
                null);
        assertThat(deploy.statusCode()).as("реализованный serviceTask должен деплоиться (201)")
                .isEqualTo(HttpStatus.CREATED.value());
        JsonNode created = objectMapper.readTree(deploy.body());
        assertThat(created.get("processKey").asText()).isEqualTo(key);
        assertThat(created.get("version").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(created.get("deploymentId").asText()).isNotBlank();

        // Определение зарегистрировано и видно в списке
        JsonNode inList = findProcess(objectMapper.readTree(get("/api/v1/processes").body()), key);
        assertThat(inList).as("определение должно быть видно в GET /api/v1/processes").isNotNull();
        assertThat(inList.get("deploymentId").asText())
                .isEqualTo(created.get("deploymentId").asText());

        // Новая семантика (TASK-012): запуск → 202, инстанс ОЖИДАЕТ на userTask
        // (нормализация: serviceTask → userTask; ручная реализация не используется)
        HttpResponse<String> start = post("/api/v1/processes/" + key + "/start");
        assertThat(start.statusCode()).isEqualTo(HttpStatus.ACCEPTED.value());
        String processInstanceId =
                objectMapper.readTree(start.body()).get("processInstanceId").asText();
        assertThat(processInstanceId).isNotBlank();

        org.camunda.bpm.engine.task.Task waiting = taskService.createTaskQuery()
                .processInstanceId(processInstanceId).singleResult();
        assertThat(waiting)
                .as("инстанс должен ожидать на userTask (нормализованный serviceTask)")
                .isNotNull();
        assertThat(waiting.getTaskDefinitionKey()).isEqualTo("autoService");
        assertThat(waiting.getName()).isEqualTo("Auto service");
        assertThat(runtimeService.createProcessInstanceQuery()
                        .processInstanceId(processInstanceId).count())
                .as("инстанс активен (ожидает «закончить шаг»)")
                .isEqualTo(1);

        // Завершение стандартным механизмом: REST «закончить шаг» (контракт §5.1)
        HttpResponse<String> complete = post(
                "/api/v1/processes/" + processInstanceId + "/steps/complete",
                "{\"step\":{\"id\":\"autoService\",\"name\":\"Auto service\"}}");
        assertThat(complete.statusCode())
                .as("завершение шага через REST должно быть успешным (204)")
                .isEqualTo(HttpStatus.NO_CONTENT.value());

        // Процесс дошёл до end: активных инстансов/задач нет, история есть
        assertThat(runtimeService.createProcessInstanceQuery()
                        .processInstanceId(processInstanceId).count())
                .as("после завершения стандартным механизмом процесс должен дойти до end")
                .isZero();
        assertThat(taskService.createTaskQuery()
                        .processInstanceId(processInstanceId).count())
                .as("активных задач не осталось").isZero();
        assertThat(historyService.createHistoricProcessInstanceQuery()
                        .processInstanceId(processInstanceId).singleResult())
                .as("в истории должен остаться завершённый инстанс (PROCESS_COMPLETED)")
                .isNotNull();
    }

    /**
     * AC-02 (вариант {@code camunda:class}): serviceTask с {@code camunda:class}
     * (реальный класс JavaDelegate) — деплой 201 + DTO, определение регистрируется
     * и видно в списке.
     */
    @Test
    void deployServiceTaskWithCamundaClassSucceedsAndDefinitionRegistered() throws Exception {
        String key = uniqueKey("stClass");
        HttpResponse<String> deploy = postMultipart("/api/v1/processes", key + ".bpmn",
                bpmn(key, "Service task class (AC-02)",
                        serviceTaskWithClass(),
                        diLine("startEvent", "classTask", null, "endEvent"))
                        .getBytes(StandardCharsets.UTF_8),
                null);
        assertThat(deploy.statusCode()).isEqualTo(HttpStatus.CREATED.value());
        JsonNode created = objectMapper.readTree(deploy.body());
        assertThat(created.get("processKey").asText()).isEqualTo(key);
        assertThat(created.get("version").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(created.get("deploymentId").asText()).isNotBlank();
        assertThat(created.get("resourceName").asText()).isEqualTo(key + ".bpmn");

        JsonNode inList = findProcess(objectMapper.readTree(get("/api/v1/processes").body()), key);
        assertThat(inList).as("определение с camunda:class должно быть видно в списке").isNotNull();
        assertThat(inList.get("deploymentId").asText())
                .isEqualTo(created.get("deploymentId").asText());
    }

    // ---------- AC-03: userTask — атрибуты в XML, движок применяет их при запуске ----------

    /**
     * AC-03: userTask с {@code camunda:assignee}/{@code candidateUsers}/
     * {@code candidateGroups} — атрибуты присутствуют в XML деплоя
     * ({@code GET .../bpmn}); при запуске процесса созданная задача в движке
     * (через {@link TaskService}) несёт assignee и candidates.
     */
    @Test
    void startProcessWithUserTaskAttributesTaskCarriesAssigneeAndCandidates() throws Exception {
        String key = uniqueKey("utAttr");
        HttpResponse<String> deploy = postMultipart("/api/v1/processes", key + ".bpmn",
                bpmn(key, "User task attributes (AC-03)",
                        userTaskWithAttributes(),
                        diLine("startEvent", "reviewTask", null, "endEvent"))
                        .getBytes(StandardCharsets.UTF_8),
                null);
        assertThat(deploy.statusCode()).isEqualTo(HttpStatus.CREATED.value());

        // Атрибуты в XML деплоя
        String xml = objectMapper.readTree(get("/api/v1/processes/" + key + "/bpmn").body())
                .get("bpmnXml").asText();
        assertThat(xml).contains("camunda:assignee=\"jane\"")
                .contains("camunda:candidateUsers=\"joe,jack\"")
                .contains("camunda:candidateGroups=\"management,devops\"");

        // Запуск → 202; Camunda применяет атрибуты у созданной задачи
        HttpResponse<String> start = post("/api/v1/processes/" + key + "/start");
        assertThat(start.statusCode()).isEqualTo(HttpStatus.ACCEPTED.value());
        String processInstanceId =
                objectMapper.readTree(start.body()).get("processInstanceId").asText();

        Task task = taskService.createTaskQuery()
                .processInstanceId(processInstanceId)
                .singleResult();
        assertThat(task).as("процесс должен остановиться на userTask").isNotNull();
        assertThat(task.getTaskDefinitionKey()).isEqualTo("reviewTask");
        assertThat(task.getName()).isEqualTo("Review step");
        assertThat(task.getAssignee())
                .as("camunda:assignee должен быть применён к задаче")
                .isEqualTo("jane");
        // Camunda хранит кандидатов в identity-links (типа "candidate"):
        // camunda:candidateUsers → user-links, camunda:candidateGroups → group-links
        List<IdentityLink> links = taskService.getIdentityLinksForTask(task.getId());
        Set<String> candidateUsers = links.stream()
                .filter(link -> "candidate".equals(link.getType()) && link.getUserId() != null)
                .map(IdentityLink::getUserId)
                .collect(Collectors.toSet());
        Set<String> candidateGroups = links.stream()
                .filter(link -> "candidate".equals(link.getType()) && link.getGroupId() != null)
                .map(IdentityLink::getGroupId)
                .collect(Collectors.toSet());
        assertThat(candidateUsers)
                .as("camunda:candidateUsers должны стать candidate user-ссылками задачи")
                .containsExactlyInAnyOrder("joe", "jack");
        assertThat(candidateGroups)
                .as("camunda:candidateGroups должны стать candidate group-ссылками задачи")
                .containsExactlyInAnyOrder("management", "devops");

        // Уборка: завершаем задачу, инстанс доходит до end
        taskService.complete(task.getId());
        assertThat(runtimeService.createProcessInstanceQuery()
                .processInstanceId(processInstanceId).count()).isZero();
    }

    // ---------- AC-04: повторный деплой → версия +1, старая сохраняется ----------

    /**
     * AC-04: повторный деплой того же ресурса (изменённый атрибут
     * {@code camunda:assignee}: v1 → v2) → версия определения инкрементируется
     * (v+1); {@code GET .../bpmn} отдаёт последнюю версию (v2-атрибут, без v1);
     * старая версия сохранена в реестре ({@link RepositoryService}: 2 версии),
     * её ресурс содержит v1-атрибут (без v2).
     */
    @Test
    void redeploySameKeyWithChangedAttributeIncrementsVersionAndKeepsOldVersion() throws Exception {
        String key = uniqueKey("ver");

        HttpResponse<String> first = postMultipart("/api/v1/processes", key + ".bpmn",
                bpmn(key, "Versioned v1",
                        userTaskWithAssignee("assignee-v1"),
                        diLine("startEvent", "versionTask", null, "endEvent"))
                        .getBytes(StandardCharsets.UTF_8),
                null);
        assertThat(first.statusCode()).isEqualTo(HttpStatus.CREATED.value());
        JsonNode firstDto = objectMapper.readTree(first.body());
        int firstVersion = firstDto.get("version").asInt();
        String firstDeploymentId = firstDto.get("deploymentId").asText();

        HttpResponse<String> second = postMultipart("/api/v1/processes", key + ".bpmn",
                bpmn(key, "Versioned v2",
                        userTaskWithAssignee("assignee-v2"),
                        diLine("startEvent", "versionTask", null, "endEvent"))
                        .getBytes(StandardCharsets.UTF_8),
                null);
        assertThat(second.statusCode()).isEqualTo(HttpStatus.CREATED.value());
        JsonNode secondDto = objectMapper.readTree(second.body());

        // Версия инкрементирована, новый деплой
        assertThat(secondDto.get("version").asInt())
                .as("повторный деплой изменённого ресурса должен создать новую версию")
                .isEqualTo(firstVersion + 1);
        assertThat(secondDto.get("deploymentId").asText())
                .isNotEqualTo(firstDeploymentId);

        // GET .../bpmn — последняя версия: v2-атрибут, без v1
        JsonNode dto = objectMapper.readTree(get("/api/v1/processes/" + key + "/bpmn").body());
        assertThat(dto.get("version").asInt()).isEqualTo(firstVersion + 1);
        assertThat(dto.get("bpmnXml").asText())
                .contains("camunda:assignee=\"assignee-v2\"")
                .doesNotContain("assignee-v1");

        // Старая версия сохранена в реестре
        List<org.camunda.bpm.engine.repository.ProcessDefinition> versions =
                repositoryService.createProcessDefinitionQuery()
                        .processDefinitionKey(key)
                        .orderByProcessDefinitionVersion().asc()
                        .list();
        assertThat(versions).as("в реестре должны сохраниться обе версии").hasSize(2);
        assertThat(versions.get(0).getVersion()).isEqualTo(firstVersion);
        assertThat(versions.get(1).getVersion()).isEqualTo(firstVersion + 1);

        // Ресурс старой версии содержит v1-атрибут (без v2)
        String oldXml = readResource(firstDeploymentId, key + ".bpmn");
        assertThat(oldXml).contains("camunda:assignee=\"assignee-v1\"")
                .doesNotContain("assignee-v2");
    }

    // ---------- AC-05 (TASK-011) → новая семантика TASK-012: serviceTask без
    // реализации деплоится (нормализация), а не отклоняется ----------

    /**
     * <b>Ожидаемое следствие DEC-001/FR-01 (TASK-012, не регрессия):</b>
     * engine-защита TASK-011 (DEC-014: serviceTask без реализации → 400
     * ENGINE-09005) отменена — теперь serviceTask <b>без</b>
     * {@code class}/{@code delegateExpression}/{@code type}/{@code expression}/
     * {@code connector} <b>успешно деплоится</b> (201): при REST-деплое схема
     * нормализуется (serviceTask → userTask, {@code StepNormalizationService}),
     * определение регистрируется, а хранимая модель не содержит serviceTask.
     * (Клиентская блокировка {@code findUnimplementedServiceTasks} в UI — тоже
     * отменена, T-06; «единая стандартная реализация» — дизайн §7, ADR-002.)
     */
    @Test
    void deployServiceTaskWithoutImplementationSucceedsAndIsNormalized() throws Exception {
        String key = uniqueKey("stBare");
        HttpResponse<String> deploy = postMultipart("/api/v1/processes", key + ".bpmn",
                bpmn(key, "Bare service task (AC-05)",
                        "    <startEvent id=\"startEvent\" name=\"Start\"/>\n"
                                + "    <sequenceFlow id=\"flow1\" sourceRef=\"startEvent\" targetRef=\"bareTask\"/>\n"
                                + "    <serviceTask id=\"bareTask\" name=\"Bare service task\"/>\n"
                                + "    <sequenceFlow id=\"flow2\" sourceRef=\"bareTask\" targetRef=\"endEvent\"/>\n"
                                + "    <endEvent id=\"endEvent\" name=\"End\"/>\n",
                        diLine("startEvent", "bareTask", null, "endEvent"))
                        .getBytes(StandardCharsets.UTF_8),
                null);
        assertThat(deploy.statusCode())
                .as("serviceTask без реализации должен деплоиться (201, DEC-001)")
                .isEqualTo(HttpStatus.CREATED.value());
        JsonNode created = objectMapper.readTree(deploy.body());
        assertThat(created.get("processKey").asText()).isEqualTo(key);

        // Определение зарегистрировано; хранимая модель нормализована
        String xml = objectMapper.readTree(get("/api/v1/processes/" + key + "/bpmn").body())
                .get("bpmnXml").asText();
        assertThat(xml).as("serviceTask нормализован в userTask (id/name сохранены)")
                .contains("<userTask id=\"bareTask\"")
                .contains("name=\"Bare service task\"");
        assertThat(xml).as("serviceTask в хранимой модели отсутствует")
                .doesNotContain("<serviceTask");
        assertThat(repositoryService.createProcessDefinitionQuery()
                        .processDefinitionKey(key).count())
                .as("определение должно быть зарегистрировано")
                .isEqualTo(1);
    }

    // ---------- DEC-008 (round-02): движок enforceTTL — модель без TTL отклоняется ----------

    /**
     * DEC-008 (round-02, ответ на Q-TEST-02): фиксируем поведение движка
     * (enforceTTL), на которое опирается frontend-фикс: корректная модель
     * <b>без</b> {@code camunda:historyTimeToLive} → движок отклоняет деплой
     * (ENGINE-12018 → {@code ParseException} → 400 «Некорректный BPMN-файл»),
     * определение НЕ регистрируется. Frontend round-02
     * ({@code ensureHistoryTtl}, дефолт {@code "30"}) гарантирует этот атрибут
     * у всех процессов create-потока (в т.ч. импорта внешнего .bpmn без TTL);
     * все остальные тесты этого IT деплоят XML c TTL — как генерирует UI после
     * фикса.
     */
    @Test
    void deployBpmnWithoutHistoryTimeToLiveRejectedWith400() throws Exception {
        String key = uniqueKey("noTtl");
        HttpResponse<String> deploy = postMultipart("/api/v1/processes", key + ".bpmn",
                bpmn(key, "No TTL (DEC-008)",
                        userTaskWithAttributes(),
                        diLine("startEvent", "reviewTask", null, "endEvent"),
                        null) // без camunda:historyTimeToLive
                        .getBytes(StandardCharsets.UTF_8),
                null);
        assertThat(deploy.statusCode())
                .as("модель без camunda:historyTimeToLive должна отклоняться движком (enforceTTL, не 201/500)")
                .isEqualTo(HttpStatus.BAD_REQUEST.value());
        JsonNode body = objectMapper.readTree(deploy.body());
        assertThat(body.get("status").asInt()).isEqualTo(400);
        assertThat(body.get("message").asText()).isEqualTo("Некорректный BPMN-файл");

        // Определение не зарегистрировано (деплой откачен)
        assertThat(repositoryService.createProcessDefinitionQuery()
                        .processDefinitionKey(key).count())
                .as("определение после отклонённого деплоя не должно быть создано")
                .isZero();
    }

    // ---------- хелперы: REST ----------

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

    /** POST с JSON-телом (TASK-012: «закончить шаг»). */
    private HttpResponse<String> post(String path, String body) throws Exception {
        return httpClient.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    /**
     * Отправляет {@code multipart/form-data} POST (конвенция существующих IT):
     * часть {@code file} (если задана) + опц. текстовая часть {@code name}.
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

    private String uniqueKey(String base) {
        String suffix = UUID.randomUUID().toString()
                .replace("-", "").substring(0, 8).toLowerCase(Locale.ROOT);
        return base + "-" + suffix;
    }

    // ---------- хелперы: BPMN-XML (как отдаёт Modeler.saveXML: модель + DI) ----------

    /**
     * Полный executable BPMN 2.0 документ с camunda-namespace и
     * {@code bpmndi:BPMNDiagram}/{@code BPMNPlane} (DI) — репрезентация XML,
     * который генерирует {@code Modeler.saveXML} (UI всегда отдаёт DI).
     *
     * @param key          process id (уникальный на тест)
     * @param name         process name
     * @param flowElements тело процесса (узлы/потоки)
     * @param di           содержимое {@code BPMNPlane} (shapes/edges)
     */
    private String bpmn(String key, String name, String flowElements, String di) {
        // camunda:historyTimeToLive обязателен: движок с enforceTTL отклоняет модель
        // без TTL (ENGINE-12018 → ParseException → 400), конвенция всех IT-ресурсов.
        return bpmn(key, name, flowElements, di, "30");
    }

    /**
     * То же, что {@link #bpmn(String, String, String, String)}, но с явным
     * {@code camunda:historyTimeToLive}: {@code null} — атрибут <b>не</b>
     * ставится (тест отклонения движком, DEC-008).
     */
    private String bpmn(String key, String name, String flowElements, String di,
                        String historyTimeToLive) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n");
        sb.append("<definitions xmlns=\"").append(BPMN_NS).append("\"\n")
                .append("             xmlns:bpmndi=\"http://www.omg.org/spec/BPMN/20100524/DI\"\n")
                .append("             xmlns:dc=\"http://www.omg.org/spec/DD/20100524/DC\"\n")
                .append("             xmlns:di=\"http://www.omg.org/spec/DD/20100524/DI\"\n")
                .append("             xmlns:camunda=\"http://camunda.org/schema/1.0/bpmn\"\n")
                .append("             xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\"\n")
                .append("             targetNamespace=\"http://net.tyt.process/bpmn-test\">\n");
        sb.append("  <process id=\"").append(key).append("\" name=\"").append(name)
                .append("\" isExecutable=\"true\"");
        if (historyTimeToLive != null) {
            sb.append(" camunda:historyTimeToLive=\"").append(historyTimeToLive).append("\"");
        }
        sb.append(">\n");
        sb.append(flowElements);
        sb.append("  </process>\n");
        sb.append("  <bpmndi:BPMNDiagram id=\"BPMNDiagram_1\">\n");
        sb.append("    <bpmndi:BPMNPlane id=\"BPMNPlane_1\" bpmnElement=\"")
                .append(key).append("\">\n");
        sb.append(di);
        sb.append("    </bpmndi:BPMNPlane>\n");
        sb.append("  </bpmndi:BPMNDiagram>\n");
        sb.append("</definitions>\n");
        return sb.toString();
    }

    /** userTask «reviewTask» со всем набором camunda-атрибутов (AC-01/AC-03). */
    private String userTaskWithAttributes() {
        return "    <startEvent id=\"startEvent\" name=\"Start\"/>\n"
                + "    <sequenceFlow id=\"flow1\" sourceRef=\"startEvent\" targetRef=\"reviewTask\"/>\n"
                + "    <userTask id=\"reviewTask\" name=\"Review step\"\n"
                + "              camunda:assignee=\"jane\"\n"
                + "              camunda:candidateUsers=\"joe,jack\"\n"
                + "              camunda:candidateGroups=\"management,devops\"\n"
                + "              camunda:formKey=\"review-form\"/>\n"
                + "    <sequenceFlow id=\"flow2\" sourceRef=\"reviewTask\" targetRef=\"endEvent\"/>\n"
                + "    <endEvent id=\"endEvent\" name=\"End\"/>\n";
    }

    /** userTask «versionTask» с задаваемым {@code camunda:assignee} (AC-04). */
    private String userTaskWithAssignee(String assignee) {
        return "    <startEvent id=\"startEvent\" name=\"Start\"/>\n"
                + "    <sequenceFlow id=\"flow1\" sourceRef=\"startEvent\" targetRef=\"versionTask\"/>\n"
                + "    <userTask id=\"versionTask\" name=\"Versioned task\"\n"
                + "              camunda:assignee=\"" + assignee + "\"/>\n"
                + "    <sequenceFlow id=\"flow2\" sourceRef=\"versionTask\" targetRef=\"endEvent\"/>\n"
                + "    <endEvent id=\"endEvent\" name=\"End\"/>\n";
    }

    /** serviceTask «autoService» с {@code camunda:delegateExpression} (AC-02). */
    private String serviceTaskWithDelegateExpression() {
        return "    <startEvent id=\"startEvent\" name=\"Start\"/>\n"
                + "    <sequenceFlow id=\"flow1\" sourceRef=\"startEvent\" targetRef=\"autoService\"/>\n"
                + "    <serviceTask id=\"autoService\" name=\"Auto service\"\n"
                + "                 camunda:delegateExpression=\"${" + DELEGATE_BEAN + "}\"/>\n"
                + "    <sequenceFlow id=\"flow2\" sourceRef=\"autoService\" targetRef=\"endEvent\"/>\n"
                + "    <endEvent id=\"endEvent\" name=\"End\"/>\n";
    }

    /** serviceTask «classTask» с {@code camunda:class} (AC-02). */
    private String serviceTaskWithClass() {
        return "    <startEvent id=\"startEvent\" name=\"Start\"/>\n"
                + "    <sequenceFlow id=\"flow1\" sourceRef=\"startEvent\" targetRef=\"classTask\"/>\n"
                + "    <serviceTask id=\"classTask\" name=\"Class service\"\n"
                + "                 camunda:class=\"" + DELEGATE_CLASS + "\"/>\n"
                + "    <sequenceFlow id=\"flow2\" sourceRef=\"classTask\" targetRef=\"endEvent\"/>\n"
                + "    <endEvent id=\"endEvent\" name=\"End\"/>\n";
    }

    /**
     * Минимальный DI-блок (shapes + edges) линейной раскладки
     * startEvent → task1 → (task2) → endEvent; пустой id задачи пропускается.
     */
    private String diLine(String startId, String task1, String task2, String endId) {
        StringBuilder sb = new StringBuilder();
        sb.append(diShape(startId, 100, 36, 36));
        sb.append(diEdge("flow1", 136, 176));
        if (task1 != null) {
            sb.append(diShape(task1, 176, 100, 80));
            sb.append(diEdge("flow2", 276, task2 != null ? 316 : 316));
        }
        if (task2 != null) {
            sb.append(diShape(task2, 316, 100, 80));
            sb.append(diEdge("flow3", 416, 456));
        }
        sb.append(diShape(endId, task2 != null ? 456 : 316, 36, 36));
        return sb.toString();
    }

    private String diShape(String id, int x, int width, int height) {
        return "      <bpmndi:BPMNShape id=\"" + id + "_di\" bpmnElement=\"" + id + "\">\n"
                + "        <dc:Bounds x=\"" + x + "\" y=\"120\" width=\"" + width
                + "\" height=\"" + height + "\"/>\n"
                + "      </bpmndi:BPMNShape>\n";
    }

    private String diEdge(String id, int x1, int x2) {
        return "      <bpmndi:BPMNEdge id=\"" + id + "_di\" bpmnElement=\"" + id + "\">\n"
                + "        <di:waypoint x=\"" + x1 + "\" y=\"138\"/>\n"
                + "        <di:waypoint x=\"" + x2 + "\" y=\"138\"/>\n"
                + "      </bpmndi:BPMNEdge>\n";
    }

    private String readResource(String deploymentId, String resourceName) throws Exception {
        try (InputStream in = repositoryService.getResourceAsStream(deploymentId, resourceName)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
