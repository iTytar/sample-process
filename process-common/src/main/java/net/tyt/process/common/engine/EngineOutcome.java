package net.tyt.process.common.engine;

/**
 * Исход REST-вызова «завершить шаг» движка (TASK-013, ADR-001):
 *
 * <ul>
 *   <li>{@code OK} — движок принял команду (HTTP 204);</li>
 *   <li>{@code INSTANCE_NOT_FOUND} — 404 «активного инстанса процесса нет»
 *       (текст ApiError.message движка распознан);</li>
 *   <li>{@code STEP_NOT_FOUND} — 404 «активного шага с id нет», в т.ч.
 *       <b>любой нераспознанный 404</b> (R10, design §15);</li>
 *   <li>{@code ENGINE_ERROR} — прочие 4xx/5xx; {@code httpStatus} — код
 *       ответа (для сообщения «Движок процессов вернул ошибку (код {status})»);</li>
 *   <li>{@code UNAVAILABLE} — соединение/таймаут (клиент не дошёл до ответа).</li>
 * </ul>
 *
 * @param kind       исход вызова
 * @param httpStatus код ответа движка (для {@code ENGINE_ERROR}); в остальных
 *                   исходах — {@code null} либо информативный (404)
 */
public record EngineOutcome(Kind kind, Integer httpStatus) {

    /** Исходы вызова (ADR-001). */
    public enum Kind {
        OK,
        INSTANCE_NOT_FOUND,
        STEP_NOT_FOUND,
        ENGINE_ERROR,
        UNAVAILABLE
    }

    public static EngineOutcome ok() {
        return new EngineOutcome(Kind.OK, null);
    }

    public static EngineOutcome instanceNotFound() {
        return new EngineOutcome(Kind.INSTANCE_NOT_FOUND, 404);
    }

    public static EngineOutcome stepNotFound() {
        return new EngineOutcome(Kind.STEP_NOT_FOUND, 404);
    }

    public static EngineOutcome engineError(int status) {
        return new EngineOutcome(Kind.ENGINE_ERROR, status);
    }

    public static EngineOutcome unavailable() {
        return new EngineOutcome(Kind.UNAVAILABLE, null);
    }
}
