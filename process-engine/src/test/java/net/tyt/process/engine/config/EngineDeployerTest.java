package net.tyt.process.engine.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.InputStream;

import net.tyt.process.engine.service.StepNormalizationService;
import org.camunda.bpm.engine.RepositoryService;
import org.camunda.bpm.engine.repository.Deployment;
import org.camunda.bpm.engine.repository.DeploymentBuilder;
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
import org.springframework.boot.DefaultApplicationArguments;

/**
 * Unit-тесты {@link EngineDeployer} (TASK-012, T-02, ADR-002 рев. 2, DEC-008 п.1).
 * Без Spring-контекста: mock {@link RepositoryService}; classpath-ресурс
 * {@code bpmn/sample-process.bpmn} читается реально (он на тест-класспухе).
 */
@ExtendWith(MockitoExtension.class)
class EngineDeployerTest {

    private static final String SAMPLE_RESOURCE = "bpmn/sample-process.bpmn";
    private static final String DEPLOYMENT_NAME = "sample-process-deployment";

    @Mock
    private RepositoryService repositoryService;

    @Mock
    private StepNormalizationService normalizationService;

    private EngineDeployer engineDeployer;

    @BeforeEach
    void setUp() {
        engineDeployer = new EngineDeployer(repositoryService, normalizationService);
    }

    private void stubDeploymentBuilder() {
        DeploymentBuilder builder = mock(DeploymentBuilder.class);
        Deployment deployment = mock(Deployment.class);
        when(repositoryService.createDeployment()).thenReturn(builder);
        when(builder.name(anyString())).thenReturn(builder);
        when(builder.addInputStream(anyString(), any(InputStream.class))).thenReturn(builder);
        when(builder.enableDuplicateFiltering()).thenReturn(builder);
        when(builder.deploy()).thenReturn(deployment);
    }

    private byte[] classpathResource() throws Exception {
        try (InputStream in = EngineDeployerTest.class.getClassLoader().getResourceAsStream(SAMPLE_RESOURCE)) {
            assertThat(in).as("classpath-ресурс %s доступен", SAMPLE_RESOURCE).isNotNull();
            return in.readAllBytes();
        }
    }

    @Test
    void runNormalizesClasspathResourceAndDeploysWithSameResourceName() throws Exception {
        // Контракт (T-02): normalize вызывается на classpath-ресурсе; addInputStream —
        // с именем sample-process.bpmn; enableDuplicateFiltering сохранён; имя деплоя без изменений.
        stubDeploymentBuilder();
        byte[] classpathBytes = classpathResource();
        byte[] normalizedBytes = "NORMALIZED-DEMO-BPMN".getBytes();
        when(normalizationService.normalize(any(byte[].class))).thenReturn(normalizedBytes);

        engineDeployer.run(new DefaultApplicationArguments());

        ArgumentCaptor<byte[]> normalizeCaptor = ArgumentCaptor.forClass(byte[].class);
        verify(normalizationService).normalize(normalizeCaptor.capture());
        assertThat(normalizeCaptor.getValue()).isEqualTo(classpathBytes);

        ArgumentCaptor<InputStream> streamCaptor = ArgumentCaptor.forClass(InputStream.class);
        verify(repositoryService.createDeployment()).name(DEPLOYMENT_NAME);
        verify(repositoryService.createDeployment())
                .addInputStream(eq(SAMPLE_RESOURCE), streamCaptor.capture());
        assertThat(streamCaptor.getValue().readAllBytes()).isEqualTo(normalizedBytes);
        verify(repositoryService.createDeployment()).enableDuplicateFiltering();
        verify(repositoryService.createDeployment()).deploy();
    }

    @Test
    void runDeploysNormalizedModelWithUserTaskAndNoDelegateExpression() throws Exception {
        // Сквозной (без mock нормализатора): демо-ресурс реально нормализуется —
        // sampleTask становится userTask, delegateExpression отсутствует (T-02 чистка).
        EngineDeployer real = new EngineDeployer(repositoryService, new StepNormalizationService());
        stubDeploymentBuilder();

        real.run(new DefaultApplicationArguments());

        ArgumentCaptor<InputStream> streamCaptor = ArgumentCaptor.forClass(InputStream.class);
        verify(repositoryService.createDeployment())
                .addInputStream(eq(SAMPLE_RESOURCE), streamCaptor.capture());
        byte[] deployed = streamCaptor.getValue().readAllBytes();

        BpmnModelInstance model =
                Bpmn.readModelFromStream(new ByteArrayInputStream(deployed));
        assertThat(model.getModelElementsByType(ServiceTask.class)).isEmpty();
        UserTask ut = (UserTask) model.getModelElementById("sampleTask");
        assertThat(ut).isNotNull();
        assertThat(ut.getName()).isEqualTo("Sample auto task (demo)");
        // У узла sampleTask camunda-реализации нет (T-02 чистка); process-level
        // ${processCompletionListener} сохранён (legit-атрибут process-level listener'а).
        assertThat(ut.getDomElement().getAttribute("camunda:delegateExpression")).isNull();
        String deployedXml = new String(deployed);
        assertThat(deployedXml).doesNotContain("sampleAutoCompleteDelegate");
        assertThat(deployedXml).contains("${processCompletionListener}");
    }
}
