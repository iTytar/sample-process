package net.tyt.process.model;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Свойства сервиса process-model (design.md §10.3; пакет — корневой, DEC-019).
 *
 * <p>Пример: {@code process-model.task.initial-state} (переопределяется
 * переменной окружения {@code PROCESS_MODEL_TASK_INITIAL_STATE}).
 */
@ConfigurationProperties(prefix = "process-model")
public class TaskProperties {

    private final Task task = new Task();

    public Task getTask() {
        return task;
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
}
