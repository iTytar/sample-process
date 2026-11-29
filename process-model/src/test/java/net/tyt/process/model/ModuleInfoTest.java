package net.tyt.process.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Unit-тест скелета модуля process-model (design.md §19.1). */
class ModuleInfoTest {

    @Test
    void nameIsProcessModel() {
        assertThat(ModuleInfo.NAME).isEqualTo("process-model");
    }
}
