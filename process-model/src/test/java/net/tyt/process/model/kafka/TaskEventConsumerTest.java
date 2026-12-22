package net.tyt.process.model.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import net.tyt.process.model.jpa.TaskEntity;
import net.tyt.process.model.domain.Urgency;
import net.tyt.process.model.domain.TaskState;
import net.tyt.process.model.exception.TaskNotFoundException;
import net.tyt.process.model.repository.TaskRepository;
import net.tyt.process.model.service.TaskEventService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.support.Acknowledgment;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import tools.jackson.databind.ObjectMapper;

/**
 * Unit-тесты {@link TaskEventConsumer} (TASK-008, ADR-004/007): парсинг
 * structured-CloudEvents, корреляция по {@code data.businessKey}, резервная
 * ветка по {@code data.processInstanceId} (ADR-007, ревизия 2), ручной ack,
 * пропуск при неразрешившейся задаче / не-UUID / отсутствующей задаче,
 * fail-fast при ошибке парсинга. Реальный {@link ObjectMapper} (Jackson 3),
 * mock {@link TaskEventService}/{@link TaskRepository}.
 * Дополнительно — DEBUG-лог приёма и корреляции (ADR-008 §9.1).
 */
@ExtendWith(MockitoExtension.class)
class TaskEventConsumerTest {

    private static final Instant NOW = Instant.parse("2026-12-02T10:15:30.123Z");
    private static final String TASK_KEY = "sampleTask";

    @Mock
    private TaskEventService taskEventService;

    @Mock
    private TaskRepository taskRepository;

    @Mock
    private Acknowledgment ack;

    private ObjectMapper objectMapper;
    private TaskEventConsumer consumer;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        consumer = new TaskEventConsumer(objectMapper, taskEventService, taskRepository);
    }

    @AfterEach
    void resetLogging() {
        ((Logger) LoggerFactory.getLogger(TaskEventConsumer.class)).setLevel(Level.INFO);
    }

    private String cloudEventJson(String businessKey, String id, String eventType,
                                  String processInstanceId) {
        return cloudEventJson(businessKey, id, eventType, processInstanceId, null);
    }

    private String cloudEventJson(String businessKey, String id, String eventType,
                                  String processInstanceId, String taskName) {
        String bk = (businessKey == null) ? "null" : "\"" + businessKey + "\"";
        String et = (eventType == null) ? "null" : "\"" + eventType + "\"";
        String pi = (processInstanceId == null) ? "null" : "\"" + processInstanceId + "\"";
        String tn = (taskName == null) ? "null" : "\"" + taskName + "\"";
        return "{"
                + "\"specversion\":\"1.0\","
                + "\"id\":\"" + id + "\","
                + "\"source\":\"process-engine\","
                + "\"type\":\"net.tyt.process.task.started\","
                + "\"subject\":\"pi1:sampleTask\","
                + "\"time\":\"" + NOW + "\","
                + "\"datacontenttype\":\"application/json\","
                + "\"data\":{"
                + "\"processInstanceId\":" + pi + ","
                + "\"taskId\":null,"
                + "\"taskDefinitionKey\":\"" + TASK_KEY + "\","
                + "\"eventType\":" + et + ","
                + "\"timestamp\":\"" + NOW + "\","
                + "\"businessKey\":" + bk + ","
                + "\"taskName\":" + tn
                + "}}";
    }

    private ConsumerRecord<String, String> record(String json, String topic, int partition,
                                                  long offset) {
        return new ConsumerRecord<>(topic, partition, offset, null, json);
    }

    private static net.tyt.process.model.jpa.TaskEntity task(UUID id) {
        return net.tyt.process.model.jpa.TaskEntity.fromDomain(
                new net.tyt.process.model.domain.Task(id, "Задача", Urgency.LOW, null, NOW,
                        false, null, null));
    }

    @Test
    void appliesEventByBusinessKeyAndAcks() throws Exception {
        String businessKey = UUID.randomUUID().toString();
        String eventId = "evt-1";
        when(taskRepository.existsById(UUID.fromString(businessKey))).thenReturn(true);
        when(taskEventService.applyProcessEvent(
                UUID.fromString(businessKey), "STARTED", eventId, "pi1", TASK_KEY, null))
                .thenReturn(new TaskState(UUID.randomUUID(), UUID.fromString(businessKey),
                        new net.tyt.process.model.domain.ProcessStep(null, "STARTED"), NOW, 2L));

        consumer.onEvent(record(cloudEventJson(businessKey, eventId, "STARTED", "pi1"),
                "task-events", 2, 10L), ack);

        verify(ack).acknowledge();
        verify(taskEventService).applyProcessEvent(
                UUID.fromString(businessKey), "STARTED", eventId, "pi1", TASK_KEY, null);
    }

    @Test
    void forwardsTaskNameFromEventToService() throws Exception {
        // TASK-010 (T-05): taskName из события пробрасывается в applyProcessEvent
        String businessKey = UUID.randomUUID().toString();
        String eventId = "evt-taskname";
        String taskName = "Sample auto task (demo)";
        when(taskRepository.existsById(UUID.fromString(businessKey))).thenReturn(true);
        when(taskEventService.applyProcessEvent(
                UUID.fromString(businessKey), "STARTED", eventId, "pi1",
                TASK_KEY, taskName))
                .thenReturn(new TaskState(UUID.randomUUID(), UUID.fromString(businessKey),
                        new net.tyt.process.model.domain.ProcessStep(null, "STARTED"), NOW, 2L));

        consumer.onEvent(record(cloudEventJson(businessKey, eventId, "STARTED", "pi1", taskName),
                "task-events", 0, 11L), ack);

        verify(taskEventService).applyProcessEvent(
                UUID.fromString(businessKey), "STARTED", eventId, "pi1",
                TASK_KEY, taskName);
        verify(ack).acknowledge();
    }

    @Test
    void oldEventWithoutTaskNamePassesNullToService() throws Exception {
        // TASK-010 (T-05): старое событие без taskName → null (обратная совместимость, NFR-03)
        String businessKey = UUID.randomUUID().toString();
        String eventId = "evt-ontaskname";
        when(taskRepository.existsById(UUID.fromString(businessKey))).thenReturn(true);
        when(taskEventService.applyProcessEvent(
                UUID.fromString(businessKey), "STARTED", eventId, "pi1",
                TASK_KEY, null))
                .thenReturn(new TaskState(UUID.randomUUID(), UUID.fromString(businessKey),
                        new net.tyt.process.model.domain.ProcessStep(null, "STARTED"), NOW, 2L));

        consumer.onEvent(record(cloudEventJson(businessKey, eventId, "STARTED", "pi1"),
                "task-events", 0, 12L), ack);

        verify(taskEventService).applyProcessEvent(
                UUID.fromString(businessKey), "STARTED", eventId, "pi1",
                TASK_KEY, null);
        verify(ack).acknowledge();
    }

    @Test
    void fallsBackToProcessInstanceIdWhenBusinessKeyBlank() throws Exception {
        String businessKey = UUID.randomUUID().toString();
        String eventId = "evt-2";
        TaskEntity real = task(UUID.fromString(businessKey));
        // businessKey отсутствует → резервная ветка по processInstanceId (ADR-007)
        when(taskRepository.findByProcessInstanceId("pi-99"))
                .thenReturn(Optional.of(real));
        when(taskEventService.applyProcessEvent(
                UUID.fromString(businessKey), "STARTED", eventId, "pi-99", TASK_KEY, null))
                .thenReturn(new TaskState(UUID.randomUUID(), UUID.fromString(businessKey),
                        new net.tyt.process.model.domain.ProcessStep(null, "STARTED"), NOW, 2L));

        // в событии businessKey = null, но processInstanceId = pi-99
        consumer.onEvent(record(cloudEventJson(null, eventId, "STARTED", "pi-99"),
                "task-events", 0, 1L), ack);

        verify(taskEventService).applyProcessEvent(
                UUID.fromString(businessKey), "STARTED", eventId, "pi-99", TASK_KEY, null);
        verify(ack).acknowledge();
    }

    @Test
    void fallsBackToProcessInstanceIdWhenBusinessKeyNotUuid() throws Exception {
        UUID taskId = UUID.randomUUID();
        String eventId = "evt-3";
        TaskEntity real = task(taskId);
        // businessKey не-UUID → резервная ветка по processInstanceId (ADR-007)
        when(taskRepository.findByProcessInstanceId("pi-7")).thenReturn(Optional.of(real));
        when(taskEventService.applyProcessEvent(taskId, "TASK_CREATED", eventId, "pi-7", TASK_KEY, null))
                .thenReturn(new TaskState(UUID.randomUUID(), taskId, new net.tyt.process.model.domain.ProcessStep(null, "TASK_CREATED"), NOW, 3L));

        consumer.onEvent(record(cloudEventJson("not-a-uuid", eventId, "TASK_CREATED", "pi-7"),
                "task-events", 0, 2L), ack);

        verify(taskEventService).applyProcessEvent(taskId, "TASK_CREATED", eventId, "pi-7", TASK_KEY, null);
        verify(ack).acknowledge();
    }

    @Test
    void skipsAndAcksWhenTaskNotResolvedByEitherBranch() throws Exception {
        String businessKey = UUID.randomUUID().toString();
        String eventId = "evt-4";
        // businessKey валиден, но задача не найдена; processInstanceId тоже не совпал
        when(taskRepository.existsById(UUID.fromString(businessKey))).thenReturn(false);
        when(taskRepository.findByProcessInstanceId("pi-nope")).thenReturn(Optional.empty());

        consumer.onEvent(record(cloudEventJson(businessKey, eventId, "STARTED", "pi-nope"),
                "task-events", 0, 3L), ack);

        verifyNoInteractions(taskEventService);
        verify(ack).acknowledge();
    }

    @Test
    void skipsAndAcksWhenEventTypeBlank() throws Exception {
        String businessKey = UUID.randomUUID().toString();
        consumer.onEvent(record(cloudEventJson(businessKey, "evt-1", null, "pi1"),
                "task-events", 0, 4L), ack);

        verifyNoInteractions(taskEventService);
        verify(ack).acknowledge();
    }

    @Test
    void skipsAndAcksWhenTaskNotFoundInService() throws Exception {
        String businessKey = UUID.randomUUID().toString();
        String eventId = "evt-5";
        when(taskRepository.existsById(UUID.fromString(businessKey))).thenReturn(true);
        when(taskEventService.applyProcessEvent(
                UUID.fromString(businessKey), "STARTED", eventId, "pi1", TASK_KEY, null))
                .thenThrow(new TaskNotFoundException(UUID.fromString(businessKey)));

        consumer.onEvent(record(cloudEventJson(businessKey, eventId, "STARTED", "pi1"),
                "task-events", 0, 5L), ack);

        verify(ack).acknowledge();
    }

    @Test
    void parseErrorDoesNotAckAndPropagates() {
        String json = "{not-json";
        assertThatThrownBy(() -> consumer.onEvent(record(json, "task-events", 0, 6L), ack))
                .isInstanceOf(Exception.class);
        verify(ack, never()).acknowledge();
        verifyNoInteractions(taskEventService);
    }

    @Test
    void ackIsNotCalledWhenServiceThrowsRuntime() throws Exception {
        String businessKey = UUID.randomUUID().toString();
        String eventId = "evt-6";
        when(taskRepository.existsById(UUID.fromString(businessKey))).thenReturn(true);
        when(taskEventService.applyProcessEvent(
                UUID.fromString(businessKey), "STARTED", eventId, "pi1", TASK_KEY, null))
                .thenThrow(new IllegalStateException("db down"));

        assertThatThrownBy(() -> consumer.onEvent(
                record(cloudEventJson(businessKey, eventId, "STARTED", "pi1"),
                        "task-events", 0, 7L), ack))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("db down");
        verify(ack, never()).acknowledge();
    }

    @Test
    void logsDebugOnReceiveAndCorrelationWhenDebugEnabled() throws Exception {
        Logger logger = (Logger) LoggerFactory.getLogger(TaskEventConsumer.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        logger.setLevel(Level.DEBUG);

        String businessKey = UUID.randomUUID().toString();
        String eventId = "evt-7";
        when(taskRepository.existsById(UUID.fromString(businessKey))).thenReturn(true);
        when(taskEventService.applyProcessEvent(
                UUID.fromString(businessKey), "STARTED", eventId, "pi1", TASK_KEY, null))
                .thenReturn(new TaskState(UUID.randomUUID(), UUID.fromString(businessKey),
                        new net.tyt.process.model.domain.ProcessStep(null, "STARTED"), NOW, 2L));

        try {
            consumer.onEvent(record(cloudEventJson(businessKey, eventId, "STARTED", "pi1"),
                    "task-events", 3, 20L), ack);

            // DEBUG-логи приёма и итога корреляции (ADR-008 §9.1)
            var messages = appender.list.stream()
                    .map(ILoggingEvent::getFormattedMessage)
                    .toList();
            assertThat(messages).anyMatch(m -> m.contains("Приём события")
                    && m.contains("topic=task-events") && m.contains("partition=3")
                    && m.contains("offset=20"));
            assertThat(messages).anyMatch(m -> m.contains("Событие распарсено")
                    && m.contains("eventType=STARTED")
                    && m.contains("businessKey=" + businessKey)
                    && m.contains("processInstanceId=pi1")
                    && m.contains("cloudEventId=" + eventId));
            assertThat(messages).anyMatch(m -> m.contains("Корреляция по businessKey")
                    && m.contains("resolvedTaskId=" + UUID.fromString(businessKey)));
        } finally {
            logger.detachAppender(appender);
        }
    }

    @Test
    void debugLogsAreAbsentByDefaultInfoLevel() throws Exception {
        Logger logger = (Logger) LoggerFactory.getLogger(TaskEventConsumer.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        logger.setLevel(Level.INFO);

        String businessKey = UUID.randomUUID().toString();
        String eventId = "evt-8";
        when(taskRepository.existsById(UUID.fromString(businessKey))).thenReturn(true);
        when(taskEventService.applyProcessEvent(
                UUID.fromString(businessKey), "STARTED", eventId, "pi1", TASK_KEY, null))
                .thenReturn(new TaskState(UUID.randomUUID(), UUID.fromString(businessKey),
                        new net.tyt.process.model.domain.ProcessStep(null, "STARTED"), NOW, 2L));

        try {
            consumer.onEvent(record(cloudEventJson(businessKey, eventId, "STARTED", "pi1"),
                    "task-events", 1, 5L), ack);

            // при INFO debug-логи отсутствуют (ADR-008, §8.2) — штатный лог без шума
            assertThat(appender.list.stream()
                    .map(ILoggingEvent::getFormattedMessage))
                    .noneMatch(m -> m.startsWith("Приём события")
                            || m.contains("Событие распарсено")
                            || m.contains("Корреляция по businessKey"));
        } finally {
            logger.detachAppender(appender);
        }
    }

    @Test
    void nonBlockingCheckThatJsonRoundTripsToCloudEvent() throws Exception {
        ObjectMapper om = new ObjectMapper();
        net.tyt.process.common.event.CloudEvent ce = om.readValue(
                cloudEventJson(UUID.randomUUID().toString(), "evt-9", "STARTED", "pi1"),
                net.tyt.process.common.event.CloudEvent.class);
        assertThat(ce.id()).isEqualTo("evt-9");
        assertThat(ce.data().businessKey()).isNotBlank();
        assertThat(ce.data().eventType()).isEqualTo("STARTED");
    }
}
