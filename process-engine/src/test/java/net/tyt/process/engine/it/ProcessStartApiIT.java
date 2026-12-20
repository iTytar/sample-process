package net.tyt.process.engine.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Интеграционный тест REST-контракта запуска процесса (design.md §7, §12.2,
 * ADR-005, DEC-011, AC-06).
 *
 * <p>Проверяются: {@code POST /api/v1/processes/{processKey}/start} → 202 +
 * {@code StartProcessResponse}; пустой/blank {@code processKey} → 400;
 * несуществующий процесс → 404.
 *
 * <p>Клиент — JDK {@link HttpClient} (в Boot 4.x {@code TestRestTemplate} удалён
 * из тест-класса; {@code @LocalServerPort} из {@code spring-boot-test}).
 *
 * <p>НЕ используется {@code @EmbeddedKafka}: контракт AC-06 не зависит от брокера,
 * а встроенный брокер в текущем состоянии модуля не стартует (Kafka-контур —
 * см. DEF-001 в defects.md, зона pom). Публикация события при запуске выполняется
 * ленивым {@code KafkaTemplate} «в фоне» (как в smoke-тесте AC-02/NFR-03).
 *
 * <p><b>Изоляция (DEF-001 / DEC-007, TASK-011 round-02):</b> события этого
 * (не-embedded) Spring-контекста публикуются в отдельный топик
 * {@code task-events-non-assert} (override {@code process-engine.kafka.topic}
 * через {@code @TestPropertySource}) — в общий embedded-топик {@code task-events}
 * они не попадают, поэтому равные {@code processInstanceId} этого и
 * embedded-контекстов (независимые H2-счётчики) не смешиваются в выборке
 * event-count-тестов TASK-010/TASK-008.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "process-engine.kafka.topic=task-events-non-assert")
@ActiveProfiles("test")
class ProcessStartApiIT {

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    private HttpClient httpClient;

    @BeforeEach
    void setUp() {
        httpClient = HttpClient.newHttpClient();
    }

    @Test
    void startSampleProcessReturns202WithProcessInstanceId() throws Exception {
        HttpResponse<String> response = post("/api/v1/processes/sampleProcess/start");
        assertThat(response.statusCode()).isEqualTo(HttpStatus.ACCEPTED.value());
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.get("processInstanceId").asText()).isNotBlank();
    }

    @Test
    void blankProcessKeyReturns400() throws Exception {
        // processKey = пробел (URL-encoded %20) → валидируется в сервисе как blank → 400
        HttpResponse<String> response = post("/api/v1/processes/%20/start");
        assertThat(response.statusCode()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.get("status").asInt()).isEqualTo(400);
        assertThat(body.get("message").asText()).contains("processKey не может быть пустым");
    }

    @Test
    void nonexistentProcessReturns404() throws Exception {
        HttpResponse<String> response = post("/api/v1/processes/nonexistent/start");
        assertThat(response.statusCode()).isEqualTo(HttpStatus.NOT_FOUND.value());
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.get("status").asInt()).isEqualTo(404);
        assertThat(body.get("error").asText()).isEqualTo("Not Found");
        assertThat(body.get("message").asText()).isEqualTo("Процесс не найден: nonexistent");
    }

    private HttpResponse<String> post(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("http://localhost:" + port + path))
                .POST(HttpRequest.BodyPublishers.noBody())
                .header("Accept", "application/json")
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
