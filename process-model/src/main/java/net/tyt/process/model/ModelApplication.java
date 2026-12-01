package net.tyt.process.model;

import java.time.Clock;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * Точка входа Spring Boot-приложения process-model (TASK-002, DEC-006).
 *
 * <p>Бин {@link Clock} — системное время UTC (ADR-003), инжектируется в
 * сервисы конструктором (design.md §9); пакет {@code config} упразднён
 * (DEC-019).
 */
@SpringBootApplication
@EnableConfigurationProperties(TaskProperties.class)
public class ModelApplication {

    public static void main(String[] args) {
        SpringApplication.run(ModelApplication.class, args);
    }

    /** Источник системного времени (UTC, ADR-003) для сервисов (design.md §9). */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
