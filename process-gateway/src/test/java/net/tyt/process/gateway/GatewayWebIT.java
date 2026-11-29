package net.tyt.process.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.reactive.server.WebTestClient;

/**
 * Интеграционный тест скелета gateway (design.md §13, §19.2; ADR-004, ADR-006).
 *
 * <p>Процесс-gateway — реактивный стек (WebFlux/Netty), MockMvc для него
 * недоступен, поэтому HTTP-контракт проверяется через {@link WebTestClient}
 * на случайном порту. Контракт (design.md §13):
 * <ul>
 *   <li>{@code GET /} → 200, {@code text/html} — index.html из process-ui
 *       (статическая classpath-отдача, ADR-004), тело содержит строку
 *       {@code process-ui};</li>
 *   <li>{@code GET /actuator/health} → 200, JSON {@code {"status":"UP"}}.</li>
 * </ul>
 * Других эндпоинтов в скелете нет.
 *
 * <p>Механизм: {@code @SpringBootTest(webEnvironment = RANDOM_PORT)} +
 * WebTestClient, привязанный к случайному порту вручную. В Spring Boot 4.2.0
 * аннотация {@code @AutoConfigureWebTestClient} (пакет
 * {@code org.springframework.boot.test.autoconfigure.web.reactive}) удалена
 * (проверено по spring-boot-test-autoconfigure-4.2.0.jar); design.md §19.2
 * разрешает эквивалентный механизм при сохранении контракта §13 — им и
 * является ручная привязка к {@code @LocalServerPort}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewayWebIT {

    @LocalServerPort
    private int port;

    private WebTestClient webTestClient;

    @BeforeEach
    void setUp() {
        webTestClient = WebTestClient.bindToServer()
                .baseUrl("http://localhost:" + port)
                .build();
    }

    @Test
    @DisplayName("GET / → 200, text/html, тело содержит «process-ui» (ADR-004)")
    void rootServesUiIndex() {
        webTestClient
                .get()
                .uri("/")
                .exchange()
                .expectStatus().isOk()
                .expectHeader()
                .value(HttpHeaders.CONTENT_TYPE,
                        contentType -> assertThat(contentType).startsWith("text/html"))
                .expectBody(String.class)
                .value(body -> assertThat(body).contains("process-ui"));
    }

    @Test
    @DisplayName("GET /actuator/health → 200, JSON status UP")
    void actuatorHealthIsUp() {
        webTestClient
                .get()
                .uri("/actuator/health")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.status")
                .isEqualTo("UP");
    }
}
