package net.tyt.process.model.repository;

import net.tyt.process.model.jpa.ProcessStepEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Репозиторий трекера активных шагов (TASK-013, ADR-002 рев. 2).
 *
 * <p>Обновление {@code activeCount} — атомарными {@code @Modifying} JPQL
 * (защита от lost update при параллельности «HTTP-клик + Kafka-коньюмер»,
 * ADR-002); {@code clearAutomatically} сбрасывает persistence-контекст,
 * чтобы последующее чтение (например, «первый оставшийся» шаг) не брало
 * устаревшую сущность из первого уровня.
 */
public interface ProcessStepRepository extends JpaRepository<ProcessStepEntity, UUID> {

    /**
     * Первый активный шаг инстанса по порядку старта ({@code startedAt ASC},
     * детерминированный tiebreak по {@code id} — ADR-005); используется и для
     * цели клика, и для «остаточного» шага после {@code COMPLETED} (ADR-006).
     */
    Optional<ProcessStepEntity> findFirstByProcessInstanceIdOrderByStartedAtAscIdAsc(
            String processInstanceId);

    /** Строка трекера по {@code (processInstanceId, stepId)}. */
    Optional<ProcessStepEntity> findByProcessInstanceIdAndStepId(String processInstanceId,
                                                           String stepId);

    /**
     * Атомарный инкремент {@code activeCount} (+ последнее имя/время,
     * {@code stepName} — {@code null} допустимо) — {@code STARTED} на
     * существующую строку.
     *
     * @return число обновлённых строк (0, если строки нет)
     */
    @Modifying(clearAutomatically = true)
    @Query("""
            update net.tyt.process.model.jpa.ProcessStepEntity p
               set p.activeCount = p.activeCount + 1,
                   p.stepName = :stepName,
                   p.updatedAt = :updatedAt
             where p.processInstanceId = :pi
               and p.stepId = :stepId
            """)
    int incrementActiveCount(@Param("pi") String pi,
                             @Param("stepId") String stepId,
                             @Param("stepName") String stepName,
                             @Param("updatedAt") Instant updatedAt);

    /**
     * Атомарный декремент {@code activeCount} (с условием {@code activeCount > 0})
     * — {@code COMPLETED} на существующую строку.
     *
     * @return число обновлённых строк (0, если строки нет или счётчик уже 0)
     */
    @Modifying(clearAutomatically = true)
    @Query("""
            update net.tyt.process.model.jpa.ProcessStepEntity p
               set p.activeCount = p.activeCount - 1,
                   p.updatedAt = :updatedAt
             where p.processInstanceId = :pi
               and p.stepId = :stepId
               and p.activeCount > 0
            """)
    int decrementActiveCount(@Param("pi") String pi,
                             @Param("stepId") String stepId,
                             @Param("updatedAt") Instant updatedAt);

    /** Удаление строки шага (идемпотентно; самоисцеление по 404 движка, ADR-003). */
    void deleteByProcessInstanceIdAndStepId(String processInstanceId, String stepId);

    /** Удаление всех строк инстанса (идемпотентно; {@code PROCESS_COMPLETED}/
     *  самоисцеление по 404 «нет инстанса»). */
    void deleteAllByProcessInstanceId(String processInstanceId);
}
