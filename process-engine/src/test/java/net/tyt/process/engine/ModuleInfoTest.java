package net.tyt.process.engine;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Unit-тест скелета модуля process-engine (design.md §19.1). */
class ModuleInfoTest {

    @Test
    void nameIsProcessEngine() {
        assertThat(ModuleInfo.NAME).isEqualTo("process-engine");
    }
}
