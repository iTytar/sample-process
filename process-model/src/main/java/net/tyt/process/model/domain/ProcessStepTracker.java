package net.tyt.process.model.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Трекер активного (ожидающего) шага процесса — доменное представление
 * персистентной сущности {@code jpa.ProcessStepEntity} (таблица
 * {@code process_step}; TASK-013, ADR-002; TASK-014, ADR-003).
 *
 * <p>Одна строка на {@code (processInstanceId, stepId)} со счётчиком
 * {@code activeCount} (≥ 1 — multi-instance/цикл). Имя осознанно отличается
 * от {@link ProcessStep} (состояние задачи {@code {id, name}}): это
 * самостоятельное понятие (счётчик multi-instance, ADR-003).
 *
 * <p>Конвертация — {@code jpa.ProcessStepEntity#toDomain()}/{@code fromDomain(...)}
 * (все 7 полей зеркально).
 *
 * @param id                идентификатор строки трекера (UUID, генерируется
 *                          приложением)
 * @param processInstanceId идентификатор инстанса процесса (обязательно)
 * @param stepId            activity id ({@code taskDefinitionKey}, обязательно)
 * @param stepName          имя узла (nullable — без label)
 * @param activeCount       сколько экземпляров {@code stepId} одновременно
 *                          активно (≥ 1)
 * @param startedAt         время <b>первого</b> {@code STARTED}
 * @param updatedAt         время последнего обновления
 */
public record ProcessStepTracker(
        UUID id,
        String processInstanceId,
        String stepId,
        String stepName,
        int activeCount,
        Instant startedAt,
        Instant updatedAt) {
}
