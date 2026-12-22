package net.tyt.process.model.domain;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Вход DTO эндпоинта обратной связи {@code POST /api/v1/tasks/{id}/process}
 * (ADR-007, ревизия 2, DEC-010). Аналог {@code StartProcessRequest} движка:
 * связывает задачу с уже запущенным инстансом процесса.
 *
 * <p>Вызывается UI сразу после {@code 202} от {@code start} (движок вернул
 * {@code processInstanceId}). Семантика {@code TaskService.associateProcess}:
 * пишет {@code processKey}/{@code processInstanceId} на задаче и добавляет
 * запись состояния «НЕ ОПРЕДЕЛЕНО» (AC-09); повторный вызов при уже
 * установленном {@code processInstanceId} → 409 (AC-08).
 *
 * @param processKey         ключ определения запущенного процесса — обязательно, 1..255
 * @param processInstanceId  идентификатор инстанса процесса (Camunda) — обязательно, 1..255
 */
public record TaskProcessLink(
        @NotBlank(message = "не может быть пустым")
        @Size(max = 255, message = "длина не должна превышать 255 символов")
        String processKey,
        @NotBlank(message = "не может быть пустым")
        @Size(max = 255, message = "длина не должна превышать 255 символов")
        String processInstanceId) {
}
