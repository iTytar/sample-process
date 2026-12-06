package net.tyt.process.model;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Свойства сервиса process-model (design.md §10.3; пакет — корневой, DEC-019).
 *
 * <p>Примеры: {@code process-model.task.initial-state} (переопределяется
 * переменной окружения {@code PROCESS_MODEL_TASK_INITIAL_STATE}),
 * {@code process-model.kafka.topic} (ADR-004, TASK-008).
 *
 * <p><b>Ревизия 3 (DEC-015, ADR-009):</b> устаревшие ключи
 * {@code process-model.task.event-state-mapping} (ADR-005, суперседирован)
 * и {@code process-model.task.undefined-state} (ADR-007, значение «НЕ ОПРЕДЕЛЕНО»
 * снято) <b>удалены</b>. Источник состояния задачи — {@code data.taskStatus}
 * (DEC-012), fallback {@code "! " + taskDefinitionKey}, {@code PROCESS_COMPLETED}
 * с пустыми значениями → «ЗАВЕРШЕНО» (DEC-014).
 */
@ConfigurationProperties(prefix = "process-model")
public class TaskProperties {

    private final Task task = new Task();
    private final Kafka kafka = new Kafka();

    public Task getTask() {
        return task;
    }

    public Kafka getKafka() {
        return kafka;
    }

    /** Подгруппа {@code process-model.task}. */
    public static class Task {

        /**
         * Начальное состояние задачи, записываемое в историю при создании
         * (DEC-005). Дефолт по дизайну — «СОЗДАНА».
         */
        private String initialState = "СОЗДАНА";

        public String getInitialState() {
            return initialState;
        }

        public void setInitialState(String initialState) {
            this.initialState = initialState;
        }
    }

    /** Подгруппа {@code process-model.kafka} (ADR-004, TASK-008). */
    public static class Kafka {

        /** Топик, на который подписан потребитель событий движка (DEC-005). */
        private String topic = "task-events";

        public String getTopic() {
            return topic;
        }

        public void setTopic(String topic) {
            this.topic = topic;
        }
    }
}
