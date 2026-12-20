package net.tyt.process.engine.config;

import javax.sql.DataSource;

import org.camunda.bpm.engine.HistoryService;
import org.camunda.bpm.engine.ProcessEngine;
import org.camunda.bpm.engine.ProcessEngineConfiguration;
import org.camunda.bpm.engine.RepositoryService;
import org.camunda.bpm.engine.RuntimeService;
import org.camunda.bpm.engine.TaskService;
import org.camunda.bpm.engine.spring.SpringExpressionManager;
import org.camunda.bpm.engine.spring.SpringProcessEngineConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Ручная конфигурация встроенного движка Camunda 7 — standalone-ядро
 * (design.md §4.1/§4.2, ADR-001 Accepted, DEC-017).
 *
 * <p>Boot-стартер {@code camunda-bpm-spring-boot-starter} отменён (его
 * автоконфигурация 7.24.0 ссылается на удалённый в Boot 4.0.x класс
 * {@code HibernateJpaAutoConfiguration} → контекст не стартует, Q-DEV-03).
 * Поэтому движок создаётся вручную через {@link SpringProcessEngineConfiguration}
 * на основе стандартных Spring-бинов {@link DataSource}/
 * {@link PlatformTransactionManager} из {@code spring-boot-starter-jdbc}.
 *
 * <p>Регистрируются бины {@link ProcessEngine}, {@link RepositoryService},
 * {@link RuntimeService}, {@link TaskService}, {@link HistoryService} — доступны
 * для DI в {@code service/}, {@code listener/}, {@code controller/}. Параметры
 * движка задаются здесь (Java-конфиг), а не в {@code camunda.bpm.*}
 * (свойства Boot-стартера при standalone-ядре не читаются, design.md §4.2).
 *
 * <p>Автодеплой {@code bpmn/*.bpmn} здесь НЕ выполняется — его берёт
 * {@link EngineDeployer} (design.md §4.3).
 */
@Configuration
public class ProcessEngineConfig {

    /**
     * Spring-интеграция ядра Camunda: движок строится на переданных
     * {@link DataSource} и {@link PlatformTransactionManager}.
     *
     * @param dataSource                    стандартный бин {@code spring-boot-starter-jdbc} (H2)
     * @param transactionManager            стандартный {@link PlatformTransactionManager} (H2/DataSource)
     * @param applicationContext            контекст Spring-приложения — для резолва
     *                                      {@code delegateExpression} в Spring-бины (DEF-002)
     * @param globalNodeEventBpmnParseListener глобальный parse-listener (TASK-010,
     *                                      {@link GlobalActivityNodeEventPublishingBpmnParseListener},
     *                                      ADR-013): автопростановка node-level
     *                                      {@code start}/{@code end} слушателя на все
     *                                      task-семантические activity-узлы (DEC-010)
     * @return настроенная конфигурация движка (ещё НЕ {@code buildProcessEngine})
     */
    @Bean
    public SpringProcessEngineConfiguration springProcessEngineConfiguration(
            DataSource dataSource, PlatformTransactionManager transactionManager,
            ApplicationContext applicationContext,
            GlobalActivityNodeEventPublishingBpmnParseListener globalNodeEventBpmnParseListener) {
        SpringProcessEngineConfiguration cfg = new SpringProcessEngineConfiguration();
        cfg.setProcessEngineName("taskEngine");
        cfg.setDataSource(dataSource);
        cfg.setTransactionManager(transactionManager);
        cfg.setDatabaseSchemaUpdate(ProcessEngineConfiguration.DB_SCHEMA_UPDATE_TRUE);
        cfg.setHistory(ProcessEngineConfiguration.HISTORY_AUDIT);
        cfg.setJdbcMaxActiveConnections(10);
        // DEF-002 (round-02, blocker): standalone SpringProcessEngineConfiguration по умолчанию
        // использует JuelExpressionManager БЕЗ резолва имён Spring-бинов — поэтому
        // delegateExpression="${taskEventPublishingListener}" в sample-process.bpmn
        // не разрешался (ENGINE-16004: Cannot resolve identifier 'taskEventPublishingListener').
        // Подключаем SpringExpressionManager (camunda-engine-spring-6), резолвящий выражения
        // через ApplicationContext -> бин @Component("taskEventPublishingListener") находится.
        cfg.setExpressionManager(new SpringExpressionManager(applicationContext));
        // TASK-010 (DEC-010, ADR-013 §2): глобальная публикация node-level STARTED/COMPLETED
        // для всех task-семантических activity-узлов. Регистрируем parse-listener через
        // setCustomPreBPMNParseListeners — pre-путь официального примера Camunda
        // (добавление execution listener в parse* работает в pre). При standalone-ядре
        // свойство camunda.bpm.* (Boot-стартер) не читается (Q-DEV-03), поэтому регистрируем
        // в Java-конфиге. Бин создаётся как @Component и инжектится сюда до buildProcessEngine.
        cfg.setCustomPreBPMNParseListeners(
                java.util.List.of(globalNodeEventBpmnParseListener));
        // автодеплой bpmn здесь НЕ делаем — им занимается EngineDeployer (§4.3)
        return cfg;
    }

    /**
     * Строит движок из конфигурации.
     *
     * @param cfg {@link SpringProcessEngineConfiguration} из @Bean выше
     * @return построенный {@link ProcessEngine} (единственный в контексте, имя taskEngine)
     */
    @Bean
    public ProcessEngine processEngine(SpringProcessEngineConfiguration cfg) {
        return cfg.buildProcessEngine();
    }

    @Bean
    public RepositoryService repositoryService(ProcessEngine processEngine) {
        return processEngine.getRepositoryService();
    }

    @Bean
    public RuntimeService runtimeService(ProcessEngine processEngine) {
        return processEngine.getRuntimeService();
    }

    @Bean
    public TaskService taskService(ProcessEngine processEngine) {
        return processEngine.getTaskService();
    }

    @Bean
    public HistoryService historyService(ProcessEngine processEngine) {
        return processEngine.getHistoryService();
    }
}
