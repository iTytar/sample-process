package net.tyt.process.model.repository;

import net.tyt.process.model.domain.TaskStateHistory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Репозиторий истории состояний (design.md §5.4). */
public interface TaskStateHistoryRepository extends JpaRepository<TaskStateHistory, Long> {

    /** История задачи в хронологическом порядке (design.md §5.3, AC-03). */
    List<TaskStateHistory> findByTaskIdOrderByStartedAtAscIdAsc(UUID taskId);

    /** Текущее состояние — последняя запись (design.md §5.3, FR-03). */
    Optional<TaskStateHistory> findFirstByTaskIdOrderByStartedAtDescIdDesc(UUID taskId);
}
