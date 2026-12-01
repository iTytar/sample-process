package net.tyt.process.model.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Источник системного времени (UTC, ADR-003) для сервисов
 * (инжектируется в конструктор, design.md §9).
 */
@Configuration
public class ClockConfiguration {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
