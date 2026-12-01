package net.tyt.process.model.repository;

import net.tyt.process.model.domain.TaskState;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Репозиторий записей состояний задачи (design.md §5.4). */
public interface TaskStateRepository extends JpaRepository<TaskState, UUID> {

    /** История задачи — по возрастанию {@code seq} (design.md §5.3, AC-03). */
    List<TaskState> findByTaskIdOrderBySeqAsc(UUID taskId);

    /** Текущее состояние — запись с {@code max(seq)} (design.md §5.3, FR-03, AC-04). */
    Optional<TaskState> findFirstByTaskIdOrderBySeqDesc(UUID taskId);
}
