package net.tyt.process.model;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Свойства сервиса process-model (design.md §10.3; пакет — корневой, DEC-019).
 *
 * <p>Примеры: {@code process-model.task.initial-state} (переопределяется
 * переменной окружения {@code PROCESS_MODEL_TASK_INITIAL_STATE}),
 * {@code process-model.kafka.topic} (ADR-004, TASK-008),
 * {@code process-model.engine.*} (ADR-001, TASK-013).
 *
 * <p><b>Ревизия 3 (DEC-015, ADR-009):</b> устаревшие ключи
 * {@code process-model.task.event-state-mapping} (ADR-005, суперседирован)
 * и {@code process-model.task.undefined-state} (ADR-007, значение «НЕ ОПРЕДЕЛЕНО»
 * снято) <b>удалены</b>. Источник состояния задачи — {@code data.taskName}
 * (имя BPMN-шага, DEC-004/006/015), fallback {@code "! " + taskDefinitionKey},
 * {@code PROCESS_COMPLETED} → «ЗАВЕРШЕНО». Поле {@code data.taskStatus} удалено
 * (ADR-014) и как источник состояния не используется.
 *
 * <p><b>TASK-013 (ADR-001/ADR-006):</b> добавлена подгруппа
 * {@code process-model.engine.*} (REST-канал модель → движок) и системные
 * id состояний (константы, не конфигурируются, ADR-006 §1).
 */
@ConfigurationProperties(prefix = "process-model")
public class TaskProperties {

    /** Системный id начального состояния задачи (ADR-006 §1). */
    public static final String STATE_ID_INITIAL = "initial";
    /** Системный id состояния «между шагами» (ADR-006 §1). */
    public static final String STATE_ID_UNDEFINED = "undefined";
    /** Системный id состояния «процесс завершён» (ADR-006 §1). */
    public static final String STATE_ID_COMPLETED = "completed";
    /** Системный id fallback-состояний (ADR-006 §1). */
    public static final String STATE_ID_UNKNOWN = "unknown";

    private final Task task = new Task();
    private final Kafka kafka = new Kafka();
    private final Engine engine = new Engine();

    public Task getTask() {
        return task;
    }

    public Kafka getKafka() {
        return kafka;
    }

    public Engine getEngine() {
        return engine;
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

    /**
     * Подгруппа {@code process-model.engine} — REST-канал «модель → движок»
     * (ADR-001, TASK-013): адрес {@code POST /api/v1/processes/{pi}/steps/complete}
     * (контракт TASK-012). Env — {@code PROCESS_MODEL_ENGINE_BASE_URL}.
     */
    public static class Engine {

        /** Базовый адрес process-engine (дефолт — локальная разработка). */
        private String baseUrl = "http://localhost:8082";

        /** Таймаут установки соединения (ADR-001, риск R9). */
        private Duration connectTimeout = Duration.ofSeconds(5);

        /** Таймаут чтения ответа (ADR-001, риск R9). */
        private Duration readTimeout = Duration.ofSeconds(10);

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public Duration getConnectTimeout() {
            return connectTimeout;
        }

        public void setConnectTimeout(Duration connectTimeout) {
            this.connectTimeout = connectTimeout;
        }

        public Duration getReadTimeout() {
            return readTimeout;
        }

        public void setReadTimeout(Duration readTimeout) {
            this.readTimeout = readTimeout;
        }
    }
}
