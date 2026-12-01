package net.tyt.process.model;

import net.tyt.process.model.config.TaskProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/** Точка входа Spring Boot-приложения process-model (TASK-002, DEC-006). */
@SpringBootApplication
@EnableConfigurationProperties(TaskProperties.class)
public class ModelApplication {

    public static void main(String[] args) {
        SpringApplication.run(ModelApplication.class, args);
    }
}
