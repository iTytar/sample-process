package net.tyt.process.engine.service;

import java.util.List;

import net.tyt.process.engine.dto.ProcessStep;
import net.tyt.process.engine.exception.ActiveStepNotFoundException;
import net.tyt.process.engine.exception.ProcessInstanceNotFoundException;
import org.camunda.bpm.engine.RuntimeService;
import org.camunda.bpm.engine.TaskService;
import org.camunda.bpm.engine.task.Task;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Единая точка «закончить шаг» (TASK-012, ADR-005 рев. 2, DEC-005/DEC-008):
 * Kafka-консьюмер и REST-эндпоинт — тонкие адаптеры, вызывающие этот сервис
 * (одна семантика, одна идемпотентность, один набор тестов).
 *
 * <p>Алгоритм (ADR-005 рев. 2):
 * <ol>
 *   <li>валидация: blank {@code processInstanceId} / {@code step == null} /
 *       blank {@code step.id} → {@link IllegalArgumentException} (→ 400 в REST);</li>
 *   <li>активный инстанс ({@link RuntimeService}) → нет →
 *       {@link ProcessInstanceNotFoundException} (→ 404);</li>
 *   <li>первый активный ожидающий шаг по {@code taskDefinitionKey = step.id}
 *       (детерминированная сортировка по id задачи) → пусто →
 *       {@link ActiveStepNotFoundException} (→ 404);</li>
 *   <li>мягкая сверка {@code step.name} с именем найденной задачи: mismatch →
 *       WARN-лог, завершение <b>не блокируется</b> (design §5.3);</li>
 *   <li>{@code taskService.complete(taskId)}; INFO-лог
 *       «Шаг завершён: processInstanceId=..., stepId=..., stepName=...»
 *       ({@code comment} — DEBUG).</li>
 * </ol>
 *
 * <p>Транзакционная граница — {@code taskService.complete()} (своя транзакция
 * движка); app-уровневый {@code @Transactional} не вводится (design §8).
 */
@Service
public class StepCompletionService {

    private static final Logger log = LoggerFactory.getLogger(StepCompletionService.class);

    private final RuntimeService runtimeService;
    private final TaskService taskService;

    public StepCompletionService(RuntimeService runtimeService, TaskService taskService) {
        this.runtimeService = runtimeService;
        this.taskService = taskService;
    }

    /**
     * Завершает первый активный ожидающий шаг с {@code step.id} в инстансе
     * {@code processInstanceId} (см. класс-комментарий).
     *
     * @param processInstanceId идентификатор активного инстанса процесса
     * @param step              шаг: {@code id} — activity id / {@code taskDefinitionKey}
     *                          (ключ корреляции), {@code name} — опционален
     * @param comment           опциональный комментарий (логи — DEBUG, не персистится)
     * @throws IllegalArgumentException    blank {@code processInstanceId} / {@code step == null}
     *                                    / blank {@code step.id} (→ 400)
     * @throws ProcessInstanceNotFoundException нет активного инстанса (→ 404)
     * @throws ActiveStepNotFoundException    инстанс активен, но активного шага с
     *                                        {@code step.id} нет (→ 404)
     */
    public void completeStep(String processInstanceId, ProcessStep step, String comment) {
        if (processInstanceId == null || processInstanceId.isBlank()) {
            throw new IllegalArgumentException("processInstanceId не может быть пустым");
        }
        if (step == null) {
            throw new IllegalArgumentException("Шаг не может быть пустым");
        }
        if (step.id() == null || step.id().isBlank()) {
            throw new IllegalArgumentException("id шага не может быть пустым");
        }

        boolean instanceActive = runtimeService.createProcessInstanceQuery()
                .processInstanceId(processInstanceId)
                .count() > 0;
        if (!instanceActive) {
            throw new ProcessInstanceNotFoundException(processInstanceId);
        }

        // Корреляция по id шага (activity id = taskDefinitionKey, DEC-008 п.2);
        // «первый активный» — детерминированная сортировка по id задачи (R2).
        List<Task> tasks = taskService.createTaskQuery()
                .processInstanceId(processInstanceId)
                .taskDefinitionKey(step.id())
                .orderByTaskId()
                .asc()
                .list();
        if (tasks.isEmpty()) {
            throw new ActiveStepNotFoundException(processInstanceId, step.id());
        }
        Task task = tasks.get(0);

        // Мягкая сверка имени (design §5.3): mismatch — только диагностика (WARN),
        // завершение не блокируется; узел без label (task.name == null) — не сверяется.
        if (step.name() != null && !step.name().isBlank()
                && task.getName() != null && !step.name().equals(task.getName())) {
            log.warn("mismatch name: передано {}, у задачи {}", step.name(), task.getName());
        }

        taskService.complete(task.getId());
        log.info("Шаг завершён: processInstanceId={}, stepId={}, stepName={}",
                processInstanceId, step.id(), step.name());
        if (comment != null && !comment.isBlank()) {
            log.debug("Комментарий завершения шага: {}", comment);
        }
    }
}
