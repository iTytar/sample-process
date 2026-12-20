package net.tyt.process.engine.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.tyt.process.engine.dto.ProcessBpmnDto;
import net.tyt.process.engine.dto.ProcessDefinition;
import net.tyt.process.engine.exception.InvalidBpmnException;
import net.tyt.process.engine.exception.ProcessNotFoundException;
import org.camunda.bpm.engine.ProcessEngineException;
import org.camunda.bpm.engine.RepositoryService;
import org.camunda.bpm.engine.RuntimeService;
import org.camunda.bpm.engine.repository.Deployment;
import org.camunda.bpm.engine.repository.DeploymentBuilder;
import org.camunda.bpm.engine.repository.DeploymentQuery;
import org.camunda.bpm.engine.repository.ProcessDefinitionQuery;
import org.camunda.bpm.engine.runtime.ProcessInstance;
import org.camunda.bpm.model.bpmn.Bpmn;
import org.camunda.bpm.model.bpmn.BpmnModelInstance;
import org.camunda.bpm.model.bpmn.instance.ServiceTask;
import org.camunda.bpm.model.bpmn.instance.UserTask;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

/**
 * Unit-тесты {@link ProcessService} (design.md §12.1, AC-06 часть).
 * Без Spring-контекста: mock {@link RuntimeService}, {@link RepositoryService}.
 */
@ExtendWith(MockitoExtension.class)
class ProcessServiceTest {

    private static final String PROCESS_KEY = "sampleProcess";
    private static final String PI_ID = "01a2b3c4-d5e6-4f78-9a1b-cdef01234567";

    @Mock
    private RuntimeService runtimeService;

    @Mock
    private RepositoryService repositoryService;

    private ProcessService processService;

    @BeforeEach
    void setUp() {
        // Реальный нормализатор (TASK-012, T-02): unit-тесты проверяют, что в
        // DeploymentBuilder уходят нормализованные / исходные байты.
        processService = new ProcessService(runtimeService, repositoryService,
                new StepNormalizationService());
    }

    private void stubDeployed(boolean deployed) {
        ProcessDefinitionQuery query = org.mockito.Mockito.mock(ProcessDefinitionQuery.class);
        when(repositoryService.createProcessDefinitionQuery()).thenReturn(query);
        when(query.processDefinitionKey(PROCESS_KEY)).thenReturn(query);
        when(query.count()).thenReturn(deployed ? 1L : 0L);
    }

    @Test
    void startProcessReturnsProcessInstanceIdWhenDeployed() {
        stubDeployed(true);
        ProcessInstance processInstance = org.mockito.Mockito.mock(ProcessInstance.class);
        when(processInstance.getProcessInstanceId()).thenReturn(PI_ID);
        when(runtimeService.startProcessInstanceByKey(PROCESS_KEY)).thenReturn(processInstance);

        String result = processService.startProcess(PROCESS_KEY, null);

        assertThat(result).isEqualTo(PI_ID);
    }

    @Test
    void startProcessWithTaskIdUsesBusinessKeyAndVariable() {
        // TASK-008/ADR-001/DEC-002: при taskId != null — startProcessInstanceByKey(key,
        // businessKey, {taskId}), где businessKey = переменная taskId = id задачи.
        UUID taskId = UUID.randomUUID();
        stubDeployed(true);
        ProcessInstance processInstance = org.mockito.Mockito.mock(ProcessInstance.class);
        when(processInstance.getProcessInstanceId()).thenReturn(PI_ID);
        when(runtimeService.startProcessInstanceByKey(
                eq(PROCESS_KEY), eq(taskId.toString()), anyMap()))
                .thenReturn(processInstance);

        String result = processService.startProcess(PROCESS_KEY, taskId);

        assertThat(result).isEqualTo(PI_ID);
        verify(runtimeService).startProcessInstanceByKey(
                PROCESS_KEY, taskId.toString(), Map.of("taskId", taskId.toString()));
    }

    @Test
    void startProcessWithoutTaskIdUsesLegacyCall() {
        // TASK-008 обратная совместимость (NFR-05): taskId == null → прежнее поведение,
        // перегрузка startProcessInstanceByKey(key) БЕЗ businessKey/переменных.
        UUID taskId = null;
        stubDeployed(true);
        ProcessInstance processInstance = org.mockito.Mockito.mock(ProcessInstance.class);
        when(processInstance.getProcessInstanceId()).thenReturn(PI_ID);
        when(runtimeService.startProcessInstanceByKey(PROCESS_KEY)).thenReturn(processInstance);

        String result = processService.startProcess(PROCESS_KEY, taskId);

        assertThat(result).isEqualTo(PI_ID);
        verify(runtimeService).startProcessInstanceByKey(PROCESS_KEY);
    }

    @Test
    void startProcessThrowsWhenProcessKeyBlank() {
        assertThatThrownBy(() -> processService.startProcess("   ", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("processKey");
        assertThatThrownBy(() -> processService.startProcess(null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void startProcessThrowsProcessNotFoundWhenNotDeployed() {
        stubDeployed(false);
        assertThatThrownBy(() -> processService.startProcess(PROCESS_KEY, null))
                .isInstanceOf(ProcessNotFoundException.class)
                .hasMessage("Процесс не найден: " + PROCESS_KEY);
    }

    @Test
    void startProcessDoesNotMaskEngineExceptionAsNotFound() {
        // DEF-002 (round-02): определение задеплоено, но движок бросает ошибку
        // (конфигурирование/DI/выполнение) — НЕ маскируем её под 404. ProcessEngineException
        // пробрасывается наружу; GlobalExceptionHandler трактует её как 500 (design.md §7, ADR-005).
        stubDeployed(true);
        when(runtimeService.startProcessInstanceByKey(PROCESS_KEY))
                .thenThrow(new ProcessEngineException("engine failure"));

        assertThatThrownBy(() -> processService.startProcess(PROCESS_KEY, null))
                .isInstanceOf(ProcessEngineException.class)
                .hasMessage("engine failure");
    }

    // ---- listProcesses (ADR-001) ----

    @Test
    void listProcessesQueriesLatestVersionOrderedByDeploymentTimeDesc() {
        ProcessDefinitionQuery query = org.mockito.Mockito.mock(ProcessDefinitionQuery.class);
        when(repositoryService.createProcessDefinitionQuery()).thenReturn(query);
        when(query.latestVersion()).thenReturn(query);
        when(query.orderByDeploymentTime()).thenReturn(query);
        when(query.desc()).thenReturn(query);
        org.camunda.bpm.engine.repository.ProcessDefinition pd = camundaDefinition(
                "sampleProcess", 1, Date.from(Instant.parse("2026-12-03T10:00:00.123Z")));
        when(query.list()).thenReturn(List.of(pd));

        List<ProcessDefinition> result = processService.listProcesses();

        assertThat(result).hasSize(1);
        ProcessDefinition dto = result.get(0);
        assertThat(dto.processKey()).isEqualTo("sampleProcess");
        assertThat(dto.name()).isEqualTo("Sample process (task event audit)");
        assertThat(dto.version()).isEqualTo(1);
        assertThat(dto.deploymentTime()).isEqualTo(Instant.parse("2026-12-03T10:00:00.123Z"));
        assertThat(dto.deploymentId()).isEqualTo("deploy-1");
        assertThat(dto.resourceName()).isEqualTo("sample-process.bpmn");
    }

    @Test
    void listProcessesReturnsEmptyListWhenNoDefinitions() {
        ProcessDefinitionQuery query = org.mockito.Mockito.mock(ProcessDefinitionQuery.class);
        when(repositoryService.createProcessDefinitionQuery()).thenReturn(query);
        when(query.latestVersion()).thenReturn(query);
        when(query.orderByDeploymentTime()).thenReturn(query);
        when(query.desc()).thenReturn(query);
        when(query.list()).thenReturn(List.of());

        assertThat(processService.listProcesses()).isEmpty();
    }

    // ---- deployProcess (ADR-002) ----

    private void stubDeploymentTime(Deployment deployment) {
        DeploymentQuery deploymentQuery = org.mockito.Mockito.mock(DeploymentQuery.class);
        when(repositoryService.createDeploymentQuery()).thenReturn(deploymentQuery);
        when(deploymentQuery.deploymentId("deploy-1")).thenReturn(deploymentQuery);
        when(deploymentQuery.singleResult()).thenReturn(deployment);
    }

    private org.camunda.bpm.engine.repository.ProcessDefinition camundaDefinition(
            String key, int version, Date deploymentTime) {
        org.camunda.bpm.engine.repository.ProcessDefinition pd =
                org.mockito.Mockito.mock(org.camunda.bpm.engine.repository.ProcessDefinition.class);
        when(pd.getKey()).thenReturn(key);
        when(pd.getName()).thenReturn("Sample process (task event audit)");
        when(pd.getVersion()).thenReturn(version);
        when(pd.getDeploymentId()).thenReturn("deploy-1");
        when(pd.getResourceName()).thenReturn("sample-process.bpmn");
        Deployment deployment = org.mockito.Mockito.mock(Deployment.class);
        when(deployment.getDeploymentTime()).thenReturn(deploymentTime);
        stubDeploymentTime(deployment);
        return pd;
    }

    /**
     * Валидный BPMN (без serviceTask) — TASK-012: деплой сначала проходит
     * нормализацию, поэтому «пустой» файл должен быть реальной моделью.
     */
    private MultipartFile bpmnFile(String filename) {
        BpmnModelInstance model = Bpmn.createProcess("sampleProcess")
                .startEvent("start")
                .userTask("step").name("Шаг")
                .endEvent("end")
                .done();
        return new MockMultipartFile("file", filename, "application/octet-stream",
                modelBytes(model));
    }

    private static byte[] modelBytes(BpmnModelInstance model) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Bpmn.writeModelToStream(out, model);
            return out.toByteArray();
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static BpmnModelInstance parseModel(byte[] xml) {
        return Bpmn.readModelFromStream(new ByteArrayInputStream(xml));
    }

    private ArgumentCaptor<InputStream> deployedStream() throws Exception {
        ArgumentCaptor<InputStream> captor = ArgumentCaptor.forClass(InputStream.class);
        verify(repositoryService.createDeployment()).addInputStream(any(String.class), captor.capture());
        return captor;
    }

    private void stubDeploy(ProcessDefinitionQuery query, Deployment deployment) {
        DeploymentBuilder builder = org.mockito.Mockito.mock(DeploymentBuilder.class);
        when(repositoryService.createDeployment()).thenReturn(builder);
        when(builder.name(any(String.class))).thenReturn(builder);
        when(builder.addInputStream(any(String.class), any())).thenReturn(builder);
        when(builder.enableDuplicateFiltering()).thenReturn(builder);
        when(builder.deploy()).thenReturn(deployment);
        when(repositoryService.createProcessDefinitionQuery()).thenReturn(query);
        when(query.deploymentId(eq("deploy-1"))).thenReturn(query);
    }

    @Test
    void deployProcessUsesProvidedNameAndReturnsDefinition() throws Exception {
        ProcessDefinitionQuery query = org.mockito.Mockito.mock(ProcessDefinitionQuery.class);
        Deployment deployment = org.mockito.Mockito.mock(Deployment.class);
        when(deployment.getId()).thenReturn("deploy-1");
        stubDeploy(query, deployment);
        org.camunda.bpm.engine.repository.ProcessDefinition pd = camundaDefinition(
                "sampleProcess", 1, Date.from(Instant.parse("2026-12-03T10:00:00.123Z")));
        when(query.list()).thenReturn(List.of(pd));

        ProcessDefinition result = processService.deployProcess(bpmnFile("sample-process.bpmn"),
                "Мой первый процесс");

        assertThat(result.processKey()).isEqualTo("sampleProcess");
        assertThat(result.name()).isEqualTo("Sample process (task event audit)");
        verify(repositoryService.createDeployment()).name("Мой первый процесс");
        verify(repositoryService.createDeployment()).enableDuplicateFiltering();
    }

    @Test
    void deployProcessUsesFilenameWhenNameBlank() throws Exception {
        ProcessDefinitionQuery query = org.mockito.Mockito.mock(ProcessDefinitionQuery.class);
        Deployment deployment = org.mockito.Mockito.mock(Deployment.class);
        when(deployment.getId()).thenReturn("deploy-1");
        stubDeploy(query, deployment);
        org.camunda.bpm.engine.repository.ProcessDefinition pd = camundaDefinition(
                "sampleProcess", 1, Date.from(Instant.parse("2026-12-03T10:00:00.123Z")));
        when(query.list()).thenReturn(List.of(pd));

        processService.deployProcess(bpmnFile("sample-process.bpmn"), "   ");

        verify(repositoryService.createDeployment()).name("sample-process.bpmn");
    }

    @Test
    void deployProcessRejectsNullFile() {
        assertThatThrownBy(() -> processService.deployProcess(null, null))
                .isInstanceOf(InvalidBpmnException.class)
                .hasMessageContaining("файл");
    }

    @Test
    void deployProcessRejectsEmptyFile() {
        MockMultipartFile empty = new MockMultipartFile("file", "x.bpmn",
                "application/octet-stream", new byte[0]);
        assertThatThrownBy(() -> processService.deployProcess(empty, null))
                .isInstanceOf(InvalidBpmnException.class);
    }

    @Test
    void deployProcessRejectsWrongExtension() {
        assertThatThrownBy(() -> processService.deployProcess(bpmnFile("process.txt"), null))
                .isInstanceOf(InvalidBpmnException.class)
                .hasMessageContaining(".bpmn");
    }

    @Test
    void deployProcessTranslatesParseExceptionToInvalidBpmn() {
        // ADR-002: parse-ошибка невалидной BPMN-модели (корректный XML, нарушенная
        // структура) бросает org.camunda.bpm.engine.ParseException (подкласс
        // ProcessEngineException, ENGINE-09005) → переводится в InvalidBpmnException (400).
        DeploymentBuilder builder = org.mockito.Mockito.mock(DeploymentBuilder.class);
        when(repositoryService.createDeployment()).thenReturn(builder);
        when(builder.name(any(String.class))).thenReturn(builder);
        when(builder.addInputStream(any(String.class), any())).thenReturn(builder);
        when(builder.enableDuplicateFiltering()).thenReturn(builder);
        when(builder.deploy()).thenThrow(new org.camunda.bpm.engine.ParseException(
                "ENGINE-09005 Could not parse BPMN process. Errors:", "sample-process.bpmn",
                List.of(), List.of()));

        assertThatThrownBy(() -> processService.deployProcess(bpmnFile("sample-process.bpmn"), null))
                .isInstanceOf(InvalidBpmnException.class)
                .hasMessage(InvalidBpmnException.MESSAGE);
    }

    @Test
    void deployProcessTranslatesSaxParseExceptionCauseToInvalidBpmn() {
        // DEC-007 (вариант B): файл-не-XML (мусорная строка с расширением .bpmn)
        // бросает базовый ProcessEngineException с корневой причиной
        // org.xml.sax.SAXParseException (ENGINE-09003) — это тоже ошибка запроса
        // клиента («повреждённый BPMN», AC-05) → переводится в InvalidBpmnException (400).
        DeploymentBuilder builder = org.mockito.Mockito.mock(DeploymentBuilder.class);
        when(repositoryService.createDeployment()).thenReturn(builder);
        when(builder.name(any(String.class))).thenReturn(builder);
        when(builder.addInputStream(any(String.class), any())).thenReturn(builder);
        when(builder.enableDuplicateFiltering()).thenReturn(builder);
        when(builder.deploy()).thenThrow(new ProcessEngineException(
                "ENGINE-09003 Could not parse 'sample-process.bpmn'",
                new org.xml.sax.SAXParseException("Content is not allowed in prolog.",
                        new org.xml.sax.helpers.LocatorImpl())));

        assertThatThrownBy(() -> processService.deployProcess(bpmnFile("sample-process.bpmn"), null))
                .isInstanceOf(InvalidBpmnException.class)
                .hasMessage(InvalidBpmnException.MESSAGE);
    }

    @Test
    void deployProcessDoesNotMaskOtherEngineException() {
        // «Не маскировать» (ADR-002, наследует ADR-005 TASK-003): прочая
        // ProcessEngineException (конфигурация/DI/выполнение), НЕ parse-ошибка,
        // пробрасывается наружу → generic → 500.
        DeploymentBuilder builder = org.mockito.Mockito.mock(DeploymentBuilder.class);
        when(repositoryService.createDeployment()).thenReturn(builder);
        when(builder.name(any(String.class))).thenReturn(builder);
        when(builder.addInputStream(any(String.class), any())).thenReturn(builder);
        when(builder.enableDuplicateFiltering()).thenReturn(builder);
        when(builder.deploy()).thenThrow(new ProcessEngineException("DB down"));

        assertThatThrownBy(() -> processService.deployProcess(bpmnFile("sample-process.bpmn"), null))
                .isInstanceOf(ProcessEngineException.class)
                .hasMessage("DB down");
    }

    // ---- deployProcess: нормализация (TASK-012, T-02, ADR-002 рев. 2) ----

    @Test
    void deployProcessDeploysNormalizedBytesWhenServiceTaskPresent() throws Exception {
        // serviceTask → userTask (id/name сохранены, camunda-реализации сброшены).
        ProcessDefinitionQuery query = org.mockito.Mockito.mock(ProcessDefinitionQuery.class);
        Deployment deployment = org.mockito.Mockito.mock(Deployment.class);
        when(deployment.getId()).thenReturn("deploy-1");
        stubDeploy(query, deployment);
        org.camunda.bpm.engine.repository.ProcessDefinition pd = camundaDefinition(
                "sampleProcess", 1, Date.from(Instant.parse("2026-12-03T10:00:00.123Z")));
        when(query.list()).thenReturn(List.of(pd));

        BpmnModelInstance model = Bpmn.createProcess("normalizedProcess")
                .startEvent("start")
                .serviceTask("autoStep")
                .name("Авто шаг")
                .camundaClass("com.example.SomeDelegate")
                .endEvent("end")
                .done();
        byte[] input = modelBytes(model);
        MultipartFile file = new MockMultipartFile("file", "norm.bpmn",
                "application/octet-stream", input);

        processService.deployProcess(file, null);

        ArgumentCaptor<InputStream> captor = deployedStream();
        byte[] deployed = captor.getValue().readAllBytes();
        assertThat(deployed).isNotEqualTo(input);
        BpmnModelInstance deployedModel = parseModel(deployed);
        assertThat(deployedModel.getModelElementsByType(ServiceTask.class)).isEmpty();
        UserTask ut = (UserTask) deployedModel.getModelElementById("autoStep");
        assertThat(ut).isNotNull();
        assertThat(ut.getName()).isEqualTo("Авто шаг");
    }

    @Test
    void deployProcessDeploysOriginalBytesWhenNoServiceTaskAndListenerPresent() throws Exception {
        // Идемпотентность (ADR-002, расширена DEC-010 TASK-013 round-02): модель
        // без serviceTask И с вшитым process-level listener'ом (демо-конвенция)
        // → исходные байты без пересериализации.
        ProcessDefinitionQuery query = org.mockito.Mockito.mock(ProcessDefinitionQuery.class);
        Deployment deployment = org.mockito.Mockito.mock(Deployment.class);
        when(deployment.getId()).thenReturn("deploy-1");
        stubDeploy(query, deployment);
        org.camunda.bpm.engine.repository.ProcessDefinition pd = camundaDefinition(
                "sampleProcess", 1, Date.from(Instant.parse("2026-12-03T10:00:00.123Z")));
        when(query.list()).thenReturn(List.of(pd));

        BpmnModelInstance model = Bpmn.createProcess("noServiceProcess")
                .startEvent("start")
                .userTask("step").name("Шаг")
                .endEvent("end")
                .done();
        // DEC-010: process-level завершающий listener (конвенция sample-process.bpmn).
        org.camunda.bpm.model.bpmn.instance.ExtensionElements ee =
                model.newInstance(org.camunda.bpm.model.bpmn.instance.ExtensionElements.class);
        org.camunda.bpm.model.bpmn.instance.camunda.CamundaExecutionListener listener =
                model.newInstance(
                        org.camunda.bpm.model.bpmn.instance.camunda.CamundaExecutionListener.class);
        listener.setCamundaEvent("end");
        listener.setCamundaDelegateExpression("${processCompletionListener}");
        ee.addChildElement(listener);
        model.getModelElementsByType(org.camunda.bpm.model.bpmn.instance.Process.class)
                .iterator().next().setExtensionElements(ee);
        byte[] input = modelBytes(model);
        MultipartFile file = new MockMultipartFile("file", "nosvc.bpmn",
                "application/octet-stream", input);

        processService.deployProcess(file, null);

        byte[] deployed = deployedStream().getValue().readAllBytes();
        assertThat(Arrays.equals(deployed, input)).isTrue();
    }

    @Test
    void deployProcessPropagatesInvalidBpmnFromNormalization() {
        // Parse-ошибка при нормализации (до createDeployment) → InvalidBpmnException (400),
        // деплой не начинается.
        MultipartFile file = new MockMultipartFile("file", "broken.bpmn",
                "application/octet-stream", "это не XML".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> processService.deployProcess(file, null))
                .isInstanceOf(InvalidBpmnException.class);
        org.mockito.Mockito.verify(repositoryService, org.mockito.Mockito.never()).createDeployment();
    }

    // ---- getProcessBpmn (ADR-002, TASK-009) ----

    private org.camunda.bpm.engine.repository.ProcessDefinition latestVersionResult(
            org.camunda.bpm.engine.repository.ProcessDefinition result) {
        ProcessDefinitionQuery query = org.mockito.Mockito.mock(ProcessDefinitionQuery.class);
        when(repositoryService.createProcessDefinitionQuery()).thenReturn(query);
        when(query.processDefinitionKey(PROCESS_KEY)).thenReturn(query);
        when(query.latestVersion()).thenReturn(query);
        when(query.singleResult()).thenReturn(result);
        return result;
    }

    @Test
    void getProcessBpmnThrowsWhenProcessKeyBlank() {
        assertThatThrownBy(() -> processService.getProcessBpmn("   "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("processKey");
        assertThatThrownBy(() -> processService.getProcessBpmn(null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void getProcessBpmnThrowsProcessNotFoundWhenDefinitionMissing() {
        latestVersionResult(null);
        assertThatThrownBy(() -> processService.getProcessBpmn(PROCESS_KEY))
                .isInstanceOf(ProcessNotFoundException.class)
                .hasMessage("Процесс не найден: " + PROCESS_KEY);
    }

    @Test
    void getProcessBpmnReturnsDtoWithModelFromGetProcessModel() throws Exception {
        // AC-03: getProcessBpmn возвращает BPMN-XML последней версии + метаданные.
        org.camunda.bpm.engine.repository.ProcessDefinition pd =
                org.mockito.Mockito.mock(org.camunda.bpm.engine.repository.ProcessDefinition.class);
        when(pd.getId()).thenReturn("process-def-42");
        when(pd.getKey()).thenReturn(PROCESS_KEY);
        when(pd.getVersion()).thenReturn(3);
        when(pd.getDeploymentId()).thenReturn("deploy-9");
        when(pd.getResourceName()).thenReturn("sample-process.bpmn");
        latestVersionResult(pd);
        String xml = "<?xml version=\"1.0\"?><bpmn:definitions/>";
        when(repositoryService.getProcessModel("process-def-42"))
                .thenReturn(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));

        ProcessBpmnDto dto = processService.getProcessBpmn(PROCESS_KEY);

        assertThat(dto.processKey()).isEqualTo(PROCESS_KEY);
        assertThat(dto.version()).isEqualTo(3);
        assertThat(dto.deploymentId()).isEqualTo("deploy-9");
        assertThat(dto.resourceName()).isEqualTo("sample-process.bpmn");
        assertThat(dto.bpmnXml()).isEqualTo(xml);
        verify(repositoryService).getProcessModel("process-def-42");
    }

    // ---- deleteProcess (ADR-003, TASK-009) ----

    private org.camunda.bpm.engine.repository.ProcessDefinition deploymentWith(String deploymentId) {
        org.camunda.bpm.engine.repository.ProcessDefinition pd =
                org.mockito.Mockito.mock(org.camunda.bpm.engine.repository.ProcessDefinition.class);
        when(pd.getDeploymentId()).thenReturn(deploymentId);
        return pd;
    }

    private ProcessDefinitionQuery listByKeyQuery(List<org.camunda.bpm.engine.repository.ProcessDefinition> definitions) {
        ProcessDefinitionQuery query = org.mockito.Mockito.mock(ProcessDefinitionQuery.class);
        when(repositoryService.createProcessDefinitionQuery()).thenReturn(query);
        when(query.processDefinitionKey(PROCESS_KEY)).thenReturn(query);
        when(query.list()).thenReturn(definitions);
        return query;
    }

    @Test
    void deleteProcessThrowsWhenProcessKeyBlank() {
        assertThatThrownBy(() -> processService.deleteProcess("   "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("processKey");
        assertThatThrownBy(() -> processService.deleteProcess(null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void deleteProcessThrowsProcessNotFoundWhenNoDeployments() {
        listByKeyQuery(List.of());
        assertThatThrownBy(() -> processService.deleteProcess(PROCESS_KEY))
                .isInstanceOf(ProcessNotFoundException.class)
                .hasMessage("Процесс не найден: " + PROCESS_KEY);
    }

    @Test
    void deleteProcessDeletesAllDeploymentsWithCascade() {
        // AC-04: версии могут быть в разных деплоях → удаляется каждый c cascade=true.
        listByKeyQuery(List.of(deploymentWith("deploy-1"), deploymentWith("deploy-2")));

        processService.deleteProcess(PROCESS_KEY);

        verify(repositoryService).deleteDeployment("deploy-1", true);
        verify(repositoryService).deleteDeployment("deploy-2", true);
    }

    @Test
    void deleteProcessDoesNotMaskEngineException() {
        // «Не маскировать» (ADR-003): ошибка каскадного удаления (целостность/
        // конфигурация) — сбой движка → пробрасывается наружу → generic → 500.
        listByKeyQuery(List.of(deploymentWith("deploy-1")));
        doThrow(new ProcessEngineException("integrity violation"))
                .when(repositoryService).deleteDeployment("deploy-1", true);

        assertThatThrownBy(() -> processService.deleteProcess(PROCESS_KEY))
                .isInstanceOf(ProcessEngineException.class)
                .hasMessage("integrity violation");
    }

    // ---- nodeNames (DELIVERY_REWORK: перечень шагов при деплое) ----

    @Test
    void nodeNamesReturnsEmptyWhenDefinitionMissing() {
        ProcessDefinitionQuery query = org.mockito.Mockito.mock(ProcessDefinitionQuery.class);
        when(repositoryService.createProcessDefinitionQuery()).thenReturn(query);
        when(query.deploymentId("deploy-1")).thenReturn(query);
        when(query.list()).thenReturn(List.of());

        assertThat(processService.nodeNames("deploy-1")).isEmpty();
    }

    @Test
    void nodeNamesReturnsEmptyWhenBpmnModelUnavailable() {
        ProcessDefinitionQuery query = org.mockito.Mockito.mock(ProcessDefinitionQuery.class);
        when(repositoryService.createProcessDefinitionQuery()).thenReturn(query);
        when(query.deploymentId("deploy-1")).thenReturn(query);
        org.camunda.bpm.engine.repository.ProcessDefinition pd =
                org.mockito.Mockito.mock(org.camunda.bpm.engine.repository.ProcessDefinition.class);
        when(pd.getId()).thenReturn("process-def-42");
        when(query.list()).thenReturn(List.of(pd));
        when(repositoryService.getBpmnModelInstance("process-def-42")).thenReturn(null);

        assertThat(processService.nodeNames("deploy-1")).isEmpty();
    }

    @Test
    void nodeNamesListsFlowNodeNames() {
        // Реальная BPMN-модель: перечисляются FlowNode-узлы с именем и id (имя(id)).
        BpmnModelInstance model = org.camunda.bpm.model.bpmn.Bpmn.createProcess("sampleProcess")
                .name("Sample")
                .startEvent("start")
                .userTask("userStep").name("Шаг пользователя")
                .serviceTask("autoStep").name("Шаг авто")
                .endEvent("end")
                .done();
        ProcessDefinitionQuery query = org.mockito.Mockito.mock(ProcessDefinitionQuery.class);
        when(repositoryService.createProcessDefinitionQuery()).thenReturn(query);
        when(query.deploymentId("deploy-1")).thenReturn(query);
        org.camunda.bpm.engine.repository.ProcessDefinition pd =
                org.mockito.Mockito.mock(org.camunda.bpm.engine.repository.ProcessDefinition.class);
        when(pd.getId()).thenReturn("process-def-42");
        when(query.list()).thenReturn(List.of(pd));
        when(repositoryService.getBpmnModelInstance("process-def-42")).thenReturn(model);

        assertThat(processService.nodeNames("deploy-1"))
                .contains("Шаг пользователя(userStep)", "Шаг авто(autoStep)");
    }
}
