package net.tyt.process.engine.dto;

/**
 * Ответ эндпоинта запуска процесса (design.md §7, ADR-005, DEC-011).
 *
 * <p>Возвращается с HTTP-статусом {@code 202 Accepted}. Тело:
 * {@code { "processInstanceId": "<uuid>" }}.
 *
 * @param processInstanceId идентификатор запущенного процесса (Camunda)
 */
public record StartProcessResponse(String processInstanceId) {
}
