package net.tyt.process.model.service;

import java.util.Optional;
import java.util.UUID;

import net.tyt.process.common.engine.EngineOutcome;
import net.tyt.process.model.client.ProcessEngineClient;
import net.tyt.process.model.domain.ProcessStepTracker;
import net.tyt.process.model.domain.Task;
import net.tyt.process.model.exception.EngineResponseException;
import net.tyt.process.model.exception.EngineUnavailableException;
import net.tyt.process.model.exception.TaskHasNoActiveStepException;
import net.tyt.process.model.exception.TaskNotFoundException;
import net.tyt.process.model.exception.TaskNotInProcessException;
import net.tyt.process.model.repository.TaskRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Оркестрация клика «завершить текущий шаг процесса задачи» (TASK-013,
 * ADR-003/ADR-005, endpoint {@code POST /api/v1/tasks/{id}/complete-step}).
 *
 * <p>Последовательность (ADR-003):
 * <ol>
 *   <li>задача: нет → {@link TaskNotFoundException} (404);</li>
 *   <li>{@code processInstanceId == null} → 409
 *       {@link TaskNotInProcessException};</li>
 *   <li>первый активный шаг трекера ({@code startedAt ASC}, ADR-005);
 *       пусто → 409 {@link TaskHasNoActiveStepException};</li>
 *   <li>REST-вызов движку через {@link ProcessEngineClient}
 *       ({@code POST /api/v1/processes/{pi}/steps/complete}, ADR-001);</li>
 *   <li>маппинг исходов: {@code OK} → 200 {@link Task};
 *       {@code INSTANCE_NOT_FOUND} → самоисцеление
 *       {@code deleteAllByProcessInstanceId(pi)} + 409;
 *       {@code STEP_NOT_FOUND} → самоисцеление
 *       {@code deleteByProcessInstanceIdAndStepId(pi, stepId)} + 409;
 *       {@code ENGINE_ERROR} → 502; {@code UNAVAILABLE} → 503.</li>
 * </ol>
 *
 * <p>Транзакционные границы (design §6): чтение — только
 * readOnly-запросы репозитория/сервиса; <b>HTTP-вызов движка — вне
 * БД-транзакции</b>; самоисцеление — отдельная write-транзакция
 * ({@link ProcessStepService}, {@code @Transactional} REQUIRED).
 * Состояние задачи самоисцелением <b>не правится</b> (append-only, ADR-003) —
 * актуализируется событиями движка, которые приходят за тем же действием.
 */
@Service
public class CompleteStepService {

    private static final Logger log = LoggerFactory.getLogger(CompleteStepService.class);

    private final TaskRepository taskRepository;
    private final ProcessStepService processStepService;
    private final ProcessEngineClient processEngineClient;

    public CompleteStepService(TaskRepository taskRepository,
                               ProcessStepService processStepService,
                               ProcessEngineClient processEngineClient) {
        this.taskRepository = taskRepository;
        this.processStepService = processStepService;
        this.processEngineClient = processEngineClient;
    }

    /**
     * Завершает текущий активный шаг процесса задачи у движка.
     *
     * @param taskId id задачи (UUID из пути)
     * @return DTO задачи (200)
     * @throws TaskNotFoundException        если задача не найдена (→ 404)
     * @throws TaskNotInProcessException    если у задачи нет процесса (→ 409)
     * @throws TaskHasNoActiveStepException если активного шага нет (→ 409),
     *                                      вкл. после самоисцеления по 404
     * @throws EngineResponseException      прочие 4xx/5xx движка (→ 502)
     * @throws EngineUnavailableException   движок недоступен (→ 503)
     */
    public Task completeStep(UUID taskId) {
        // 1–2. задача + guard процесса (readOnly-чтение, вне явной транзакции)
        net.tyt.process.model.jpa.TaskEntity task = taskRepository.findById(taskId)
                .orElseThrow(() -> new TaskNotFoundException(taskId));
        String pi = task.getProcessInstanceId();
        if (pi == null) {
            throw new TaskNotInProcessException(taskId);
        }

        // 3. цель клика — первый активный шаг по startedAt ASC (ADR-005)
        Optional<ProcessStepTracker> step = processStepService.firstActiveStep(pi);
        if (step.isEmpty()) {
            log.warn("Активный шаг не найден в трекере: taskId={}, pi={}", taskId, pi);
            throw new TaskHasNoActiveStepException(taskId);
        }
        ProcessStepTracker target = step.get();

        // 4. REST-вызов движку — вне БД-транзакции (design §6)
        EngineOutcome outcome =
                processEngineClient.completeStep(pi, target.stepId(), target.stepName());

        // 5. маппинг исходов + самоисцеление трекера по 404 (design §8)
        switch (outcome.kind()) {
            case OK -> {
                log.info("Шаг процесса завершён по клику: taskId={}, pi={}, "
                        + "stepId={}", taskId, pi, target.stepId());
                // pi != null (guard выше) → acknoledged = false по ADR-006 §4
                // (state.id == "initial" && processInstanceId == null)
                return task.toDomain().withAcknoledged(false);
            }
            case INSTANCE_NOT_FOUND -> {
                // инстанса нет — очищаем весь трекер инстанса (write-транзакция)
                processStepService.clearProcess(pi);
                log.warn("Самоисцеление: трекер инстанса очищен (404 «нет инстанса»): "
                        + "taskId={}, pi={}", taskId, pi);
                throw new TaskHasNoActiveStepException(
                        "Процесс уже завершён или удалён: " + pi);
            }
            case STEP_NOT_FOUND -> {
                // шага с id нет — удаляем только целевую строку (R10: безопасный
                // вариант для нераспознанного 404, write-транзакция)
                processStepService.removeStep(pi, target.stepId());
                log.warn("Самоисцеление: строка шага удалена (404 «нет шага с id»): "
                        + "taskId={}, pi={}, stepId={}", taskId, pi, target.stepId());
                throw new TaskHasNoActiveStepException("Шаг уже завершён: " + pi);
            }
            case ENGINE_ERROR -> {
                throw new EngineResponseException(outcome.httpStatus());
            }
            case UNAVAILABLE -> {
                throw new EngineUnavailableException();
            }
        }
        throw new IllegalStateException(
                "Непредусмотренный исход вызова движка: " + outcome.kind());
    }
}
