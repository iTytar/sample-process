package net.tyt.process.engine.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import net.tyt.process.common.event.CloudEvent;
import net.tyt.process.common.event.TaskEventPayload;
import net.tyt.process.engine.EngineProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Unit-тесты общей фабрики {@link CloudEvent#of(String, String, TaskEventPayload)}
 * (TASK-014, ADR-002; ранее — движковая фабрика, design.md §12.1, FR-03, AC-05).
 * Без Spring-контекста.
 *
 * <p>Проверяет CloudEvents-контракт и расширенный набор из **четырёх** типов события
 * (ревизия 6, DEC-018): {@code specversion="1.0"}, {@code id} — UUID,
 * {@code source="process-engine"}, {@code type} =
 * {@code net.tyt.process.task.started} / {@code .completed} /
 * {@code .task-created} / {@code .task-completed} (префикс {@code net.tyt.process.task} —
 * DEC-014), {@code subject} = {@code processInstanceId:taskDefinitionKey},
 * {@code datacontenttype=application/json}, зеркальный {@code data}.
 *
 * <p>Формирование {@code type} ({@code typePrefix + "." + typeSuffix()})
 * дублирует {@code KafkaTaskEventPublisher} (TASK-014: фабрика common не знает
 * движковой модели {@link TaskEvent}).
 */
class CloudEventTest {

    private static final Instant NOW = Instant.parse("2026-12-02T10:15:30.123Z");
    private static final String PI_ID = "01a2b3c4-d5e6-4f78-9a1b-cdef01234567";
    private static final String TASK_ID = "5c8e9f0a-b1c2-4d3e-a5f6-718293445566";
    private static final String TASK_KEY = "sampleTask";
    private static final String BUSINESS_KEY = "0f8fad5b-d9cb-469f-a165-70867728950e";

    private EngineProperties props;
    private TaskEventPayload payload;

    @BeforeEach
    void setUp() {
        props = new EngineProperties();
        payload = new TaskEventPayload(PI_ID, TASK_ID, TASK_KEY, TaskEvent.STARTED.name(),
                NOW, BUSINESS_KEY);
    }

    /** {@code type = typePrefix + "." + typeSuffix()} — как в KafkaTaskEventPublisher. */
    private String typeOf(TaskEvent event) {
        return props.getKafka().getTypePrefix() + "." + event.typeSuffix();
    }

    @Test
    void startedEventProducesExpectedCloudEvent() {
        CloudEvent ce = CloudEvent.of(
                props.getKafka().getSource(), typeOf(TaskEvent.STARTED), payload);

        assertThat(ce.specversion()).isEqualTo("1.0");
        assertThat(ce.id()).isNotNull().isNotBlank();
        assertThat(UUID.fromString(ce.id())).isNotNull(); // корректный UUID
        assertThat(ce.source()).isEqualTo("process-engine");
        assertThat(ce.type()).isEqualTo("net.tyt.process.task.started");
        assertThat(ce.subject()).isEqualTo(PI_ID + ":" + TASK_KEY);
        assertThat(ce.time()).isEqualTo(NOW);
        assertThat(ce.datacontenttype()).isEqualTo("application/json");
        assertThat(ce.data()).isSameAs(payload);
        assertThat(ce.data().eventType()).isEqualTo(TaskEvent.STARTED.name());
        assertThat(ce.data().processInstanceId()).isEqualTo(PI_ID);
        assertThat(ce.data().taskId()).isEqualTo(TASK_ID);
        assertThat(ce.data().taskDefinitionKey()).isEqualTo(TASK_KEY);
    }

    @Test
    void completedEventUsesCompletedTypeSuffix() {
        CloudEvent completed = CloudEvent.of(
                props.getKafka().getSource(), typeOf(TaskEvent.COMPLETED),
                new TaskEventPayload(PI_ID, null, TASK_KEY, TaskEvent.COMPLETED.name(), NOW,
                        BUSINESS_KEY));

        assertThat(completed.type()).isEqualTo("net.tyt.process.task.completed");
        assertThat(completed.data().eventType()).isEqualTo(TaskEvent.COMPLETED.name());
        assertThat(completed.data().taskId()).isNull(); // node-уровень: taskId = null (DEC-018)
    }

    @Test
    void taskCreatedEventUsesTaskCreatedTypeSuffix() {
        CloudEvent taskCreated = CloudEvent.of(
                props.getKafka().getSource(), typeOf(TaskEvent.TASK_CREATED),
                new TaskEventPayload(PI_ID, TASK_ID, TASK_KEY, TaskEvent.TASK_CREATED.name(), NOW,
                        BUSINESS_KEY));

        assertThat(taskCreated.type()).isEqualTo("net.tyt.process.task.task-created");
        assertThat(taskCreated.data().eventType()).isEqualTo(TaskEvent.TASK_CREATED.name());
        assertThat(taskCreated.data().taskId()).isEqualTo(TASK_ID); // task-уровень: не-null
    }

    @Test
    void taskCompletedEventUsesTaskCompletedTypeSuffix() {
        CloudEvent taskCompleted = CloudEvent.of(
                props.getKafka().getSource(), typeOf(TaskEvent.TASK_COMPLETED),
                new TaskEventPayload(PI_ID, TASK_ID, TASK_KEY, TaskEvent.TASK_COMPLETED.name(), NOW,
                        BUSINESS_KEY));

        assertThat(taskCompleted.type()).isEqualTo("net.tyt.process.task.task-completed");
        assertThat(taskCompleted.data().eventType()).isEqualTo(TaskEvent.TASK_COMPLETED.name());
        assertThat(taskCompleted.data().taskId()).isEqualTo(TASK_ID); // task-уровень: не-null
    }

    @Test
    void allFourEventTypesProduceDistinctCloudEventsTypes() {
        assertThat(CloudEvent.of(props.getKafka().getSource(), typeOf(TaskEvent.STARTED), payload).type())
                .isEqualTo("net.tyt.process.task.started");
        assertThat(CloudEvent.of(props.getKafka().getSource(), typeOf(TaskEvent.COMPLETED), payload).type())
                .isEqualTo("net.tyt.process.task.completed");
        assertThat(CloudEvent.of(props.getKafka().getSource(), typeOf(TaskEvent.TASK_CREATED), payload).type())
                .isEqualTo("net.tyt.process.task.task-created");
        assertThat(CloudEvent.of(props.getKafka().getSource(), typeOf(TaskEvent.TASK_COMPLETED), payload).type())
                .isEqualTo("net.tyt.process.task.task-completed");
    }

    @Test
    void typePrefixIsDrivenByEngineProperties() {
        props.getKafka().setTypePrefix("net.tyt.process.task");

        assertThat(CloudEvent.of(props.getKafka().getSource(), typeOf(TaskEvent.STARTED), payload).type())
                .startsWith("net.tyt.process.task.")
                .isEqualTo("net.tyt.process.task.started");
    }

    @Test
    void idIsRandomUuidPerEvent() {
        CloudEvent a = CloudEvent.of(
                props.getKafka().getSource(), typeOf(TaskEvent.STARTED), payload);
        CloudEvent b = CloudEvent.of(
                props.getKafka().getSource(), typeOf(TaskEvent.STARTED), payload);
        assertThat(a.id()).isNotEqualTo(b.id());
    }
}
