package net.tyt.process.engine;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * Точка входа Spring Boot-приложения process-engine (TASK-003, DEC-002).
 *
 * <p>Встраивает движок Camunda 7 (ADR-001, DEC-003/DEC-010/DEC-017) как
 * **standalone-ядро** ({@code camunda-engine} + {@code camunda-engine-spring-6}):
 * движок конфигурируется вручную в {@code config/ProcessEngineConfig}
 * ({@code SpringProcessEngineConfiguration}), а {@code bpmn} деплоится явно
 * {@code config/EngineDeployer}. Boot-стартер Camunda и его автоконфигурация
 * не используются (design.md §4.1).
 *
 * <p>{@link EngineProperties} — {@code @ConfigurationProperties("process-engine")}
 * для {@code process-engine.kafka.*} (топик/источник/тип-префикс CloudEvents).
 */
@SpringBootApplication
@EnableConfigurationProperties(EngineProperties.class)
public class EngineApplication {

    public static void main(String[] args) {
        SpringApplication.run(EngineApplication.class, args);
    }
}
