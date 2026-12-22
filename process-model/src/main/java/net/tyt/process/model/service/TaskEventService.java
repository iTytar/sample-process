package net.tyt.process.model.service;

import java.time.Clock;
import java.time.Instant;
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
 * DEC-003/DEC-010; ревизия round-03 — DEC-015, ADR-014; <b>TASK-013,
 * ADR-006 §3 — новая state-машина {@code ProcessStep{id, name}}</b> +
 * трекер активных шагов, ADR-002).
 *
 * <p>Публичный контракт: {@link #applyProcessEvent(UUID, String, String, String,
 * String, String)}. Записывает <b>append-only</b> запись состояния задачи
 * (история, ADR-006 TASK-002), порождённую событием движка:
 * <ul>
 *   <li>дедупликация по {@code (task_id, sourceEventId)} — повторная доставка
 *       (at-least-once Kafka) не создаёт дубля: <b>early return до записей
 *       трекера и до append состояния</b> (счётчик и история не дублируются,
 *       NFR-06, ADR-002);</li>
 *   <li>защита терминального состояния (TASK-013 round-02, DEC-009): если
 *       процесс задачи уже завершён (последняя запись истории —
 *       {@code stateId == "completed"}), node-level {@code COMPLETED} (и
 *       повторная доставка {@code PROCESS_COMPLETED} с новым
 *       {@code sourceEventId}) — <b>no-op</b>: без записи в трекер и без
 *       append в историю (в духе дедуп-early-return) — «ЗАВЕРШЕНО» не
 *       затирается «НЕ ОПРЕДЕЛЕНО» при reorder/ретрансляции;</li>
 *   <li>{@code seq = max(seq) + 1} — корректный порядок истории (AC-04);</li>
 *   <li>состояние — <b>единый тип {@code ProcessStep{id, name}}</b>
 *       (ADR-006 §3, таблица): {@code STARTED} (node, непустой key) →
 *       {@code {key, taskName ?? "! " + key}}; {@code COMPLETED} (node,
 *       непустой key) → первый остаточный активный шаг (трекер,
 *       {@code startedAt ASC}) либо {@code {undefined, «НЕ ОПРЕДЕЛЕНО»}};
 *       {@code PROCESS_COMPLETED} → {@code {completed, «ЗАВЕРШЕНО»}};
 *       прочие ({@code TASK_*} и т.п.) → {@code {unknown, "! " + key}};</li>
 *   <li>операции трекера ({@link ProcessStepService}) — в той же транзакции,
 *       что и append состояния; guards: blank {@code pi} → трекер не трогает;</li>
 *   <li>резервная запись {@code processInstanceId} на задачу, если он ещё
 *       {@code null} (ADR-007, AC-08 — защита от «висящего» незапущенного
 *       процесса при потере синхронной обратной связи); {@code processKey} из
 *       события недоступен → остаётся {@code null}.</li>
 * </ul>
 * В одной транзакции: проверка задачи + проверка дубля + трекер + append
 * атомарно. Конфликт {@code UNIQUE (task_id, seq)} при параллельности
 * пробрасывается ({@code DataIntegrityViolationException}) — см. ограничение
 * ADR-004 §6.1.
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
    private final ProcessStepService processStepService;
    private final Clock clock;

    public TaskEventService(TaskRepository taskRepository,
                            TaskStateRepository stateRepository,
                            ProcessStepService processStepService,
                            Clock clock) {
        this.taskRepository = taskRepository;
        this.stateRepository = stateRepository;
        this.processStepService = processStepService;
        this.clock = clock;
    }

    /**
     * Применяет событие движка к задаче: записывает состояние (append-only),
     * идемпотентно по {@code eventId}.
     *
     * <p><b>Обратная совместимость (ревизия round-03, DEC-015/ADR-014):</b>
     * существующий 5-аргументный вызов делегирует каноническому с {@code taskName =
     * null} (события без имени шага; для них применяется fallback
     * {@code "! " + taskDefinitionKey}).
     *
     * @param taskId           id доменной задачи (из {@code data.businessKey}
     *                         или резервной корреляции по {@code processInstanceId})
     * @param eventType        {@code data.eventType} (напр. {@code STARTED},
     *                         {@code COMPLETED}, {@code PROCESS_COMPLETED})
     * @param eventId          {@code CloudEvent.id} — ключ дедупликации (nullable
     *                         у внешних, но движок публикует всегда непустой)
     * @param processInstanceId {@code data.processInstanceId} — резервная запись
     *                         на задачу, если он ещё {@code null} (ADR-007)
     * @param taskDefinitionKey {@code data.taskDefinitionKey} — id шага (activity
     *                         id); {@code null} на process-уровневом
     *                         {@code PROCESS_COMPLETED}
     * @return DTO новой (или уже существующей при дедупликации) записи состояния
     * @throws TaskNotFoundException если задача не существует (→ обработчик
     *                               потребителя: пропуск + ack)
     */
    @Transactional
    public net.tyt.process.model.domain.TaskState applyProcessEvent(
            UUID taskId, String eventType, String eventId, String processInstanceId,
            String taskDefinitionKey) {
        return applyProcessEvent(taskId, eventType, eventId, processInstanceId,
                taskDefinitionKey, null);
    }

    /**
     * Применяет событие движка к задаче: записывает состояние
     * {@code ProcessStep} (append-only, ADR-006 §3) и обновляет трекер
     * активных шагов (ADR-002) — в одной транзакции; идемпотентно по
     * {@code eventId} (канонический, TASK-010 — принимает {@code taskName}).
     *
     * <p>Порядок операций (ADR-002 «Взаимодействие с состоянием»):
     * {@code STARTED} → {@code recordStarted} → append;
     * {@code COMPLETED} → {@code recordCompleted} → чтение остаточного шага
     * (та же транзакция) → append; {@code PROCESS_COMPLETED} →
     * {@code clearProcess} → append. Дедупликация — early return <b>до</b>
     * всех записей. Терминальный guard (DEC-009 round-02): {@code COMPLETED}
     * / повторный {@code PROCESS_COMPLETED} после применения
     * {@code PROCESS_COMPLETED} (последнее состояние —
     * {@code stateId == "completed"}) → no-op <b>до</b> всех записей —
     * «ЗАВЕРШЕНО» не затирается «НЕ ОПРЕДЕЛЕНО».
     *
     * @param taskId           id доменной задачи (из {@code data.businessKey}
     *                         или резервной корреляции по {@code processInstanceId})
     * @param eventType        {@code data.eventType} (напр. {@code STARTED},
     *                         {@code COMPLETED}, {@code PROCESS_COMPLETED})
     * @param eventId          {@code CloudEvent.id} — ключ дедупликации (nullable
     *                         у внешних, но движок публикует всегда непустой)
     * @param processInstanceId {@code data.processInstanceId} — резервная запись
     *                         на задачу, если он ещё {@code null} (ADR-007);
     *                         blank → трекер не трогает (guard)
     * @param taskDefinitionKey {@code data.taskDefinitionKey} — id шага;
     *                         {@code null} на process-уровневом
     *                         {@code PROCESS_COMPLETED}
     * @param taskName         {@code data.taskName} — имя BPMN-узла (node-level,
     *                         TASK-010); {@code null}/пусто для старых событий
     *                         и task-/process-уровня
     * @return DTO новой (или уже существующей при дедупликации) записи состояния
     * @throws TaskNotFoundException если задача не существует (→ обработчик
     *                               потребителя: пропуск + ack)
     */
    @Transactional
    public net.tyt.process.model.domain.TaskState applyProcessEvent(
            UUID taskId, String eventType, String eventId, String processInstanceId,
            String taskDefinitionKey, String taskName) {
        net.tyt.process.model.jpa.TaskEntity task = taskRepository.findById(taskId)
                .orElseThrow(() -> new TaskNotFoundException(taskId));

        Optional<net.tyt.process.model.jpa.TaskStateEntity> previous =
                stateRepository.findFirstByTaskIdOrderBySeqDesc(taskId);

        // Дедупликация (ADR-004): повторная доставка того же события — early
        // return ДО записей трекера и ДО append состояния (NFR-06, ADR-002):
        // активный счётчик и история не дублируются.
        if (eventId != null && stateRepository.existsByTaskIdAndSourceEventId(taskId, eventId)) {
            log.debug("Событие уже обработано (дедупликация): taskId={}, eventType={}, "
                    + "sourceEventId={} → skip", taskId, eventType, eventId);
            return previous
                    .map(net.tyt.process.model.jpa.TaskStateEntity::toDomain)
                    .orElseThrow(() -> new IllegalStateException(
                            "История состояний задачи пуста: " + taskId));
        }

        // Защита терминального состояния (TASK-013 round-02, DEC-009): если процесс
        // задачи уже завершён (последняя запись истории — stateId == "completed",
        // запись {@code PROCESS_COMPLETED}), node-level COMPLETED, пришедший ПОСЛЕ
        // него (reorder между партициями / ретрансляция с новым eventId), НЕ
        // затирает {completed, «ЗАВЕРШЕНО»} → no-op: без записи в трекер и без
        // append в историю (в духе дедуп-early-return выше). Обоснование маркера:
        // при применении PROCESS_COMPLETED уже выполнен clearProcess(pi) — трекер
        // инстанса очищен, остаточного активного шага по этому pi быть не может
        // (задача ↔ процесс 1:1); «последнее состояние == completed» — устойчивый
        // в рамках транзакции маркер завершённости без новой сущности
        // (append-only история, NFR-06). То же правило — для повторной доставки
        // PROCESS_COMPLETED с новым sourceEventId (терминальное состояние
        // не дублируется в истории).
        if (previous.isPresent()
                && TaskProperties.STATE_ID_COMPLETED.equals(previous.get().getStateId())
                && ("COMPLETED".equals(eventType) || "PROCESS_COMPLETED".equals(eventType))) {
            log.debug("Событие пропущено — процесс уже завершён (терминальное состояние "
                            + "не затирается): taskId={}, eventType={}, sourceEventId={}",
                    taskId, eventType, eventId);
            return previous.get().toDomain();
        }

        // Новая state-машина (TASK-013, ADR-006 §3): состояние — ProcessStep
        // {id, name}; для in-process-состояний id = activity id, для
        // не-шаговых — системные id (TaskProperties.STATE_ID_*).
        StateTransition transition = transitionFor(eventType, processInstanceId,
                taskDefinitionKey, taskName, clock.instant());

        Long nextSeq = previous
                .map(net.tyt.process.model.jpa.TaskStateEntity::getSeq)
                .orElse(0L) + 1L;
        net.tyt.process.model.jpa.TaskStateEntity saved = stateRepository.save(
                new net.tyt.process.model.jpa.TaskStateEntity(
                        task, transition.stateId(), transition.stateName(),
                        clock.instant(), nextSeq, eventId));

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
                        + "seq={}, processInstanceId={}, taskDefinitionKey={}, "
                        + "taskName={}, state='{}'→'{}' (id '{}'→'{}')",
                taskId, eventType, eventId, nextSeq, processInstanceId, taskDefinitionKey,
                taskName,
                previous.map(net.tyt.process.model.jpa.TaskStateEntity::getState).orElse(null),
                transition.stateName(),
                previous.map(net.tyt.process.model.jpa.TaskStateEntity::getStateId).orElse(null),
                transition.stateId());
        return saved.toDomain();
    }

    /**
     * Переход state-машины (ADR-006 §3): вычисляет новое состояние
     * {@code ProcessStep} и выполняет операцию трекера <b>до</b> возврата
     * (та же транзакция, порядок ADR-002):
     * <ol>
     *   <li>{@code STARTED} (node, непустой key): {@code recordStarted(pi, key,
     *       taskName, now)} → {@code {key, taskName ?? "! " + key}};</li>
     *   <li>{@code COMPLETED} (node, непустой key): {@code recordCompleted(pi, key)}
     *       → первый остаточный активный шаг ({@code startedAt ASC}):
     *       {@code {stepId, stepName ?? "! " + stepId}}; иначе
     *       {@code {undefined, «НЕ ОПРЕДЕЛЕНО»}};</li>
     *   <li>{@code COMPLETED} без key: {@code {undefined, «НЕ ОПРЕДЕЛЕНО»}}
     *       (трекер не трогает — key для записи нет);</li>
     *   <li>{@code PROCESS_COMPLETED}: {@code clearProcess(pi)} →
     *       {@code {completed, «ЗАВЕРШЕНО»}};</li>
     *   <li>прочие ({@code TASK_*}/ {@code STARTED} без key): трекер не меняет →
     *       {@code {unknown, "! " + key}}.</li>
     * </ol>
     * Guards: blank {@code pi} → трекер не трогает (guard здесь и
     * в {@link ProcessStepService}).
     */
    private StateTransition transitionFor(String eventType, String processInstanceId,
                                           String taskDefinitionKey, String taskName,
                                           Instant now) {
        boolean keyPresent = taskDefinitionKey != null && !taskDefinitionKey.isBlank();
        boolean piPresent = processInstanceId != null && !processInstanceId.isBlank();
        if ("STARTED".equals(eventType) && keyPresent) {
            // guard: blank pi → трекер не трогает (ADR-006 §3)
            if (piPresent) {
                processStepService.recordStarted(processInstanceId, taskDefinitionKey,
                        taskName, now);
            }
            String stateName = (taskName != null && !taskName.isBlank())
                    ? truncateState(taskName) : "! " + taskDefinitionKey;
            return new StateTransition(taskDefinitionKey, stateName);
        }
        if ("COMPLETED".equals(eventType)) {
            if (keyPresent) {
                Optional<net.tyt.process.model.domain.ProcessStepTracker> remaining =
                        Optional.empty();
                if (piPresent) {
                    // порядок ADR-002: сначала recordCompleted, затем чтение
                    // остаточного шага (та же транзакция)
                    processStepService.recordCompleted(processInstanceId,
                            taskDefinitionKey);
                    remaining = processStepService.firstActiveStep(processInstanceId);
                }
                if (remaining.isPresent()) {
                    // остаточный активный шаг (DEC-005: состояние = текущий
                    // ожидающий шаг; суперседирует «COMPLETED → НЕ ОПРЕДЕЛЕНО
                    // всегда» для in-process, DEC-020 TASK-008)
                    net.tyt.process.model.domain.ProcessStepTracker step = remaining.get();
                    String stateName = step.stepName() != null
                            ? truncateState(step.stepName())
                            : "! " + step.stepId();
                    return new StateTransition(step.stepId(), stateName);
                }
                return new StateTransition(TaskProperties.STATE_ID_UNDEFINED,
                        "НЕ ОПРЕДЕЛЕНО");
            }
            return new StateTransition(TaskProperties.STATE_ID_UNDEFINED,
                    "НЕ ОПРЕДЕЛЕНО");
        }
        if ("PROCESS_COMPLETED".equals(eventType)) {
            // guard: blank pi → трекер не трогает (ADR-006 §3)
            if (piPresent) {
                processStepService.clearProcess(processInstanceId);
            }
            return new StateTransition(TaskProperties.STATE_ID_COMPLETED, "ЗАВЕРШЕНО");
        }
        return new StateTransition(TaskProperties.STATE_ID_UNKNOWN,
                "! " + taskDefinitionKey);
    }

    /** Переход state-машины: id + name нового состояния (ADR-006 §3). */
    private record StateTransition(String stateId, String stateName) {
    }

    /**
     * Ограничение длины name состояния (колонка {@code task_state.state},
     * length=100, DEC-005): имя BPMN-узла может превышать лимит → обрезаем
     * до 100 символов, чтобы не нарушить контракт БД. Пограничный случай,
     * архитектурно задокументирован (design.md §11.4, риск 3).
     */
    private String truncateState(String state) {
        return state.length() > 100 ? state.substring(0, 100) : state;
    }
}
