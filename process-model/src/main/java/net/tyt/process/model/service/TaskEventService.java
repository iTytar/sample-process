package net.tyt.process.model.service;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

import net.tyt.process.model.TaskProperties;
import net.tyt.process.model.exception.TaskNotFoundException;
import net.tyt.process.model.repository.TaskRepository;
import net.tyt.process.model.repository.TaskStateRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Применение события движка к задаче (TASK-008, ADR-004/005/007, DEC-001/
 * DEC-003/DEC-010).
 *
 * <p>Публичный контракт: {@link #applyProcessEvent(UUID, String, String, String)}.
 * Записывает <b>append-only</b> запись состояния задачи (история, ADR-006
 * TASK-002), порождённую событием движка:
 * <ul>
 *   <li>дедупликация по {@code (task_id, sourceEventId)} — повторная доставка
 *       (at-least-once Kafka) не создаёт дубля (ADR-004);</li>
 *   <li>{@code seq = max(seq) + 1} — корректный порядок истории (AC-04);</li>
 *   <li>текст состояния: {@code COMPLETED}/{@code TASK_COMPLETED} → переходное
 *       {@code undefinedState} («НЕ ОПРЕДЕЛЕНО», AC-09); иначе
 *       {@code eventStateMapping.getOrDefault(eventType, eventType)}
 *       (ADR-005: default — имя {@code eventType}, DEC-001);</li>
 *   <li>резервная запись {@code processInstanceId} на задачу, если он ещё
 *       {@code null} (ADR-007, AC-08 — защита от «висящего» незапущенного
 *       процесса при потере синхронной обратной связи); {@code processKey} из
 *       события недоступен → остаётся {@code null}.</li>
 * </ul>
 * В одной транзакции: проверка задачи + проверка дубля + append атомарно.
 * Конфликт {@code UNIQUE (task_id, seq)} при параллельности пробрасывается
 * ({@code DataIntegrityViolationException}) — см. ограничение ADR-004 §6.1.
 *
 * <p>Системное время — через инжектируемый {@link Clock} (ADR-003 TASK-002).
 *
 * <p><b>Debug-логирование (ADR-008, §9.1):</b> DEBUG-лог применения события
 * (прошлое → новое состояние, {@code seq}, {@code sourceEventId}) и
 * дедупликации (повтор {@code sourceEventId} → skip). По умолчанию DEBUG
 * выключен (наследует INFO); поля — идентификаторы/состояния, без PII (NFR-04).
 */
@Service
public class TaskEventService {

    private static final Logger log = LoggerFactory.getLogger(TaskEventService.class);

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
     * @param taskId           id доменной задачи (из {@code data.businessKey}
     *                         или резервной корреляции по {@code processInstanceId})
     * @param eventType        {@code data.eventType} (напр. {@code STARTED},
     *                         {@code COMPLETED}, {@code PROCESS_COMPLETED})
     * @param eventId          {@code CloudEvent.id} — ключ дедупликации (nullable
     *                         у внешних, но движок публикует всегда непустой)
     * @param processInstanceId {@code data.processInstanceId} — резервная запись
     *                         на задачу, если он ещё {@code null} (ADR-007)
     * @return DTO новой (или уже существующей при дедупликации) записи состояния
     * @throws TaskNotFoundException если задача не существует (→ обработчик
     *                               потребителя: пропуск + ack)
     */
    @Transactional
    public net.tyt.process.model.dto.TaskState applyProcessEvent(
            UUID taskId, String eventType, String eventId, String processInstanceId) {
        net.tyt.process.model.domain.Task task = taskRepository.findById(taskId)
                .orElseThrow(() -> new TaskNotFoundException(taskId));

        Optional<net.tyt.process.model.domain.TaskState> previous =
                stateRepository.findFirstByTaskIdOrderBySeqDesc(taskId);

        // Дедупликация: повторная доставка того же события не создаёт дубль (ADR-004).
        if (eventId != null && stateRepository.existsByTaskIdAndSourceEventId(taskId, eventId)) {
            log.debug("Событие уже обработано (дедупликация): taskId={}, eventType={}, "
                    + "sourceEventId={} → skip", taskId, eventType, eventId);
            return previous
                    .map(net.tyt.process.model.domain.TaskState::toDto)
                    .orElseThrow(() -> new IllegalStateException(
                            "История состояний задачи пуста: " + taskId));
        }

        // ADR-005 + AC-09: COMPLETED/TASK_COMPLETED → переходное «НЕ ОПРЕДЕЛЕНО»;
        // иначе state = eventStateMapping.getOrDefault(eventType, eventType).
        String stateText = stateTextFor(eventType);
        String previousState = previous.map(net.tyt.process.model.domain.TaskState::getState)
                .orElse(null);
        Long nextSeq = previous
                .map(net.tyt.process.model.domain.TaskState::getSeq)
                .orElse(0L) + 1L;
        net.tyt.process.model.domain.TaskState saved = stateRepository.save(
                new net.tyt.process.model.domain.TaskState(
                        task, stateText, clock.instant(), nextSeq, eventId));

        // Резервная синхронизация processInstanceId (ADR-007, AC-08): если
        // синхронная обратная связь не дошла, потребитель сам записывает
        // идентификатор — защита AC-08 от «висящего» незапущенного процесса.
        if (task.getProcessInstanceId() == null && processInstanceId != null
                && !processInstanceId.isBlank()) {
            task.setProcessInstanceId(processInstanceId);
            log.debug("Резервная запись processInstanceId на задачу: taskId={}, "
                    + "processInstanceId={}", taskId, processInstanceId);
        }

        log.debug("Применено событие: taskId={}, eventType={}, sourceEventId={}, "
                + "seq={}, processInstanceId={}, state='{}'→'{}'",
                taskId, eventType, eventId, nextSeq, processInstanceId,
                previousState, stateText);
        return saved.toDto();
    }

    /**
     * Текст состояния по типу события: {@code COMPLETED}/{@code TASK_COMPLETED} →
     * переходное {@code undefinedState} (AC-09); иначе
     * {@code eventStateMapping.getOrDefault(eventType, eventType)} (ADR-005).
     */
    private String stateTextFor(String eventType) {
        if ("COMPLETED".equals(eventType) || "TASK_COMPLETED".equals(eventType)) {
            return taskProperties.getTask().getUndefinedState();
        }
        return taskProperties.getTask().getEventStateMapping()
                .getOrDefault(eventType, eventType);
    }
}
