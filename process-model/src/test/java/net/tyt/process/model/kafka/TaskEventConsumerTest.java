package net.tyt.process.model.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.UUID;

import net.tyt.process.model.dto.TaskState;
import net.tyt.process.model.exception.TaskNotFoundException;
import net.tyt.process.model.service.TaskEventService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.support.Acknowledgment;

import tools.jackson.databind.ObjectMapper;

/**
 * Unit-тесты {@link TaskEventConsumer} (TASK-008, ADR-004): парсинг structured-
 * CloudEvents, корреляция по {@code data.businessKey}, ручной ack, пропуск при
 * пустом businessKey / не-UUID / отсутствующей задаче, fail-fast при ошибке
 * парсинга. Реальный {@link ObjectMapper} (Jackson 3), mock {@link TaskEventService}.
 */
@ExtendWith(MockitoExtension.class)
class TaskEventConsumerTest {

    private static final Instant NOW = Instant.parse("2026-12-02T10:15:30.123Z");

    @Mock
    private TaskEventService taskEventService;

    @Mock
    private Acknowledgment ack;

    private ObjectMapper objectMapper;
    private TaskEventConsumer consumer;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        consumer = new TaskEventConsumer(objectMapper, taskEventService);
    }

    private String cloudEventJson(String businessKey, String id, String eventType) {
        String bk = (businessKey == null) ? "null" : "\"" + businessKey + "\"";
        String et = (eventType == null) ? "null" : "\"" + eventType + "\"";
        return "{"
                + "\"specversion\":\"1.0\","
                + "\"id\":\"" + id + "\","
                + "\"source\":\"process-engine\","
                + "\"type\":\"net.tyt.process.task.started\","
                + "\"subject\":\"pi1:sampleTask\","
                + "\"time\":\"" + NOW + "\","
                + "\"datacontenttype\":\"application/json\","
                + "\"data\":{"
                + "\"processInstanceId\":\"pi1\","
                + "\"taskId\":null,"
                + "\"taskDefinitionKey\":\"sampleTask\","
                + "\"eventType\":" + et + ","
                + "\"timestamp\":\"" + NOW + "\","
                + "\"businessKey\":" + bk
                + "}}";
    }

    @Test
    void appliesEventByBusinessKeyAndAcks() throws Exception {
        String businessKey = UUID.randomUUID().toString();
        String eventId = "evt-1";
        when(taskEventService.applyProcessEvent(
                UUID.fromString(businessKey), "STARTED", eventId))
                .thenReturn(new TaskState(UUID.randomUUID(), UUID.fromString(businessKey),
                        "STARTED", NOW, 2L));

        consumer.onEvent(cloudEventJson(businessKey, eventId, "STARTED"), ack);

        verify(ack).acknowledge();
        verify(taskEventService).applyProcessEvent(
                UUID.fromString(businessKey), "STARTED", eventId);
    }

    @Test
    void skipsAndAcksWhenBusinessKeyBlank() throws Exception {
        consumer.onEvent(cloudEventJson(null, "evt-1", "STARTED"), ack);

        verifyNoInteractions(taskEventService);
        verify(ack).acknowledge();
    }

    @Test
    void skipsAndAcksWhenBusinessKeyNotUuid() throws Exception {
        consumer.onEvent(cloudEventJson("not-a-uuid", "evt-1", "STARTED"), ack);

        verifyNoInteractions(taskEventService);
        verify(ack).acknowledge();
    }

    @Test
    void skipsAndAcksWhenEventTypeBlank() throws Exception {
        String businessKey = UUID.randomUUID().toString();
        consumer.onEvent(cloudEventJson(businessKey, "evt-1", null), ack);

        verifyNoInteractions(taskEventService);
        verify(ack).acknowledge();
    }

    @Test
    void skipsAndAcksWhenTaskNotFound() throws Exception {
        String businessKey = UUID.randomUUID().toString();
        String eventId = "evt-1";
        when(taskEventService.applyProcessEvent(
                UUID.fromString(businessKey), "STARTED", eventId))
                .thenThrow(new TaskNotFoundException(UUID.fromString(businessKey)));

        consumer.onEvent(cloudEventJson(businessKey, eventId, "STARTED"), ack);

        verify(ack).acknowledge();
    }

    @Test
    void parseErrorDoesNotAckAndPropagates() {
        String json = "{not-json";
        assertThatThrownBy(() -> consumer.onEvent(json, ack))
                .isInstanceOf(Exception.class);
        verify(ack, never()).acknowledge();
        verifyNoInteractions(taskEventService);
    }

    @Test
    void ackIsNotCalledWhenServiceThrowsRuntime() throws Exception {
        String businessKey = UUID.randomUUID().toString();
        String eventId = "evt-1";
        when(taskEventService.applyProcessEvent(
                UUID.fromString(businessKey), "STARTED", eventId))
                .thenThrow(new IllegalStateException("db down"));

        assertThatThrownBy(() -> consumer.onEvent(cloudEventJson(businessKey, eventId, "STARTED"), ack))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("db down");
        verify(ack, never()).acknowledge();
    }

    @Test
    void nonBlockingCheckThatJsonRoundTripsToCloudEvent() throws Exception {
        // десериализация structured-CloudEvents (включая data) — зеркало контракта движка
        ObjectMapper om = new ObjectMapper();
        net.tyt.process.model.event.CloudEvent ce = om.readValue(
                cloudEventJson(UUID.randomUUID().toString(), "evt-9", "STARTED"),
                net.tyt.process.model.event.CloudEvent.class);
        assertThat(ce.id()).isEqualTo("evt-9");
        assertThat(ce.data().businessKey()).isNotBlank();
        assertThat(ce.data().eventType()).isEqualTo("STARTED");
    }
}
