package net.tyt.process.engine.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import net.tyt.process.engine.dto.CompleteStepCommand;
import net.tyt.process.engine.dto.ProcessStep;
import net.tyt.process.engine.exception.ActiveStepNotFoundException;
import net.tyt.process.engine.exception.ProcessInstanceNotFoundException;
import net.tyt.process.engine.service.StepCompletionService;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.support.Acknowledgment;
import tools.jackson.databind.ObjectMapper;

/**
 * Unit-тесты {@link StepCompletionConsumer} (TASK-012, T-05, ADR-003 рев. 2).
 * Без Spring-контекста и без Kafka-брокера: mock {@link StepCompletionService},
 * mock {@link Acknowledgment}, реальный {@link ObjectMapper} (Jackson 3).
 *
 * <p>Ack-семантика: успех → ack; not-found (инстанс/шаг с id) → ack;
 * невалидное сообщение (parse-ошибка / blank processInstanceId/step/step.id) → НЕ ack.
 */
@ExtendWith(MockitoExtension.class)
class StepCompletionConsumerTest {

    private static final String TOPIC = "step-completions";
    private static final String PI_ID = "pi-1";
    private static final String STEP_ID = "stepA";
    private static final String STEP_NAME = "Шаг А";

    @Mock
    private StepCompletionService stepCompletionService;

    private Acknowledgment ack;
    private StepCompletionConsumer consumer;

    @BeforeEach
    void setUp() {
        ack = mock(Acknowledgment.class);
        consumer = new StepCompletionConsumer(new ObjectMapper(), stepCompletionService);
    }

    private ConsumerRecord<String, String> record(String value) {
        return new ConsumerRecord<>(TOPIC, 0, 42L, "key", value);
    }

    private String json(String pi, String stepId, String stepName, String comment) {
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"processInstanceId\":\"").append(pi).append('"');
        sb.append(",\"step\":{");
        sb.append("\"id\":\"").append(stepId).append('"');
        if (stepName != null) {
            sb.append(",\"name\":\"").append(stepName).append('"');
        }
        sb.append('}');
        if (comment != null) {
            sb.append(",\"comment\":\"").append(comment).append('"');
        }
        return sb.append('}').toString();
    }

    @Test
    void validMessageCompletesStepOnceAndAcks() {
        consumer.onStepCompletion(
                record(json(PI_ID, STEP_ID, STEP_NAME, "коммент")), ack);

        ArgumentCaptor<String> pi = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<ProcessStep> step = ArgumentCaptor.forClass(ProcessStep.class);
        ArgumentCaptor<String> comment = ArgumentCaptor.forClass(String.class);
        verify(stepCompletionService).completeStep(pi.capture(), step.capture(), comment.capture());
        assertThat(pi.getValue()).isEqualTo(PI_ID);
        assertThat(step.getValue()).isEqualTo(new ProcessStep(STEP_ID, STEP_NAME));
        assertThat(comment.getValue()).isEqualTo("коммент");
        verify(ack).acknowledge();
    }

    @Test
    void missingNamePassesNullNameToService() {
        // name отсутствует (опционален, design §5.3) → сервис получает step.name=null.
        consumer.onStepCompletion(record(json(PI_ID, STEP_ID, null, null)), ack);

        ArgumentCaptor<ProcessStep> step = ArgumentCaptor.forClass(ProcessStep.class);
        verify(stepCompletionService)
                .completeStep(org.mockito.ArgumentMatchers.eq(PI_ID), step.capture(),
                        org.mockito.ArgumentMatchers.isNull());
        assertThat(step.getValue().id()).isEqualTo(STEP_ID);
        assertThat(step.getValue().name()).isNull();
        verify(ack).acknowledge();
    }

    @Test
    void unknownJsonFieldsAreIgnored() {
        // Неизвестные поля игнорируются (Jackson 3: IGNORE_UNDEFINED по умолчанию).
        String payload = "{\"processInstanceId\":\"" + PI_ID + "\",\"step\":{\"id\":\""
                + STEP_ID + "\"},\"unknownField\":123}";

        consumer.onStepCompletion(record(payload), ack);

        verify(stepCompletionService).completeStep(PI_ID, new ProcessStep(STEP_ID, null), null);
        verify(ack).acknowledge();
    }

    @Test
    void processInstanceNotFoundWarnsAndAcks() {
        // Дубль/устаревшее: инстанса нет → WARN + ack (идемпотентный пропуск, ADR-003).
        doThrow(new ProcessInstanceNotFoundException(PI_ID))
                .when(stepCompletionService).completeStep(PI_ID, new ProcessStep(STEP_ID, null), null);

        consumer.onStepCompletion(record(json(PI_ID, STEP_ID, null, null)), ack);

        verify(ack).acknowledge();
    }

    @Test
    void activeStepNotFoundWarnsAndAcks() {
        // Дубль/устаревшее: шага с id нет → WARN + ack (идемпотентный пропуск, ADR-003).
        doThrow(new ActiveStepNotFoundException(PI_ID, STEP_ID))
                .when(stepCompletionService).completeStep(PI_ID, new ProcessStep(STEP_ID, null), null);

        consumer.onStepCompletion(record(json(PI_ID, STEP_ID, null, null)), ack);

        verify(ack).acknowledge();
    }

    @Test
    void invalidJsonIsNotAcked() {
        consumer.onStepCompletion(record("это не JSON"), ack);

        verify(ack, never()).acknowledge();
        verifyNoInteractions(stepCompletionService);
    }

    @Test
    void blankProcessInstanceIdIsNotAcked() {
        // Невалидное сообщение (blank processInstanceId) → WARN + НЕ ack (fail-fast).
        consumer.onStepCompletion(record(json("", STEP_ID, null, null)), ack);

        verify(ack, never()).acknowledge();
        verifyNoInteractions(stepCompletionService);
    }

    @Test
    void missingStepIsNotAcked() {
        // Невалидное сообщение (step отсутствует) → WARN + НЕ ack (fail-fast).
        consumer.onStepCompletion(record("{\"processInstanceId\":\"" + PI_ID + "\"}"), ack);

        verify(ack, never()).acknowledge();
        verifyNoInteractions(stepCompletionService);
    }

    @Test
    void blankStepIdIsNotAcked() {
        // Невалидное сообщение (blank step.id) → WARN + НЕ ack (fail-fast).
        consumer.onStepCompletion(record(json(PI_ID, "   ", null, null)), ack);

        verify(ack, never()).acknowledge();
        verifyNoInteractions(stepCompletionService);
    }

    @Test
    void nullProcessInstanceIdIsNotAcked() {
        consumer.onStepCompletion(
                record("{\"step\":{\"id\":\"" + STEP_ID + "\"}}"), ack);

        verify(ack, never()).acknowledge();
        verifyNoInteractions(stepCompletionService);
    }

    @Test
    void commandRecordDeserializesFromJson() {
        // Контракт DTO: parse → CompleteStepCommand (plain JSON, не CloudEvent).
        CompleteStepCommand command = new ObjectMapper().readValue(
                json(PI_ID, STEP_ID, STEP_NAME, "коммент"), CompleteStepCommand.class);

        assertThat(command.processInstanceId()).isEqualTo(PI_ID);
        assertThat(command.step()).isEqualTo(new ProcessStep(STEP_ID, STEP_NAME));
        assertThat(command.comment()).isEqualTo("коммент");
    }
}
