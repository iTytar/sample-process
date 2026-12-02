package net.tyt.process.engine;

import org.camunda.bpm.engine.ProcessEngine;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * Smoke-тест контекста (design.md §12.1, AC-02, NFR-03).
 *
 * <p>Поднимает полный Spring-контекст: движок Camunda инициализируется
 * (AC-02), {@link KafkaTemplate} создаётся лениво без подключения к брокеру
 * (NFR-03). Использует тестовый профиль {@code test} (in-memory H2, §11.2).
 */
@SpringBootTest
@ActiveProfiles("test")
class EngineApplicationTests {

    @Autowired
    private ProcessEngine processEngine;

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Test
    void contextLoads() {
        // движок стартовал — AC-02
        org.assertj.core.api.Assertions.assertThat(processEngine).isNotNull();
        org.assertj.core.api.Assertions.assertThat(processEngine.getName()).isEqualTo("taskEngine");
        // KafkaTemplate создан без обращения к брокеру — NFR-03
        org.assertj.core.api.Assertions.assertThat(kafkaTemplate).isNotNull();
    }
}
