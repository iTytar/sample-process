package net.tyt.process.engine.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import javax.sql.DataSource;

import org.camunda.bpm.engine.spring.SpringProcessEngineConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Unit-тесты {@link ProcessEngineConfig} (design.md §3.7, ADR-013 §2, T-14).
 * Без Spring-контекста: мок-зависимости. Проверяет, что глобальный parse-listener
 * {@link GlobalActivityNodeEventPublishingBpmnParseListener} зарегистрирован в
 * {@code customPreBPMNParseListeners} и что {@code SpringExpressionManager} подключён
 * (DEF-002).
 */
class ProcessEngineConfigTest {

    @Test
    void springProcessEngineConfiguration_registersGlobalParseListener() {
        ProcessEngineConfig config = new ProcessEngineConfig();
        GlobalActivityNodeEventPublishingBpmnParseListener parseListener =
                mock(GlobalActivityNodeEventPublishingBpmnParseListener.class);

        SpringProcessEngineConfiguration cfg = config.springProcessEngineConfiguration(
                mock(DataSource.class),
                mock(PlatformTransactionManager.class),
                mock(ApplicationContext.class),
                parseListener);

        assertThat(cfg.getCustomPreBPMNParseListeners())
                .containsExactly(parseListener);
    }

    @Test
    void springProcessEngineConfiguration_keepsSpringExpressionManager() {
        // DEF-002: для резолва ${taskEventPublishingListener} нужен SpringExpressionManager —
        // регистрация customPreBPMNParseListeners этому не мешает.
        ProcessEngineConfig config = new ProcessEngineConfig();

        SpringProcessEngineConfiguration cfg = config.springProcessEngineConfiguration(
                mock(DataSource.class),
                mock(PlatformTransactionManager.class),
                mock(ApplicationContext.class),
                mock(GlobalActivityNodeEventPublishingBpmnParseListener.class));

        assertThat(cfg.getExpressionManager())
                .isInstanceOf(org.camunda.bpm.engine.spring.SpringExpressionManager.class);
    }
}
