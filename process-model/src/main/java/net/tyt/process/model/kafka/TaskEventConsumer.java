package net.tyt.process.model.kafka;

import java.util.UUID;

import net.tyt.process.model.event.CloudEvent;
import net.tyt.process.model.exception.TaskNotFoundException;
import net.tyt.process.model.service.TaskEventService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Service;

import tools.jackson.databind.ObjectMapper;

/**
 * Kafka-потребитель событий движка (TASK-008, ADR-004) — {@code @KafkaListener}
 * на topic {@code process-model.kafka.topic} (по умолчанию {@code task-events}).
 *
 * <p>Коррелирует событие с задачей по {@code data.businessKey} (== id доменной
 * задачи, ADR-002/DEC-003), применяет его через {@link TaskEventService}
 * и подтверждает offset вручную ({@link Acknowledgment}, at-least-once).
 *
 * <ul>
 *   <li>{@code businessKey} пуст → WARN-лог, <b>ack</b> (процесс не связан с
 *       задачей — пропуск, не ошибка контракта);</li>
 *   <li>{@code businessKey} не-UUID → WARN-лог, ack;</li>
 *   <li>задача не найдена → WARN-лог, ack (событие для несуществующей задачи
 *       не ретраится вечно; принято в tasks.md T-08);</li>
 *   <li>{@code eventType} пуст → WARN-лог, ack (минимальная защита от
 *       некорректного {@code data});</li>
 *   <li>успех → INFO-лог + ack;</li>
 *   <li>ошибка парсинга JSON ({@link tools.jackson.core.JacksonException}) и
 *       ошибка записи БД → <b>не ack</b> (исключение, передоставка, AC-04).</li>
 * </ul>
 */
@Service
public class TaskEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(TaskEventConsumer.class);

    private final ObjectMapper objectMapper;
    private final TaskEventService taskEventService;

    public TaskEventConsumer(ObjectMapper objectMapper, TaskEventService taskEventService) {
        this.objectMapper = objectMapper;
        this.taskEventService = taskEventService;
    }

    @KafkaListener(topics = "${process-model.kafka.topic}",
            groupId = "${spring.kafka.consumer.group-id}")
    public void onEvent(String payload, Acknowledgment ack) throws Exception {
        // Парсинг structured-CloudEvents; при ошибке контракта — исключение → не ack (fail-fast).
        CloudEvent event = objectMapper.readValue(payload, CloudEvent.class);
        String eventId = event.id();
        String businessKey = (event.data() == null) ? null : event.data().businessKey();

        if (businessKey == null || businessKey.isBlank()) {
            log.warn("Пропуск события процесса без задачи: id={}, type={}", eventId, event.type());
            ack.acknowledge();
            return;
        }
        UUID taskId;
        try {
            taskId = UUID.fromString(businessKey);
        } catch (IllegalArgumentException e) {
            log.warn("Пропуск события с некорректным businessKey={}: id={}", businessKey, eventId);
            ack.acknowledge();
            return;
        }
        String eventType = (event.data() == null) ? null : event.data().eventType();
        if (eventType == null || eventType.isBlank()) {
            log.warn("Пропуск события без eventType: id={}, businessKey={}", eventId, businessKey);
            ack.acknowledge();
            return;
        }

        try {
            net.tyt.process.model.dto.TaskState state =
                    taskEventService.applyProcessEvent(taskId, eventType, eventId);
            log.info("Применено событие движка: taskId={}, eventType={}, eventId={}, seq={}",
                    taskId, eventType, eventId, state.seq());
        } catch (TaskNotFoundException e) {
            // Событие для несуществующей задачи — пропуск + ack (не ретраить вечно).
            log.warn("Пропуск события для несуществующей задачи: businessKey={}, id={}",
                    businessKey, eventId);
            ack.acknowledge();
            return;
        }
        ack.acknowledge();
    }
}
