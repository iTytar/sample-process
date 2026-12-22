package net.tyt.process.model.repository;

import net.tyt.process.model.jpa.TaskStateEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Репозиторий записей состояний задачи (design.md §5.4). */
public interface TaskStateRepository extends JpaRepository<TaskStateEntity, UUID> {

    /** История задачи — по возрастанию {@code seq} (design.md §5.3, AC-03). */
    List<TaskStateEntity> findByTaskIdOrderBySeqAsc(UUID taskId);

    /** Текущее состояние — запись с {@code max(seq)} (design.md §5.3, FR-03, AC-04). */
    Optional<TaskStateEntity> findFirstByTaskIdOrderBySeqDesc(UUID taskId);

    /**
     * Существует ли запись состояния задачи, порождённая событием с данным
     * {@code sourceEventId} (дедупликация при повторной доставке, ADR-004, TASK-008).
     */
    boolean existsByTaskIdAndSourceEventId(UUID taskId, String sourceEventId);

    /**
     * Последнее состояние по набору задач — один запрос на всю страницу,
     * без N+1 (design.md §4.3, §6.2, ADR-001).
     *
     * <p>Запись — максимальный {@code seq} на задачу; {@code UNIQUE (task_id, seq)}
     * (ADR-006) гарантирует ровно одну запись на задачу.
     *
     * @param taskIds набор id задач (≤ размера страницы)
     * @return последние состояния задач набора
     */
    @Query("""
            select ts from net.tyt.process.model.jpa.TaskStateEntity ts
            where ts.task.id in :taskIds
              and ts.seq = (select max(ts2.seq)
                            from net.tyt.process.model.jpa.TaskStateEntity ts2
                            where ts2.task.id = ts.task.id)
            """)
    List<TaskStateEntity> findLatestByTaskIdIn(@Param("taskIds") Collection<UUID> taskIds);
}
