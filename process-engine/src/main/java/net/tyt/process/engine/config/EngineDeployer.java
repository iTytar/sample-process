package net.tyt.process.engine.config;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;

import net.tyt.process.engine.service.StepNormalizationService;
import org.camunda.bpm.engine.RepositoryService;
import org.camunda.bpm.engine.repository.DeploymentBuilder;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Явный автодеплой {@code bpmn/sample-process.bpmn} при старте контекста
 * (design.md §4.3, ADR-001, DEC-017; TASK-012 — ADR-002 рев. 2, DEC-008 п.1).
 *
 * <p>При standalone-ядре встроенного деплоя Boot-стартера нет — процесс
 * деплоится явно через {@link RepositoryService}. Используется
 * {@link DeploymentBuilder#enableDuplicateFiltering()} для идемпотентного
 * деплоя (повторный запуск не создаёт дубликат).
 *
 * <p><b>Нормализация (TASK-012, ADR-002 рев. 2, DEC-008 п.1):</b> classpath-ресурс
 * читается байтами → {@link StepNormalizationService#normalize(byte[])} →
 * {@code addInputStream("sample-process.bpmn", ...)} — демо-схема нормализуется тем
 * же механизмом, что и REST-деплой (имя ресурса/деплоя без изменений;
 * нормализованные байты детерминированы → повторный автодеплой при рестартах не
 * создаёт дубли версий).
 *
 * <p>Выполняется после того, как {@link RepositoryService} создан в
 * {@link ProcessEngineConfig} (жадная зависимость от
 * {@code SpringProcessEngineConfiguration}); благодаря этому к моменту запуска
 * процесса из IT {@code sampleProcess} уже задеплоен (AC-02, AC-06).
 */
@Component
public class EngineDeployer implements ApplicationRunner {

    /** Classpath-ресурс демо-схемы (имя ресурса деплоя не меняется, ADR-002 рев. 2). */
    private static final String SAMPLE_RESOURCE = "bpmn/sample-process.bpmn";
    private static final String DEPLOYMENT_NAME = "sample-process-deployment";

    private final RepositoryService repositoryService;
    private final StepNormalizationService stepNormalizationService;

    public EngineDeployer(RepositoryService repositoryService,
                          StepNormalizationService stepNormalizationService) {
        this.repositoryService = repositoryService;
        this.stepNormalizationService = stepNormalizationService;
    }

    @Override
    public void run(ApplicationArguments args) {
        // TASK-012 (ADR-002 рев. 2): демо тоже проходит нормализацию
        // (serviceTask → userTask) — единая стандартная реализация для всех путей
        // деплоя; имя ресурса/деплоя и enableDuplicateFiltering — без изменений.
        byte[] sampleBpmn = readClasspathResource(SAMPLE_RESOURCE);
        byte[] normalizedBpmn = stepNormalizationService.normalize(sampleBpmn);
        DeploymentBuilder builder = repositoryService.createDeployment()
                .name(DEPLOYMENT_NAME)
                .addInputStream(SAMPLE_RESOURCE, new ByteArrayInputStream(normalizedBpmn))
                .enableDuplicateFiltering();
        builder.deploy();
    }

    /**
     * Читает classpath-ресурс байтами.
     *
     * @param path classpath-путь ресурса
     * @return содержимое ресурса
     * @throws IllegalStateException если ресурс не найден или не читается — сбой
     *                               конфигурации при старте (не маскируется)
     */
    private byte[] readClasspathResource(String path) {
        try (InputStream in = EngineDeployer.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("Ресурс не найден на classpath: " + path);
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new IllegalStateException("Не удалось прочитать BPMN-ресурс: " + path, e);
        }
    }
}
