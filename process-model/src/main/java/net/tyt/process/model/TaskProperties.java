package net.tyt.process.model;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Свойства сервиса process-model (design.md §10.3; пакет — корневой, DEC-019).
 *
 * <p>Примеры: {@code process-model.task.initial-state} (переопределяется
 * переменной окружения {@code PROCESS_MODEL_TASK_INITIAL_STATE}),
 * {@code process-model.task.event-state-mapping} (ADR-005, TASK-008),
 * {@code process-model.task.undefined-state} (ADR-007, ревизия 2),
 * {@code process-model.kafka.topic} (ADR-004, TASK-008).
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

        /**
         * Маппинг «событие движка → состояние задачи» (ADR-005, TASK-008).
         * Ключ — {@code data.eventType}; значение — текст состояния. По умолчанию
         * (пустая мапа) состояние = само имя {@code eventType} (DEC-001).
         */
        private Map<String, String> eventStateMapping = new LinkedHashMap<>();

        /**
         * Переходное состояние «НЕ ОПРЕДЕЛЕНО» (ADR-007, ревизия 2, DEC-010,
         * AC-09): записывается после нажатия «Старт» (синхронно,
         * {@code associateProcess}) и между событием окончания текущего шага
         * ({@code COMPLETED}/{@code TASK_COMPLETED}) и началом следующего.
         * Приложение хранит состояния как открытые строки (DEC-005) — переходное
         * состояние не является отдельным enum, это значение {@code state}.
         */
        private String undefinedState = "НЕ ОПРЕДЕЛЕНО";

        public String getInitialState() {
            return initialState;
        }

        public void setInitialState(String initialState) {
            this.initialState = initialState;
        }

        public Map<String, String> getEventStateMapping() {
            return eventStateMapping;
        }

        public void setEventStateMapping(Map<String, String> eventStateMapping) {
            this.eventStateMapping = (eventStateMapping == null)
                    ? new LinkedHashMap<>()
                    : eventStateMapping;
        }

        public String getUndefinedState() {
            return undefinedState;
        }

        public void setUndefinedState(String undefinedState) {
            this.undefinedState = undefinedState;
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
