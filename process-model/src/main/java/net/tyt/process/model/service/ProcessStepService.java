package net.tyt.process.model.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import net.tyt.process.model.domain.ProcessStepTracker;
import net.tyt.process.model.jpa.ProcessStepEntity;
import net.tyt.process.model.repository.ProcessStepRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Операции трекера активных шагов процесса (TASK-013, ADR-002 рев. 2).
 *
 * <p>{@code @Transactional} REQUIRED: вызывается из транзакции
 * {@code TaskEventService.applyProcessEvent} (одна транзакция: трекер +
 * append состояния, ADR-002/ADR-006) и при самоисцелении клика
 * (write-транзакция, ADR-003). Guards: blank {@code pi}/{@code stepId}
 * → no-op.
 */
@Service
public class ProcessStepService {

    private static final Logger log = LoggerFactory.getLogger(ProcessStepService.class);

    /** Лимит колонки {@code process_step.step_name} (length=255). */
    private static final int STEP_NAME_LENGTH = 255;

    private final ProcessStepRepository repository;
    private final Clock clock;

    public ProcessStepService(ProcessStepRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /**
     * {@code STARTED} (node-level): строка есть → атомарный
     * {@code activeCount + 1} + последнее имя + {@code updatedAt};
     * нет → insert ({@code activeCount = 1}, {@code startedAt = now}).
     * Unique-конфликт при параллельном insert → повтор как инкремент
     * (ADR-002).
     */
    @Transactional
    public void recordStarted(String processInstanceId, String stepId,
                              String stepName, Instant now) {
        if (processInstanceId == null || processInstanceId.isBlank()
                || stepId == null || stepId.isBlank()) {
            log.debug("ProcessStepService.recordStarted: blank pi/stepId → no-op");
            return;
        }
        String name = (stepName == null || stepName.isBlank())
                ? null : truncateStepName(stepName);
        Optional<ProcessStepEntity> existing =
                repository.findByProcessInstanceIdAndStepId(processInstanceId, stepId);
        if (existing.isPresent()) {
            repository.incrementActiveCount(processInstanceId, stepId, name, now);
            log.debug("ProcessStepEntity: инкремент: pi={}, stepId={}, stepName={}",
                    processInstanceId, stepId, name);
            return;
        }
        try {
            repository.save(new ProcessStepEntity(processInstanceId, stepId, name, now));
            log.debug("ProcessStepEntity: insert: pi={}, stepId={}, stepName={}",
                    processInstanceId, stepId, name);
        } catch (DataIntegrityViolationException e) {
            // unique-конфликт (параллельный insert той же строки) → инкремент (ADR-002)
            log.debug("ProcessStepEntity: unique-конфликт при insert → инкремент: "
                    + "pi={}, stepId={}", processInstanceId, stepId);
            repository.incrementActiveCount(processInstanceId, stepId, name, now);
        }
    }

    /**
     * {@code COMPLETED} (node-level): атомарный {@code activeCount - 1}
     * (с условием {@code activeCount > 0}); счётчик упал до 0 → строка
     * удаляется; строки нет → no-op + DEBUG (out-of-order «COMPLETED раньше
     * STARTED», риск R3 — сближение при следующем {@code STARTED}).
     */
    @Transactional
    public void recordCompleted(String processInstanceId, String stepId) {
        if (processInstanceId == null || processInstanceId.isBlank()
                || stepId == null || stepId.isBlank()) {
            log.debug("ProcessStepService.recordCompleted: blank pi/stepId → no-op");
            return;
        }
        Optional<ProcessStepEntity> existing =
                repository.findByProcessInstanceIdAndStepId(processInstanceId, stepId);
        if (existing.isEmpty()) {
            log.debug("ProcessStepEntity: строки нет для COMPLETED → no-op: "
                    + "pi={}, stepId={}", processInstanceId, stepId);
            return;
        }
        repository.decrementActiveCount(processInstanceId, stepId, clock.instant());
        // декремент атомен (bulk JPQL): читаем фактический счётчик после него
        Optional<ProcessStepEntity> after =
                repository.findByProcessInstanceIdAndStepId(processInstanceId, stepId);
        if (after.isPresent() && after.get().getActiveCount() <= 0) {
            repository.deleteByProcessInstanceIdAndStepId(processInstanceId, stepId);
            log.debug("ProcessStepEntity: activeCount → 0, строка удалена: "
                    + "pi={}, stepId={}", processInstanceId, stepId);
        }
    }

    /**
     * {@code PROCESS_COMPLETED}: удалить все строки инстанса (идемпотентно).
     */
    @Transactional
    public void clearProcess(String processInstanceId) {
        if (processInstanceId == null || processInstanceId.isBlank()) {
            log.debug("ProcessStepService.clearProcess: blank pi → no-op");
            return;
        }
        repository.deleteAllByProcessInstanceId(processInstanceId);
        log.debug("ProcessStepEntity: трекер инстанса очищен: pi={}", processInstanceId);
    }

    /**
     * Удаление одной строки шага — самоисцеление по 404 движка «нет шага с
     * {@code stepId}» (ADR-003, design §8): модель не знает шага, но движок
     * говорит, что его уже завершили.
     */
    @Transactional
    public void removeStep(String processInstanceId, String stepId) {
        if (processInstanceId == null || processInstanceId.isBlank()
                || stepId == null || stepId.isBlank()) {
            log.debug("ProcessStepService.removeStep: blank pi/stepId → no-op");
            return;
        }
        repository.deleteByProcessInstanceIdAndStepId(processInstanceId, stepId);
        log.warn("ProcessStepEntity: самоисцеление — строка шага удалена по 404 движка: "
                + "pi={}, stepId={}", processInstanceId, stepId);
    }

    /**
     * Первый активный шаг инстанса по порядку старта ({@code startedAt ASC},
     * ADR-005) — цель клика (ADR-003) и «остаточный» шаг после
     * {@code COMPLETED} (ADR-006 §3). Blank {@code pi} → пусто.
     */
    @Transactional(readOnly = true)
    public Optional<ProcessStepTracker> firstActiveStep(String processInstanceId) {
        if (processInstanceId == null || processInstanceId.isBlank()) {
            return Optional.empty();
        }
        return repository.findFirstByProcessInstanceIdOrderByStartedAtAscIdAsc(
                processInstanceId)
                .map(ProcessStepEntity::toDomain);
    }

    /** Ограничение длины {@code stepName} (колонка length=255). */
    private String truncateStepName(String stepName) {
        return stepName.length() > STEP_NAME_LENGTH
                ? stepName.substring(0, STEP_NAME_LENGTH) : stepName;
    }
}
