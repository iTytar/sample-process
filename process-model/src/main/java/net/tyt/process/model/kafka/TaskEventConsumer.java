package net.tyt.process.model.kafka;

import java.util.Optional;
import java.util.UUID;

import net.tyt.process.model.jpa.TaskEntity;
import net.tyt.process.common.event.CloudEvent;
import net.tyt.process.model.exception.TaskNotFoundException;
import net.tyt.process.model.repository.TaskRepository;
import net.tyt.process.model.service.TaskEventService;
import org.apache.kafka.clients.consumer.ConsumerRecord;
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
 * <p><b>Корреляция с задачей (ADR-002 + ADR-007, ревизия 2):</b>
 * <ol>
 *   <li><b>Основная ветка</b> — по {@code data.businessKey} (== id доменной
 *       задачи, ADR-002/DEC-003);</li>
 *   <li><b>Резервная ветка</b> — по {@code data.processInstanceId}, сопоставленному
 *       с сохранённым на задаче {@code task.processInstanceId} (ADR-007), если
 *       {@code businessKey} пуст / не-UUID / задача не разрешилась — закрывает
 *       сценарий «у задачи записан {@code processInstanceId}, а {@code businessKey}
 *       в событии отсутствует» (§5.6 п.2).</li>
 * </ol>
 *
 * <p>Подтверждает offset вручную ({@link Acknowledgment}, at-least-once):
 * <ul>
 *   <li>задача не разрешилась (пустой/не-UUID {@code businessKey} и не совпал
 *       {@code processInstanceId}) → WARN-лог, <b>ack</b>;</li>
 *   <li>{@code eventType} пуст → WARN-лог, ack;</li>
 *   <li>успех → INFO-лог + ack;</li>
 *   <li>ошибка парсинга JSON и ошибка записи БД → <b>не ack</b> (передоставка).</li>
 * </ul>
 *
 * <p><b>Debug-логирование (ADR-008, §9.1; дополнено ревизией 3, DEC-012):</b>
 * DEBUG при приёме сырого сообщения (topic/partition/offset, {@code eventType}/
 * {@code businessKey}/{@code processInstanceId}/{@code taskDefinitionKey},
 * {@code cloudEvent.id}/{@code type}) и по итогу корреляции (какая ветка
 * сработала / причина пропуска). По умолчанию DEBUG выключен (наследует INFO);
 * поля — идентификаторы, без PII (NFR-04). {@code taskStatus} из события и логов
 * удалён (DEC-015, ADR-014).
 */
@Service
public class TaskEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(TaskEventConsumer.class);

    private final ObjectMapper objectMapper;
    private final TaskEventService taskEventService;
    private final TaskRepository taskRepository;

    public TaskEventConsumer(ObjectMapper objectMapper,
                             TaskEventService taskEventService,
                             TaskRepository taskRepository) {
        this.objectMapper = objectMapper;
        this.taskEventService = taskEventService;
        this.taskRepository = taskRepository;
    }

    @KafkaListener(topics = "${process-model.kafka.topic}",
            groupId = "${spring.kafka.consumer.group-id}")
    public void onEvent(ConsumerRecord<String, String> record, Acknowledgment ack)
            throws Exception {
        String payload = record.value();
        // Парсинг structured-CloudEvents; при ошибке контракта — исключение → не ack (fail-fast).
        CloudEvent event;
        try {
            event = objectMapper.readValue(payload, CloudEvent.class);
        } finally {
            // DEBUG приёма сырого сообщения (до парсинга) — показывает, что событие
            // дошло до потребителя (ADR-008 §9.1). При ошибке парсинга event == null.
            log.debug("Приём события: topic={}, partition={}, offset={}",
                    record.topic(), record.partition(), record.offset());
        }
        String eventId = event.id();
        String eventType = (event.data() == null) ? null : event.data().eventType();
        String businessKey = (event.data() == null) ? null : event.data().businessKey();
        String processInstanceId = (event.data() == null)
                ? null : event.data().processInstanceId();
        String taskDefinitionKey = (event.data() == null)
                ? null : event.data().taskDefinitionKey();
        // TASK-010 (DEC-002/DEC-005, ADR-011): taskName — имя BPMN-узла (node-level).
        // Читаем как nullable: старые события поле не несут → null (обратная совместимость,
        // NFR-03); task-/process-уровень → null (DEC-003).
        // DEC-015/ADR-014: data.taskStatus не читается (поле удалено; старые события
        // с taskStatus игнорируются Jackson).
        String taskName = (event.data() == null) ? null : event.data().taskName();

        log.debug("Событие распарсено: topic={}, partition={}, offset={}, eventType={}, "
                        + "businessKey={}, processInstanceId={}, taskDefinitionKey={}, "
                        + "taskName={}, cloudEventId={}, cloudEventType={}",
                record.topic(), record.partition(), record.offset(), eventType, businessKey,
                processInstanceId, taskDefinitionKey, taskName, eventId, event.type());

        if (eventType == null || eventType.isBlank()) {
            log.warn("Пропуск события без eventType: id={}, businessKey={}", eventId, businessKey);
            ack.acknowledge();
            return;
        }

        UUID taskId = resolveTaskId(event, eventId);
        if (taskId == null) {
            log.warn("Пропуск события, задача не разрешилась: id={}, eventType={}, "
                    + "businessKey={}, processInstanceId={}",
                    eventId, eventType, businessKey, processInstanceId);
            ack.acknowledge();
            return;
        }

        try {
            net.tyt.process.model.domain.TaskState state =
                    taskEventService.applyProcessEvent(taskId, eventType, eventId,
                            processInstanceId, taskDefinitionKey, taskName);
            log.info("Применено событие движка: taskId={}, eventType={}, eventId={}, "
                            + "taskName={}, taskDefinitionKey={}, seq={}",
                    taskId, eventType, eventId, taskName, taskDefinitionKey, state.seq());
        } catch (TaskNotFoundException e) {
            // Событие для несуществующей задачи — пропуск + ack (не ретраить вечно).
            log.warn("Пропуск события для несуществующей задачи: taskId={}, id={}",
                    taskId, eventId);
            ack.acknowledge();
            return;
        }
        ack.acknowledge();
    }

    /**
     * Разрешает задачу по событию: основная ветка — {@code businessKey} (UUID),
     * резервная — {@code processInstanceId} (ADR-007). Возвращает {@code null},
     * если задача не разрешилась (пропуск + ack). Пишет DEBUG-лог итога корреляции
     * (какая ветка сработала или причина пропуска, ADR-008 §9.1).
     */
    private UUID resolveTaskId(CloudEvent event, String eventId) {
        String businessKey = (event.data() == null) ? null : event.data().businessKey();
        if (businessKey != null && !businessKey.isBlank()) {
            try {
                UUID id = UUID.fromString(businessKey);
                if (taskRepository.existsById(id)) {
                    log.debug("Корреляция по businessKey: resolvedTaskId={}", id);
                    return id;
                }
                log.debug("Задача по businessKey не найдена: resolvedTaskId=null, "
                        + "businessKey={}, переходим к processInstanceId", businessKey);
            } catch (IllegalArgumentException e) {
                log.debug("businessKey не UUID: resolvedTaskId=null, businessKey={}",
                        businessKey);
            }
        } else {
            log.debug("businessKey пуст: resolvedTaskId=null, businessKey={}", businessKey);
        }

        String processInstanceId = (event.data() == null)
                ? null : event.data().processInstanceId();
        if (processInstanceId != null && !processInstanceId.isBlank()) {
            Optional<TaskEntity> byPi = taskRepository.findByProcessInstanceId(processInstanceId);
            if (byPi.isPresent()) {
                log.debug("Резервная корреляция по processInstanceId: resolvedTaskId={}",
                        byPi.get().getId());
                return byPi.get().getId();
            }
            log.debug("Задача по processInstanceId не найдена: resolvedTaskId=null, "
                    + "processInstanceId={}", processInstanceId);
        }
        log.debug("Задача не разрешена (резервная ветка не дала совпадения): "
                + "resolvedTaskId=null, eventId={}", eventId);
        return null;
    }
}
