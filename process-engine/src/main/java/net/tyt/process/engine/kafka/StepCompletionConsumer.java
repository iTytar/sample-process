package net.tyt.process.engine.kafka;

import net.tyt.process.engine.dto.CompleteStepCommand;
import net.tyt.process.engine.exception.ActiveStepNotFoundException;
import net.tyt.process.engine.exception.ProcessInstanceNotFoundException;
import net.tyt.process.engine.service.StepCompletionService;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Kafka-потребитель входного топика {@code step-completions} «закончить шаг»
 * (TASK-012, ADR-003 рев. 2, DEC-002) — тонкий адаптер поверх
 * {@link StepCompletionService} (единая обработка с REST, ADR-005 рев. 2).
 *
 * <p>Конфигурация (зеркало process-model): {@code spring.kafka.consumer.*}
 * (String-десериалайзеры, {@code auto-offset-reset: earliest},
 * {@code enable-auto-commit: false}), {@code spring.kafka.listener.ack-mode:
 * manual_immediate}; имя топика — {@code process-engine.kafka.input-topic}
 * (default {@code step-completions}).
 *
 * <p>Ack-семантика (at-least-once, ADR-003 рев. 2):
 * <ul>
 *   <li>успех (шаг завершён по {@code step.id}) → INFO + <b>ack</b>;</li>
 *   <li>«инстанс/активный шаг с id не найден» (дубль/устаревшее сообщение) →
 *       WARN + <b>ack</b> (без бесконечных ретрай, FR-05 — идемпотентный пропуск);</li>
 *   <li><b>невалидное сообщение</b> (parse-ошибка JSON либо blank
 *       {@code processInstanceId}/{@code step}/{@code step.id}) → WARN +
 *       <b>не ack</b> (fail-fast, конвенция {@code TaskEventConsumer}).</li>
 * </ul>
 *
 * <p>Старт без брокера: фоновые retry-циклы контейнера не роняют контекст
 * (конвенция process-model, R6). Логи — без PII/секретов (NFR-04).
 */
@Service
public class StepCompletionConsumer {

    private static final Logger log = LoggerFactory.getLogger(StepCompletionConsumer.class);

    private final ObjectMapper objectMapper;
    private final StepCompletionService stepCompletionService;

    public StepCompletionConsumer(ObjectMapper objectMapper,
                                  StepCompletionService stepCompletionService) {
        this.objectMapper = objectMapper;
        this.stepCompletionService = stepCompletionService;
    }

    /**
     * Обработчик сообщения «закончить шаг» (см. класс-комментарий).
     *
     * @param record запись топика (plain JSON — {@link CompleteStepCommand})
     * @param ack    ручное подтверждение offset ({@code manual_immediate})
     */
    @KafkaListener(topics = "${process-engine.kafka.input-topic}",
            groupId = "${spring.kafka.consumer.group-id}")
    public void onStepCompletion(ConsumerRecord<String, String> record, Acknowledgment ack) {
        log.debug("Приём сообщения «закончить шаг»: topic={}, partition={}, offset={}",
                record.topic(), record.partition(), record.offset());

        CompleteStepCommand command;
        try {
            command = objectMapper.readValue(record.value(), CompleteStepCommand.class);
        } catch (JacksonException e) {
            // Невалидное сообщение (parse-ошибка) → WARN + НЕ ack (fail-fast, ADR-003).
            log.warn("Невалидное сообщение «закончить шаг» (ошибка парсинга JSON): topic={}, "
                    + "partition={}, offset={}", record.topic(), record.partition(), record.offset());
            return;
        }
        String invalidReason = invalidReason(command);
        if (invalidReason != null) {
            // Невалидное сообщение (blank processInstanceId/step/step.id) → WARN + НЕ ack.
            log.warn("Невалидное сообщение «закончить шаг» ({}): topic={}, partition={}, offset={}",
                    invalidReason, record.topic(), record.partition(), record.offset());
            return;
        }

        log.debug("Сообщение «закончить шаг» распарсено: topic={}, partition={}, offset={}, "
                + "processInstanceId={}, stepId={}",
                record.topic(), record.partition(), record.offset(),
                command.processInstanceId(), command.step().id());
        try {
            stepCompletionService.completeStep(
                    command.processInstanceId(), command.step(), command.comment());
            log.info("Сообщение «закончить шаг» обработано: processInstanceId={}, stepId={}",
                    command.processInstanceId(), command.step().id());
        } catch (ProcessInstanceNotFoundException | ActiveStepNotFoundException e) {
            // Дубль/устаревшее сообщение (инстанс завершён, шаг уже закрыт) →
            // WARN + ack (идемпотентный пропуск, ADR-003/FR-05).
            log.warn("Пропуск сообщения «закончить шаг» (инстанс/шаг не найден): {}", e.getMessage());
            ack.acknowledge();
            return;
        }
        ack.acknowledge();
    }

    /**
     * Проверяет обязательные поля сообщения (ADR-003 рев. 2).
     *
     * @param command распарсенное сообщение
     * @return причина невалидности либо {@code null}, если сообщение валидно
     */
    private String invalidReason(CompleteStepCommand command) {
        if (command.processInstanceId() == null || command.processInstanceId().isBlank()) {
            return "processInstanceId пуст";
        }
        if (command.step() == null) {
            return "step отсутствует";
        }
        if (command.step().id() == null || command.step().id().isBlank()) {
            return "step.id пуст";
        }
        return null;
    }
}
