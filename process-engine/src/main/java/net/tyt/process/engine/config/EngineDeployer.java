package net.tyt.process.engine.config;

import org.camunda.bpm.engine.RepositoryService;
import org.camunda.bpm.engine.repository.DeploymentBuilder;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Явный автодеплой {@code bpmn/sample-process.bpmn} при старте контекста
 * (design.md §4.3, ADR-001, DEC-017).
 *
 * <p>При standalone-ядре встроенного деплоя Boot-стартера нет — процесс
 * деплоится явно через {@link RepositoryService}. Используется
 * {@link DeploymentBuilder#enableDuplicateFiltering()} для идемпотентного
 * деплоя (повторный запуск не создаёт дубликат).
 *
 * <p>Выполняется после того, как {@link RepositoryService} создан в
 * {@link ProcessEngineConfig} (жадная зависимость от
 * {@code SpringProcessEngineConfiguration}); благодаря этому к моменту запуска
 * процесса из IT {@code sampleProcess} уже задеплоен (AC-02, AC-06).
 */
@Component
public class EngineDeployer implements ApplicationRunner {

    private final RepositoryService repositoryService;

    public EngineDeployer(RepositoryService repositoryService) {
        this.repositoryService = repositoryService;
    }

    @Override
    public void run(ApplicationArguments args) {
        repositoryService.createDeployment()
                .name("sample-process-deployment")
                .addClasspathResource("bpmn/sample-process.bpmn")
                .enableDuplicateFiltering()
                .deploy();
    }
}
