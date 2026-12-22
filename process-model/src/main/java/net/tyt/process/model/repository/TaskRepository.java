package net.tyt.process.model.repository;

import net.tyt.process.model.jpa.TaskEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/** Репозиторий задач (design.md §5.4). */
public interface TaskRepository extends JpaRepository<TaskEntity, UUID> {

    /**
     * Резервная ветка корреляции события с задачей по инстансу процесса
     * (ADR-007, ревизия 2, AC-04): находит задачу по сохранённому
     * {@code processInstanceId} (обратная связь {@code POST /api/v1/tasks/{id}/process}).
     * Применяется, когда {@code businessKey} не разрешил задачу.
     *
     * @param processInstanceId идентификатор инстанса процесса (Camunda)
     * @return задача с данным {@code processInstanceId} (single — ровно один
     *         инстанс на задачу, защита AC-08), либо {@link Optional#empty()}
     */
    Optional<TaskEntity> findByProcessInstanceId(String processInstanceId);
}
