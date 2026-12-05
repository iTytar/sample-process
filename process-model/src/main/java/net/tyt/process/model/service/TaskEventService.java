package net.tyt.process.model.service;

import java.time.Clock;
import java.util.UUID;

import net.tyt.process.model.TaskProperties;
import net.tyt.process.model.exception.TaskNotFoundException;
import net.tyt.process.model.repository.TaskRepository;
import net.tyt.process.model.repository.TaskStateRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Применение события движка к задаче (TASK-008, ADR-004/005, DEC-001/DEC-003).
 *
 * <p>Публичный контракт: {@link #applyProcessEvent(UUID, String, String)}.
 * Записывает <b>append-only</b> запись состояния задачи (история, ADR-006
 * TASK-002), порождённую событием движка:
 * <ul>
 *   <li>дедупликация по {@code (task_id, sourceEventId)} — повторная доставка
 *       (at-least-once Kafka) не создаёт дубля (ADR-004);</li>
 *   <li>{@code seq = max(seq) + 1} — корректный порядок истории (AC-04);</li>
 *   <li>текст состояния = {@code eventStateMapping.getOrDefault(eventType, eventType)}
 *       (ADR-005: default — имя {@code eventType}, DEC-001).</li>
 * </ul>
 * В одной транзакции: проверка задачи + проверка дубля + append атомарно.
 * Конфликт {@code UNIQUE (task_id, seq)} при параллельности пробрасывается
 * ({@code DataIntegrityViolationException}) — см. ограничение ADR-004 §6.1.
 *
 * <p>Системное время — через инжектируемый {@link Clock} (ADR-003 TASK-002).
 */
@Service
public class TaskEventService {

    private final TaskRepository taskRepository;
    private final TaskStateRepository stateRepository;
    private final TaskProperties taskProperties;
    private final Clock clock;

    public TaskEventService(TaskRepository taskRepository,
                            TaskStateRepository stateRepository,
                            TaskProperties taskProperties,
                            Clock clock) {
        this.taskRepository = taskRepository;
        this.stateRepository = stateRepository;
        this.taskProperties = taskProperties;
        this.clock = clock;
    }

    /**
     * Применяет событие движка к задаче: записывает состояние (append-only),
     * идемпотентно по {@code eventId}.
     *
     * @param taskId   id доменной задачи (из {@code data.businessKey})
     * @param eventType {@code data.eventType} (напр. {@code STARTED},
     *                 {@code PROCESS_COMPLETED})
     * @param eventId  {@code CloudEvent.id} — ключ дедупликации (nullable у
     *                 внешних, но движок публикует всегда непустой)
     * @return DTO новой (или уже существующей при дедупликации) записи состояния
     * @throws TaskNotFoundException если задача не существует (→ обработчик
     *                               потребителя: пропуск + ack)
     */
    @Transactional
    public net.tyt.process.model.dto.TaskState applyProcessEvent(
            UUID taskId, String eventType, String eventId) {
        net.tyt.process.model.domain.Task task = taskRepository.findById(taskId)
                .orElseThrow(() -> new TaskNotFoundException(taskId));

        // Дедупликация: повторная доставка того же события не создаёт дубль (ADR-004).
        if (eventId != null && stateRepository.existsByTaskIdAndSourceEventId(taskId, eventId)) {
            return stateRepository.findFirstByTaskIdOrderBySeqDesc(taskId)
                    .map(net.tyt.process.model.domain.TaskState::toDto)
                    .orElseThrow(() -> new IllegalStateException(
                            "История состояний задачи пуста: " + taskId));
        }

        // ADR-005: state = eventStateMapping.getOrDefault(eventType, eventType).
        String stateText = taskProperties.getTask().getEventStateMapping()
                .getOrDefault(eventType, eventType);
        Long nextSeq = stateRepository.findFirstByTaskIdOrderBySeqDesc(taskId)
                .map(net.tyt.process.model.domain.TaskState::getSeq)
                .orElse(0L) + 1L;
        net.tyt.process.model.domain.TaskState saved = stateRepository.save(
                new net.tyt.process.model.domain.TaskState(
                        task, stateText, clock.instant(), nextSeq, eventId));
        return saved.toDto();
    }
}
