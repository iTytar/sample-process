package net.tyt.process.engine.kafka;

import net.tyt.process.engine.EngineProperties;
import net.tyt.process.common.event.CloudEvent;
import net.tyt.process.engine.event.TaskEvent;
import net.tyt.process.common.event.TaskEventPayload;
import net.tyt.process.engine.service.TaskEventPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Kafka-продюсер CloudEvents-событий (design.md §8, ADR-003).
 *
 * <p>Строит {@link CloudEvent} по событию/данным/свойствам, сериализует в JSON
 * (Jackon 3, {@code tools.jackson}) и отправляет в топик
 * {@code process-engine.kafka.topic} с ключом {@code processInstanceId}
 * (партиционирование/порядок событий одной задачи, ADR-003).
 *
 * <p>Медиа-тип записи — {@code application/cloudevents+json} (FR-03, деталь
 * реализации). {@code KafkaTemplate} создаётся лениво — подключение к брокеру
 * при старте контекста не требуется (NFR-03).
 */
@Service
public class KafkaTaskEventPublisher implements TaskEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(KafkaTaskEventPublisher.class);

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final EngineProperties props;

    public KafkaTaskEventPublisher(KafkaTemplate<String, String> kafkaTemplate,
                                   ObjectMapper objectMapper,
                                   EngineProperties props) {
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
        this.props = props;
    }

    @Override
    public void publish(TaskEvent event, TaskEventPayload payload) {
        CloudEvent ce = CloudEvent.of(props.getKafka().getSource(),
                props.getKafka().getTypePrefix() + "." + event.typeSuffix(), payload);
        String key = payload.processInstanceId();
        try {
            String json = objectMapper.writeValueAsString(ce);
            // DEBUG-уровень: сам факт отправки в Kafka (топик, тип события, ключ/pi).
            // Основной трекинг шагов — INFO в слушателях; здесь дублируем на уровне
            // транспорта (без содержимого пейлоада и без PII, NFR-04).
            log.debug("Отправка CloudEvent в Kafka: topic={}, type={}, subject={}, key={}",
                    props.getKafka().getTopic(), ce.type(), ce.subject(), key);
            kafkaTemplate.send(props.getKafka().getTopic(), key, json);
        } catch (JacksonException e) {
            throw new IllegalStateException("Не удалось сериализовать CloudEvent", e);
        }
    }
}
