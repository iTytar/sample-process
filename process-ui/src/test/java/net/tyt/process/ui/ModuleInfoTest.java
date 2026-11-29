package net.tyt.process.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URL;

import org.junit.jupiter.api.Test;

/** Unit-тест скелета модуля process-ui (design.md §19.1). */
class ModuleInfoTest {

    @Test
    void nameIsProcessUi() {
        assertThat(ModuleInfo.NAME).isEqualTo("process-ui");
    }

    @Test
    void staticIndexHtmlIsOnClasspath() {
        URL resource = getClass().getClassLoader().getResource("static/index.html");
        assertThat(resource)
                .as("process-ui должен нести static/index.html (ADR-004)")
                .isNotNull();
    }
}
