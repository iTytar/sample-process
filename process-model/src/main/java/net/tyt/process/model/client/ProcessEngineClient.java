package net.tyt.process.model.client;

import net.tyt.process.common.engine.EngineOutcome;
import net.tyt.process.model.TaskProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * REST-клиент «модель → движок» (TASK-013, ADR-001): вызов существующего
 * контракта TASK-012 {@code POST /api/v1/processes/{pi}/steps/complete}
 * (тело {@code {"step":{"id","name"}}}) напрямую, не через gateway.
 *
 * <p>Исходы (ADR-001): 204 → {@code OK}; 404 «нет инстанса» →
 * {@code INSTANCE_NOT_FOUND}; 404 «нет шага с id» / <b>любой нераспознанный
 * 404</b> → {@code STEP_NOT_FOUND} (R10 — robust: безопасное поведение,
 * удаляется только целевая строка трекера); прочие 4xx/5xx →
 * {@code ENGINE_ERROR} (со статусом); соединение/таймаут →
 * {@code UNAVAILABLE}. Клиент не бросает доменных исключений — исход
 * возвращает {@link EngineOutcome}.
 *
 * <p>Таймауты 5 s/10 s из {@link TaskProperties.Engine}
 * ({@code process-model.engine.*}, env {@code PROCESS_MODEL_ENGINE_BASE_URL}).
 * Контекст стартует без доступного движка (соединение — только при вызове).
 */
@Component
public class ProcessEngineClient {

    private static final Logger log = LoggerFactory.getLogger(ProcessEngineClient.class);

    /** Маркер 404 «активного инстанса процесса нет» (текст ApiError.message
     *  process-engine, TASK-012: «Активный инстанс процесса не найден: {id}»). */
    private static final String INSTANCE_NOT_FOUND_MARKER = "инстанс процесса не найден";

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public ProcessEngineClient(TaskProperties properties, ObjectMapper objectMapper) {
        TaskProperties.Engine engine = properties.getEngine();
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) engine.getConnectTimeout().toMillis());
        factory.setReadTimeout((int) engine.getReadTimeout().toMillis());
        this.restClient = RestClient.builder()
                .baseUrl(engine.getBaseUrl())
                .requestFactory(factory)
                .build();
        this.objectMapper = objectMapper;
    }

    /**
     * Завершает шаг процесса у движка.
     *
     * @param processInstanceId инстанс процесса
     * @param stepId            activity id ({@code taskDefinitionKey}) — цель шага
     * @param stepName          имя шага (nullable — мягкая сверка в движке,
     *                          TASK-012 design §5.3)
     * @return исход вызова (см. класс)
     */
    public EngineOutcome completeStep(String processInstanceId, String stepId,
                                      String stepName) {
        try {
            restClient.post()
                    .uri("/api/v1/processes/{processInstanceId}/steps/complete",
                            processInstanceId)
                    .body(new CompleteStepRequest(
                            new net.tyt.process.model.domain.ProcessStep(stepId, stepName)))
                    .retrieve()
                    .toBodilessEntity();
            log.debug("Движок завершил шаг: pi={}, stepId={}, stepName={}",
                    processInstanceId, stepId, stepName);
            return EngineOutcome.ok();
        } catch (HttpClientErrorException.NotFound e) {
            String message = extractMessage(e.getResponseBodyAsString());
            if (message != null && message.contains(INSTANCE_NOT_FOUND_MARKER)) {
                log.warn("Движок: активного инстанса нет: pi={}, message={}",
                        processInstanceId, message);
                return EngineOutcome.instanceNotFound();
            }
            // R10: нераспознанный 404 → STEP_NOT_FOUND (безопасно: самоисцеление
            // удаляет только целевую строку трекера, design §15 R10)
            log.warn("Движок: активного шага с id нет: pi={}, stepId={}, message={}",
                    processInstanceId, stepId, message);
            return EngineOutcome.stepNotFound();
        } catch (RestClientResponseException e) {
            log.warn("Движок вернул ошибку: pi={}, stepId={}, status={}",
                    processInstanceId, stepId, e.getStatusCode().value());
            return EngineOutcome.engineError(e.getStatusCode().value());
        } catch (ResourceAccessException e) {
            log.warn("Движок процессов недоступен: pi={}, причина={}",
                    processInstanceId, e.getMessage());
            return EngineOutcome.unavailable();
        }
    }

    /** {@code message} из тела {@code ApiError} движка; {@code null} — тело
     *  не распарсится (R10: тогда 404 → {@code STEP_NOT_FOUND}). */
    private String extractMessage(String body) {
        try {
            JsonNode root = objectMapper.readTree(body);
            JsonNode message = root.get("message");
            return (message != null && !message.isNull()) ? message.asText() : null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Тело запроса к движку — ровно контракт TASK-012 (NFR-04):
     * {@code {"step":{"id","name"}}} ({@code comment} не передаётся).
     *
     * @param step шаг ({@code id} — activity id, {@code name} — nullable)
     */
    public record CompleteStepRequest(net.tyt.process.model.domain.ProcessStep step) {
    }
}
