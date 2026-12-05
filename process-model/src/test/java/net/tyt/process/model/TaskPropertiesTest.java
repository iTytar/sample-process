package net.tyt.process.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * Unit-тесты {@link TaskProperties}: значения по умолчанию (ADR-007, ревизия 2).
 */
class TaskPropertiesTest {

    @Test
    void defaultInitialStateIsCreated() {
        assertThat(new TaskProperties().getTask().getInitialState()).isEqualTo("СОЗДАНА");
    }

    @Test
    void defaultEventStateMappingIsEmpty() {
        assertThat(new TaskProperties().getTask().getEventStateMapping()).isEmpty();
    }

    @Test
    void defaultUndefinedStateIsNotDefined() {
        // ADR-007 (ревизия 2, AC-09): переходное состояние «НЕ ОПРЕДЕЛЕНО» по умолчанию
        assertThat(new TaskProperties().getTask().getUndefinedState()).isEqualTo("НЕ ОПРЕДЕЛЕНО");
    }

    @Test
    void undefinedStateIsConfigurable() {
        TaskProperties properties = new TaskProperties();
        properties.getTask().setUndefinedState("ОЖИДАНИЕ");
        assertThat(properties.getTask().getUndefinedState()).isEqualTo("ОЖИДАНИЕ");
    }
}
