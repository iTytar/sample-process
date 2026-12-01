package net.tyt.process.model.repository;

import net.tyt.process.model.domain.Task;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/** Репозиторий задач (design.md §5.4). */
public interface TaskRepository extends JpaRepository<Task, UUID> {
}
