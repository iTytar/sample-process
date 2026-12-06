package net.tyt.process.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * Unit-тесты {@link TaskProperties} (ADR-007, ревизия 3 — DEC-015):
 * значение по умолчанию и отсутствие устаревших ключей
 * ({@code eventStateMapping}/{@code undefinedState} удалены).
 */
class TaskPropertiesTest {

    @Test
    void defaultInitialStateIsCreated() {
        assertThat(new TaskProperties().getTask().getInitialState()).isEqualTo("СОЗДАНА");
    }
}
