package net.tyt.process.engine;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Свойства модуля process-engine (design.md §11.1, NFR-06).
 *
 * <p>Содержит только подгруппу {@code process-engine.kafka.*} (топик, источник,
 * тип-префикс CloudEvents). Параметры движка Camunda ({@code process-engine-name},
 * {@code database-schema-update}, {@code history}, {@code jdbc-max-active-connections})
 * вынесены в собственные свойства Boot-стартера {@code camunda.bpm.*} (design.md §4.2)
 * и в этот {@code @ConfigurationProperties} не входят. Значения по умолчанию — в коде;
 * {@code @Value} не используется (NFR-06).
 */
@ConfigurationProperties(prefix = "process-engine")
public class EngineProperties {

    private final Kafka kafka = new Kafka();

    public Kafka getKafka() {
        return kafka;
    }

    /** Подгруппа {@code process-engine.kafka} (ADR-003, DEC-005/008/009/014). */
    public static class Kafka {

        /** Топик публикации CloudEvents-событий (DEC-005). */
        private String topic = "task-events";

        /**
         * Входной топик «закончить шаг» (TASK-012, ADR-003 рев. 2, DEC-002):
         * потребитель {@code StepCompletionConsumer}.
         */
        private String inputTopic = "step-completions";

        /** Источник события {@code source} (CloudEvents, DEC-009). */
        private String source = "process-engine";

        /**
         * Префикс события {@code type}: итоговый {@code type = typePrefix + "." + typeSuffix()}
         * ({@code net.tyt.process.task.started} / {@code net.tyt.process.task.completed},
         * DEC-014 — приведение к groupId проекта {@code net.tyt.process}).
         */
        private String typePrefix = "net.tyt.process.task";

        public String getTopic() {
            return topic;
        }

        public void setTopic(String topic) {
            this.topic = topic;
        }

        public String getInputTopic() {
            return inputTopic;
        }

        public void setInputTopic(String inputTopic) {
            this.inputTopic = inputTopic;
        }

        public String getSource() {
            return source;
        }

        public void setSource(String source) {
            this.source = source;
        }

        public String getTypePrefix() {
            return typePrefix;
        }

        public void setTypePrefix(String typePrefix) {
            this.typePrefix = typePrefix;
        }
    }
}
