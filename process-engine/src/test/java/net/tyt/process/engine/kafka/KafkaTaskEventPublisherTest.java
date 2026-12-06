package net.tyt.process.engine.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.UUID;

import net.tyt.process.engine.EngineProperties;
import net.tyt.process.engine.event.CloudEvent;
import net.tyt.process.engine.event.TaskEvent;
import net.tyt.process.engine.event.TaskEventPayload;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Unit-тесты {@link KafkaTaskEventPublisher} (design.md §12.1, FR-03, AC-05 часть).
 * Без Spring-контекста и без Kafka-брокера: mock {@link KafkaTemplate},
 * реальный {@link ObjectMapper} (Jackson 3) для сериализации/разбора JSON.
 */
@ExtendWith(MockitoExtension.class)
class KafkaTaskEventPublisherTest {

    private static final String PI_ID = "01a2b3c4-d5e6-4f78-9a1b-cdef01234567";
    private static final String TASK_KEY = "sampleTask";
    private static final String TASK_ID = "5c8e9f0a-b1c2-4d3e-a5f6-718293445566";
    private static final Instant NOW = Instant.parse("2026-12-02T10:15:30.123Z");
    private static final String TASK_STATUS = "На согласовании";

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    private ObjectMapper objectMapper;
    private EngineProperties props;
    private KafkaTaskEventPublisher publisher;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        props = new EngineProperties();
        publisher = new KafkaTaskEventPublisher(kafkaTemplate, objectMapper, props);
    }

    @Test
    void publishSendsCloudEventsJsonToTopicWithProcessInstanceKey() throws Exception {
        TaskEventPayload payload = new TaskEventPayload(PI_ID, TASK_KEY, TASK_KEY,
                TaskEvent.STARTED, NOW, TASK_ID, TASK_STATUS);

        publisher.publish(TaskEvent.STARTED, payload);

        ArgumentCaptor<String> topic = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
        verify(kafkaTemplate).send(topic.capture(), key.capture(), json.capture());

        assertThat(topic.getValue()).isEqualTo("task-events"); // process-engine.kafka.topic
        assertThat(key.getValue()).isEqualTo(PI_ID);            // ключ = processInstanceId (ADR-003)

        CloudEvent parsed = objectMapper.readValue(json.getValue(), CloudEvent.class);
        assertThat(parsed.specversion()).isEqualTo("1.0");
        assertThat(parsed.source()).isEqualTo("process-engine");
        assertThat(parsed.type()).isEqualTo("net.tyt.process.task.started");
        assertThat(parsed.subject()).isEqualTo(PI_ID + ":" + TASK_KEY);
        assertThat(parsed.datacontenttype()).isEqualTo("application/json");
        assertThat(UUID.fromString(parsed.id())).isNotNull();
        assertThat(parsed.time()).isEqualTo(NOW);
        assertThat(parsed.data().processInstanceId()).isEqualTo(PI_ID);
        assertThat(parsed.data().taskDefinitionKey()).isEqualTo(TASK_KEY);
        assertThat(parsed.data().eventType()).isEqualTo(TaskEvent.STARTED);
        // ADR-009 (ревизия 3): taskStatus сериализуется в data и десериализуется обратно
        assertThat(parsed.data().taskStatus()).isEqualTo(TASK_STATUS);
    }

    @Test
    void publishCompletedSendsCorrectType() throws Exception {
        TaskEventPayload payload = new TaskEventPayload(PI_ID, null, TASK_KEY,
                TaskEvent.COMPLETED, NOW, TASK_ID, TASK_STATUS);

        publisher.publish(TaskEvent.COMPLETED, payload);

        ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
        verify(kafkaTemplate).send(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(String.class), json.capture());
        CloudEvent parsed = objectMapper.readValue(json.getValue(), CloudEvent.class);
        assertThat(parsed.type()).isEqualTo("net.tyt.process.task.completed");
        assertThat(parsed.data().eventType()).isEqualTo(TaskEvent.COMPLETED);
        assertThat(parsed.data().taskId()).isNull(); // node-уровень: taskId = null (DEC-018)
    }

    @Test
    void publishTaskCreatedSendsTaskCreatedTypeWithNonNullTaskId() throws Exception {
        TaskEventPayload payload = new TaskEventPayload(PI_ID, TASK_ID, TASK_KEY,
                TaskEvent.TASK_CREATED, NOW, TASK_ID, TASK_STATUS);

        publisher.publish(TaskEvent.TASK_CREATED, payload);

        ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
        verify(kafkaTemplate).send(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(String.class), json.capture());
        CloudEvent parsed = objectMapper.readValue(json.getValue(), CloudEvent.class);
        assertThat(parsed.type()).isEqualTo("net.tyt.process.task.task-created");
        assertThat(parsed.data().eventType()).isEqualTo(TaskEvent.TASK_CREATED);
        assertThat(parsed.data().taskId()).isEqualTo(TASK_ID); // task-уровень: не-null
    }

    @Test
    void publishTaskCompletedSendsTaskCompletedTypeWithNonNullTaskId() throws Exception {
        TaskEventPayload payload = new TaskEventPayload(PI_ID, TASK_ID, TASK_KEY,
                TaskEvent.TASK_COMPLETED, NOW, TASK_ID, TASK_STATUS);

        publisher.publish(TaskEvent.TASK_COMPLETED, payload);

        ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
        verify(kafkaTemplate).send(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(String.class), json.capture());
        CloudEvent parsed = objectMapper.readValue(json.getValue(), CloudEvent.class);
        assertThat(parsed.type()).isEqualTo("net.tyt.process.task.task-completed");
        assertThat(parsed.data().eventType()).isEqualTo(TaskEvent.TASK_COMPLETED);
        assertThat(parsed.data().taskId()).isEqualTo(TASK_ID); // task-уровень: не-null
    }

    @Test
    void serializationFailureThrowsIllegalState() throws Exception {
        // заглушка: writeValueAsString бросает JacksonException
        ObjectMapper evil = mock(ObjectMapper.class);
        when(evil.writeValueAsString(org.mockito.ArgumentMatchers.any()))
                .thenThrow(mock(JacksonException.class));
        KafkaTaskEventPublisher broken = new KafkaTaskEventPublisher(
                kafkaTemplate, evil, props);

        TaskEventPayload payload = new TaskEventPayload(PI_ID, TASK_KEY, TASK_KEY,
                TaskEvent.STARTED, NOW, TASK_ID, TASK_STATUS);

        assertThatThrownBy(() -> broken.publish(TaskEvent.STARTED, payload))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Не удалось сериализовать CloudEvent");
    }
}
