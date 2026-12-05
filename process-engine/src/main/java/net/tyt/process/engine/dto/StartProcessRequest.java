package net.tyt.process.engine.dto;

import java.util.UUID;

/**
 * Опциональное тело расширенного запуска процесса (TASK-008, ADR-001).
 *
 * <p>Расширяет существующий {@code POST /api/v1/processes/{processKey}/start}
 * опциональным телом: если передан {@code taskId}, то процесс запускается с
 * {@code businessKey = taskId} и processVariable {@code taskId} (DEC-002).
 * Отсутствие тела или {@code taskId = null} — прежнее поведение (без привязки
 * к задаче, обратная совместимость NFR-05).
 *
 * @param taskId идентификатор доменной задачи {@code process-model} (UUID);
 *               опциональный ({@code null} допустим — запуск без привязки)
 */
public record StartProcessRequest(UUID taskId) {
}
