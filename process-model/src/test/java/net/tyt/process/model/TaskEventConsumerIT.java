package net.tyt.process.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import net.tyt.process.model.domain.Urgency;
import net.tyt.process.common.event.CloudEvent;
import net.tyt.process.common.event.TaskEventPayload;
import net.tyt.process.model.kafka.TaskEventConsumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.slf4j.LoggerFactory;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * End-to-end сценарий AC-04 (TASK-008, ADR-004/005/009, DEC-001/DEC-003/DEC-012/DEC-014;
 * ревизия round-03 — DEC-015/ADR-014): статус задачи проставляется <b>из события
 * движка</b> через Kafka-потребитель {@code process-model} (topic {@code task-events},
 * embedded-брокер) и корреляцию по {@code data.businessKey} (== id задачи).
 *
 * <p>Так как {@code process-engine} и {@code process-model} — отдельные
 * Spring Boot-приложения в отдельных Maven-модулях, сквозной сценарий AC-04
 * воспроизводится публикацией в topic {@code task-events} тех же
 * structured-CloudEvents, которые публикует движок (зеркальный контракт
 * {@code event.CloudEvent}/{@code event.TaskEventPayload}). Проверяется:
 * <ul>
 *   <li>задача создаётся в состоянии «СОЗДАНА» ({@code state = {initial,
 *       «СОЗДАНА»}} — TASK-013/ADR-006: состояние — объект
 *       {@code {id, name}}); <b>состояние задачи — явный маппинг по типу
 *       события</b> (ADR-009 + ревизия round-03, DEC-015/ADR-014; TASK-013/
 *       ADR-006 §3): {@code PROCESS_COMPLETED} → <b>«ЗАВЕРШЕНО»</b> (DEC-019/020 —
 *       всегда); {@code COMPLETED} → <b>остаточный активный шаг</b> (DEC-005,
 *       TASK-013), либо <b>«НЕ ОПРЕДЕЛЕНО»</b>, если активных шагов не осталось
 *       (DEC-020 для одиночной цепочки — без изменений); прочие промежуточные
 *       ({@code STARTED}/{@code TASK_*}) → {@code taskName} при непустом (только
 *       для {@code STARTED}), при пустом/{@code null} + {@code taskDefinitionKey}
 *       → <b>{@code "! " + taskDefinitionKey}</b> (DEC-020-a); <b>источник
 *       {@code taskStatus} удалён</b> (DEC-015 — состояние определяется именем
 *       шага {@code taskName});</li>
 *   <li>демо-цепочка {@code STARTED → COMPLETED → PROCESS_COMPLETED} с
 *       {@code taskName} — состояние <b>«Sample auto task (demo)» →
 *       «НЕ ОПРЕДЕЛЕНО» → «ЗАВЕРШЕНО»</b>; {@code sourceEventId} не выводится в
 *       DTO (NFR-05);</li>
 *   <li><b>read-compat (ADR-014):</b> старое событие с лишним полем
 *       {@code data.taskStatus} десериализуется корректно (Jackson игнорирует
 *       неизвестный ключ) — {@code taskStatus} не влияет на состояние, состояние
 *       определяется {@code taskName};</li>
 *   <li>корреляция по {@code businessKey} (только задача с совпавшим id
 *       обновляется) + <b>резервная ветка по {@code processInstanceId}</b>
 *       (ADR-007 §5.3), когда {@code businessKey} не разрешил задачу;</li>
 *   <li><b>резервная запись {@code processInstanceId}</b> на задачу, если он
 *       ещё {@code null} (ADR-007 §5.5, AC-08); {@code processKey} при этом
 *       остаётся {@code null} (в событии его нет);</li>
 *   <li>дедупликация по {@code sourceEventId} (повторная публикация события не
 *       создаёт дубль записи состояния).</li>
 * </ul>
 *
 * <p>Файловый H2 во временном каталоге ({@code @DynamicPropertySource}); топик —
 * {@code task-events} (@EmbeddedKafka, {@code auto-offset-reset=earliest}).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EmbeddedKafka(partitions = 1, topics = "task-events")
class TaskEventConsumerIT {

    private static final String TOPIC = "task-events";
    private static final Duration AWAIT_TIMEOUT = Duration.ofSeconds(20);
    private static final String TASK_DEFINITION_KEY = "sampleTask";
    private static final String COMPLETED_STATE = "ЗАВЕРШЕНО";
    /** Имя BPMN-узла {@code sampleTask} (демо, TASK-010) — {@code data.taskName}. */
    private static final String SAMPLE_TASK_NAME = "Sample auto task (demo)";
    /** Текст состояния для node-level {@code COMPLETED} (DEC-020, ADR-012). */
    private static final String COMPLETED_NODE_STATE = "НЕ ОПРЕДЕЛЕНО";
    /**
     * Имя userTask «Шаг 3» (моделлер-добавленный узел, DEC-009/DEC-010, ADR-013) —
     * как в {@code global-node-events-process.bpmn} ({@code userStep3}). Используется
     * для подтверждения фактической цепочки «дошёл ли процесс до шага 3» (DEC-014.2):
     * имя шага должно попасть и в INFO-лог, и в {@code TaskState.state} на node-level
     * {@code STARTED}.
     */
    private static final String STEP3_NAME = "Шаг 3";
    private static final String STEP3_KEY = "userStep3";

    @TempDir
    static Path itDir;

    @LocalServerPort
    int port;

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    private HttpClient http;

    @BeforeEach
    void setUp() {
        this.http = HttpClient.newHttpClient();
    }

    @DynamicPropertySource
    static void itDatasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",
                () -> "jdbc:h2:file:" + itDir.resolve("it").resolve("tasks") + ";DB_CLOSE_DELAY=-1");
    }

    /**
     * AC-03 (TASK-010, DEC-004 + DEC-006 — вариант B, ADR-012; ревизия round-03 —
     * ADR-014): node-level {@code STARTED} с непустым {@code data.taskName} → текст
     * состояния {@code TaskState.state} == <b>имя шага</b> ({@code taskName}) вместо
     * удалённого {@code taskStatus}. Проверяем сквозное применение имени шага.
     */
    @Test
    void consumerUsesTaskNameAsStateForNodeLevelStarted() throws Exception {
        UUID taskId = createTask("Имя шага (STARTED)", Urgency.MEDIUM);
        String pi = UUID.randomUUID().toString();

        publishTaskName("tn-started-1", pi, taskId, "STARTED", true,
                TASK_DEFINITION_KEY, SAMPLE_TASK_NAME);

        awaitState(taskId, SAMPLE_TASK_NAME);
        assertHistoryState(getHistory(taskId), 1, SAMPLE_TASK_NAME);
    }

    /**
     * DEC-014 (пункт 1) + DEC-014 (пункт 2): лог-фикс и фактическая цепочка.
     * Публикуется node-level {@code STARTED} от userTask «Шаг 3» (имя узла из
     * {@code global-node-events-process.bpmn}, {@code userStep3}) — как его шлёт
     * движок при входе в узел (глобальная публикация, ADR-013). Проверяется:
     * <ul>
     *   <li><b>лог-фикс (DEC-014.1):</b> INFO-строка «Применено событие движка»
     *       содержит {@code taskName=Шаг 3} (а не только идентификаторы) — через
     *       перехват лога {@code ListAppender};</li>
     *   <li><b>фактическая цепочка (DEC-014.2):</b> {@code TaskState.state ==
     *       "Шаг 3"} — имя step-3 попадает в состояние, а не «НЕ ОПРЕДЕЛЕНО»
     *       («НЕ ОПРЕДЕЛЕНО» остаётся только после node-{@code COMPLETED}).
     * </li>
     * </ul>
     */
    @Test
    void consumerInfologCarriesTaskNameAndReachesStep3() throws Exception {
        UUID taskId = createTask("Шаг 3 (лог + цепочка)", Urgency.LOW);
        String pi = UUID.randomUUID().toString();

        Logger logger = (Logger) LoggerFactory.getLogger(TaskEventConsumer.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            publishTaskName("step3-started-1", pi, taskId, "STARTED", true,
                    STEP3_KEY, STEP3_NAME);

            // (б) фактическая цепочка: процесс дошёл до шага 3, имя попало в state
            awaitState(taskId, STEP3_NAME);
            assertHistoryState(getHistory(taskId), 1, STEP3_NAME);

            // (а) лог-фикс: INFO «Применено событие движка» несёт taskName
            awaitInfoLogContainsTaskName(appender, STEP3_NAME);
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    /**
     * DEC-014 (пункт 1) — лог-фикс для node-level {@code COMPLETED}: INFO-строка
     * «Применено событие движка» несёт {@code taskName} даже для {@code COMPLETED},
     * хотя в {@code state} имя шага по-прежнему <b>не</b> подставляется
     * (вариант B, DEC-006 — «НЕ ОПРЕДЕЛЕНО»). Проверяем, что имя шага выводится
     * в читаемый INFO-лог и на завершении узла.
     */
    @Test
    void consumerInfoLogCarriesTaskNameForNodeCompleted() throws Exception {
        UUID taskId = createTask("Шаг 3 (COMPLETED лог)", Urgency.LOW);
        String pi = UUID.randomUUID().toString();

        Logger logger = (Logger) LoggerFactory.getLogger(TaskEventConsumer.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            publishTaskName("step3-completed-1", pi, taskId, "COMPLETED", true,
                    STEP3_KEY, STEP3_NAME);

            // состояние по COMPLETED остаётся «НЕ ОПРЕДЕЛЕНО» (DEC-006, вариант B)
            awaitState(taskId, COMPLETED_NODE_STATE);
            // но INFO-лог всё равно несёт имя шага (DEC-014.1)
            awaitInfoLogContainsTaskName(appender, STEP3_NAME);
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    /**
     * DEC-006 (вариант B, ADR-012): node-level {@code COMPLETED} с непустым
     * {@code data.taskName} → состояние <b>«НЕ ОПРЕДЕЛЕНО»</b> — имя шага
     * <b>не</b> подставляется (DEC-020 сохраняется). AC-03/AC-05, обратная
     * совместимость с IT TASK-008.
     */
    @Test
    void consumerIgnoresTaskNameForNodeLevelCompleted() throws Exception {
        UUID taskId = createTask("Завершение узла", Urgency.LOW);
        String pi = UUID.randomUUID().toString();

        publishTaskName("tn-completed-1", pi, taskId, "COMPLETED", true,
                TASK_DEFINITION_KEY, SAMPLE_TASK_NAME);

        awaitState(taskId, COMPLETED_NODE_STATE);
        assertHistoryState(getHistory(taskId), 1, COMPLETED_NODE_STATE);
    }

    /**
     * DEC-020-a / DEC-006 (вариант B, ревизия round-03 — ADR-014): node-level
     * {@code STARTED} с <b>пустым</b> {@code taskName} (blank) → имя шага не
     * применяется → состояние <b>{@code "! " + taskDefinitionKey}</b> (источника
     * {@code taskStatus} больше нет).
     */
    @Test
    void consumerFallsBackToDefinitionKeyWhenTaskNameBlank() throws Exception {
        UUID taskId = createTask("Пустое имя (STARTED)", Urgency.LOW);
        String pi = UUID.randomUUID().toString();

        publishTaskName("tn-blank-1", pi, taskId, "STARTED", true,
                TASK_DEFINITION_KEY, "   ");

        awaitState(taskId, "! " + TASK_DEFINITION_KEY);
        assertHistoryState(getHistory(taskId), 1, "! " + TASK_DEFINITION_KEY);
    }

    /**
     * Старое событие без {@code taskName} на node-level {@code STARTED} →
     * {@code taskName = null} → <b>{@code "! " + taskDefinitionKey}</b> (обратная
     * совместимость со старым контрактом, AC-05, NFR-03; источника {@code taskStatus}
     * нет — ADR-014).
     */
    @Test
    void consumerOldEventWithoutTaskNameFallsBackToDefinitionKey() throws Exception {
        UUID taskId = createTask("Старое событие (без taskName)", Urgency.LOW);
        String pi = UUID.randomUUID().toString();

        publishWithoutTaskName("old-1", pi, taskId, "STARTED", true, TASK_DEFINITION_KEY);

        awaitState(taskId, "! " + TASK_DEFINITION_KEY);
        assertHistoryState(getHistory(taskId), 1, "! " + TASK_DEFINITION_KEY);
    }

    /**
     * <b>Read-compat (ADR-014 §«Обратная совместимость»):</b> старое событие,
     * пришедшее с дополнительным полем {@code data.taskStatus} (в контракте от
     * DEC-013/ADR-009), десериализуется корректно — Jackson игнорирует неизвестный
     * ключ {@code taskStatus}, {@code taskName} извлекается и применяется. Это
     * подтверждает, что удаление поля {@code taskStatus} из рекорда не ломает чтение
     * старых событий (AC-05, NFR-03, DEC-016).
     */
    @Test
    void consumerReadCompatibleWithLegacyTaskStatusField() throws Exception {
        UUID taskId = createTask("Read-compat taskStatus", Urgency.LOW);
        String pi = UUID.randomUUID().toString();

        // Старое событие: непустой taskName + лишнее поле data.taskStatus
        publishRawWithTaskStatus("legacy-1", pi, taskId, "STARTED", true,
                TASK_DEFINITION_KEY, SAMPLE_TASK_NAME, "На согласовании");

        // taskStatus игнорируется; состояние определяется taskName
        awaitState(taskId, SAMPLE_TASK_NAME);
        assertHistoryState(getHistory(taskId), 1, SAMPLE_TASK_NAME);

        // Вариант: старое событие БЕЗ taskName, но с taskStatus → taskStatus НЕ читается,
        // применяется fallback "! <key>" (источник taskStatus удалён).
        UUID taskId2 = createTask("Read-compat без имени", Urgency.LOW);
        String pi2 = UUID.randomUUID().toString();
        publishRawWithTaskStatus("legacy-2", pi2, taskId2, "STARTED", true,
                TASK_DEFINITION_KEY, null, "На согласовании");
        awaitState(taskId2, "! " + TASK_DEFINITION_KEY);
        assertHistoryState(getHistory(taskId2), 1, "! " + TASK_DEFINITION_KEY);
    }

    /**
     * AC-04/AC-09 (основной сценарий, ревизия 5 + ревизия round-03 — DEC-020/ADR-014):
     * задача «СОЗДАНА»; применяется демо-цепочка событий
     * (STARTED → COMPLETED → PROCESS_COMPLETED) с {@code businessKey} == id задачи и
     * {@code taskName} (источник состояния — имя шага, DEC-015). Состояние по каждому
     * событию — <b>явный маппинг по типу события</b> (ADR-014): {@code STARTED} →
     * «Sample auto task (demo)» ({@code taskName}), {@code COMPLETED} →
     * «НЕ ОПРЕДЕЛЕНО», {@code PROCESS_COMPLETED} → «ЗАВЕРШЕНО». История содержит
     * 4 записи (СОЗДАНА + 3 события) в корректном порядке; {@code sourceEventId}
     * не выводится в DTO.
     */
    @Test
    void consumerAppliesProcessEventsUpToCompletedState() throws Exception {
        UUID taskId = createTask("Сквозной сценарий", Urgency.MEDIUM);

        // Начальное состояние «СОЗДАНА» (seq=1)
        assertState(taskId, "СОЗДАНА", 1L);

        String pi = UUID.randomUUID().toString();
        publishTaskName("started-1", pi, taskId, "STARTED", true,
                TASK_DEFINITION_KEY, SAMPLE_TASK_NAME);
        publishTaskName("completed-1", pi, taskId, "COMPLETED", true,
                TASK_DEFINITION_KEY, SAMPLE_TASK_NAME);
        publishWithoutTaskName("process-completed-1", pi, taskId, "PROCESS_COMPLETED", true, null);

        // Ждём применения всех 4 записей (СОЗДАНА + STARTED + COMPLETED +
        // PROCESS_COMPLETED): seq == 4L. Ожидание по seq остаётся наиболее надёжным
        // (устраняет race condition, DEC-018).
        awaitSeq(taskId, 4L);
        JsonNode current = getState(taskId);
        assertThat(current.get("seq").asLong()).isEqualTo(4L);
        // sourceEventId не выводится в DTO (NFR-05)
        assertThat(current.has("sourceEventId")).isFalse();

        // История — корректный порядок и содержимое (ADR-014):
        // СОЗДАНА → «Sample auto task (demo)» (STARTED) → «НЕ ОПРЕДЕЛЕНО» (COMPLETED) →
        // «ЗАВЕРШЕНО» (PROCESS_COMPLETED).
        JsonNode history = getHistory(taskId);
        assertThat(history.size()).isEqualTo(4);
        assertHistoryState(history, 0, "СОЗДАНА");
        assertHistoryState(history, 1, SAMPLE_TASK_NAME);
        assertHistoryState(history, 2, COMPLETED_NODE_STATE);
        assertHistoryState(history, 3, COMPLETED_STATE);
        // sourceEventId не выводится ни в одной записи истории (NFR-05)
        for (JsonNode record : history) {
            assertThat(record.has("sourceEventId")).isFalse();
        }

        // Резервная запись processInstanceId (ADR-007 §5.5): задача не была
        // привязана эндпоинтом, потребитель записал инстанс из события (AC-08).
        JsonNode task = getTask(taskId);
        assertThat(task.get("processInstanceId").asText()).isEqualTo(pi);
        // processKey из события недоступен → null (ADR-007 §5.5)
        assertThat(task.get("processKey").isNull()).isTrue();
    }

    /**
     * DEC-015 / ADR-014: для task-уровневых событий ({@code TASK_CREATED}/
     * {@code TASK_COMPLETED}) имя шага отсутствует (DEC-003) → состояние
     * <b>{@code "! " + taskDefinitionKey}</b> (источник {@code taskStatus} удалён;
     * раньше текст был {@code taskStatus}). Это ожидаемое следствие удаления
     * {@code taskStatus}.
     */
    @Test
    void consumerUsesDefinitionKeyFallbackForTaskLevelEvents() throws Exception {
        UUID taskId = createTask("Task-level fallback", Urgency.MEDIUM);
        String pi = UUID.randomUUID().toString();

        publishTaskName("task-created-1", pi, taskId, "TASK_CREATED", false,
                TASK_DEFINITION_KEY, null);

        awaitState(taskId, "! " + TASK_DEFINITION_KEY);
        assertHistoryState(getHistory(taskId), 1, "! " + TASK_DEFINITION_KEY);
    }

    /**
     * AC-09 (ревизия 3 + ревизия round-03, ADR-014): при пустых {@code taskName}
     * и {@code taskDefinitionKey} (процесс-уровневое {@code PROCESS_COMPLETED}) →
     * состояние <b>«ЗАВЕРШЕНО»</b> (не {@code ! null}, не «НЕ ОПРЕДЕЛЕНО»,
     * не сохранять предыдущее).
     */
    @Test
    void consumerUsesCompletedWhenKeyAndTaskNameBlank() throws Exception {
        UUID taskId = createTask("Завершено", Urgency.LOW);
        String pi = UUID.randomUUID().toString();

        // process-уровневое PROCESS_COMPLETED: taskDefinitionKey=null, taskName=null
        publishWithoutTaskName("pc-blank-1", pi, taskId, "PROCESS_COMPLETED", true, null);

        awaitState(taskId, COMPLETED_STATE);
        assertHistoryState(getHistory(taskId), 1, COMPLETED_STATE);
    }

    /**
     * ADR-004: дедупликация по {@code sourceEventId} — повторная публикация того
     * же события не создаёт дубль записи состояния.
     */
    @Test
    void consumerDeduplicatesByIdempotentEventId() throws Exception {
        UUID taskId = createTask("Дедупликация", Urgency.LOW);

        String pi = UUID.randomUUID().toString();
        publishTaskName("dup-event-1", pi, taskId, "STARTED", true,
                TASK_DEFINITION_KEY, SAMPLE_TASK_NAME);
        awaitState(taskId, SAMPLE_TASK_NAME);

        // Повторная доставка того же события (тот же CloudEvent.id)
        publishTaskName("dup-event-1", pi, taskId, "STARTED", true,
                TASK_DEFINITION_KEY, SAMPLE_TASK_NAME);

        // уже применилось — статус не изменился, дубля записи нет
        JsonNode state = getState(taskId);
        assertThat(state.get("seq").asLong()).isEqualTo(2L);
        assertThat(getHistory(taskId).size()).isEqualTo(2);
    }

    /**
     * DEC-003 / ADR-002: корреляция по {@code businessKey} — событие обновляет
     * только задачу с совпавшим id, другие задачи не затрагиваются.
     */
    @Test
    void consumerCorrelatesByBusinessKeyOnly() throws Exception {
        UUID targetId = createTask("Целевая задача", Urgency.HIGH);
        UUID otherId = createTask("Другая задача", Urgency.HIGH);

        String pi = UUID.randomUUID().toString();
        publishTaskName("corr-event-1", pi, targetId, "STARTED", true,
                TASK_DEFINITION_KEY, SAMPLE_TASK_NAME);
        awaitState(targetId, SAMPLE_TASK_NAME);

        // Только целевая задача обновлена
        assertThat(getState(targetId).get("seq").asLong()).isEqualTo(2L);
        assertThat(getState(otherId).get("seq").asLong()).isEqualTo(1L);
        // TASK-013 (ADR-006): state — объект {id, name}; начальное состояние — «СОЗДАНА»
        assertThat(getState(otherId).get("state").get("name").asText()).isEqualTo("СОЗДАНА");
    }

    /**
     * ADR-007 §5.3 (ревизия 2, AC-04): <b>резервная корреляция по
     * {@code processInstanceId}</b>. Событие приходит с {@code businessKey == null}
     * (сценарий §5.6 п.2 — переменная {@code taskId} не попала в слушатель), но
     * у задачи уже записан {@code processInstanceId} (обратная связь
     * {@code POST /api/v1/tasks/{id}/process}, AC-08). Потребитель резолвит задачу
     * по {@code processInstanceId} и применяет событие → статус меняется.
     *
     * <p>Ревизия 3 (DEC-012/DEC-015): привязка эндпоинтом <b>не</b> создаёт запись
     * состояния — состояние остаётся «СОЗДАНА» (seq=1) до первого события.
     */
    @Test
    void consumerUsesReserveCorrelationByProcessInstanceIdWhenBusinessKeyMissing() throws Exception {
        UUID taskId = createTask("Резервная корреляция", Urgency.MEDIUM);
        String pi = UUID.randomUUID().toString();

        // Обратная связь: привязка задачи к инстансу (AC-08) — без записи состояния
        associateProcess(taskId, "sampleProcess", pi);
        assertState(taskId, "СОЗДАНА", 1L);

        // Событие с businessKey == null, но корректным processInstanceId
        publishTaskName("reserve-1", pi, null, "STARTED", true,
                TASK_DEFINITION_KEY, SAMPLE_TASK_NAME);

        // Резервная ветка нашла задачу по processInstanceId → состояние обновилось
        awaitState(taskId, SAMPLE_TASK_NAME);
        assertState(taskId, SAMPLE_TASK_NAME, 2L);
    }

    /**
     * ADR-007 §5.5 (ревизия 2, AC-08): <b>резервная запись {@code processInstanceId}</b>
     * на задачу при первом событии, если синхронная обратная связь не дошла
     * (задача ещё не привязана). {@code processKey} из события недоступен → остаётся
     * {@code null}. После этого {@code acknoledged} у задачи — {@code false}
     * (переименован из {@code launchable}, DEC-006; {@code processInstanceId !=
     * null}), повторный запуск заблокирован (AC-08).
     */
    @Test
    void consumerWritesReserveProcessInstanceIdWhenTaskNotAssociated() throws Exception {
        UUID taskId = createTask("Резервная запись инстанса", Urgency.LOW);
        String pi = UUID.randomUUID().toString();

        publishTaskName("reserve-write-1", pi, taskId, "STARTED", true,
                TASK_DEFINITION_KEY, SAMPLE_TASK_NAME);
        awaitState(taskId, SAMPLE_TASK_NAME);

        JsonNode task = getTask(taskId);
        assertThat(task.get("processInstanceId").asText()).isEqualTo(pi);
        assertThat(task.get("processKey").isNull()).isTrue();
        // резервно записанный инстанс → задача перестаёт быть запускаемой (AC-08);
        // флаг переименован launchable → acknoledged (DEC-006, TASK-013)
        assertThat(task.get("acknoledged").asBoolean()).isFalse();
    }

    /**
     * TASK-013 (ADR-006 §3, tasks.md T-07): node-level {@code STARTED} →
     * {@code state.id == taskDefinitionKey} (activity id), {@code state.name} —
     * имя шага. Идентификатор шага — клик-сигнал кликабельности (DEC-005 п.3):
     * id не-системный + pi != null → UI рендерит состояние кликабельным.
     */
    @Test
    void startedEventCarriesTaskDefinitionKeyAsStateId() throws Exception {
        UUID taskId = createTask("state.id == taskDefinitionKey", Urgency.LOW);
        String pi = UUID.randomUUID().toString();

        publishTaskName("sid-started-1", pi, taskId, "STARTED", true,
                TASK_DEFINITION_KEY, SAMPLE_TASK_NAME);

        awaitState(taskId, SAMPLE_TASK_NAME);
        JsonNode state = getState(taskId);
        assertThat(state.get("state").get("id").asText())
                .as("id состояния — taskDefinitionKey события (ADR-006 §3)")
                .isEqualTo(TASK_DEFINITION_KEY);
        assertThat(state.get("state").get("name").asText()).isEqualTo(SAMPLE_TASK_NAME);
        // резервная запись pi (ADR-007 §5.5) — клик-сигнал полон: pi + не-системный id
        assertThat(getTask(taskId).get("processInstanceId").asText()).isEqualTo(pi);
    }

    /**
     * TASK-013 (DEC-005, новая семантика COMPLETED, tasks.md T-07): при
     * параллельных ветках {@code COMPLETED} одной ветки → состояние =
     * <b>остаточный активный шаг</b> ({@code state.id} — id оставшегося шага),
     * а не «НЕ ОПРЕДЕЛЕНО» (суперсидирует DEC-020 для in-process-состояний).
     */
    @Test
    void completedWithRemainingBranchKeepsRemainingStepAsState() throws Exception {
        UUID taskId = createTask("COMPLETED при остаточной ветке", Urgency.LOW);
        String pi = UUID.randomUUID().toString();

        // две параллельные ветки: A раньше, B позже
        publishTaskName("br-1", pi, taskId, "STARTED", true, "stepA", "Шаг А");
        awaitState(taskId, "Шаг А");
        publishTaskName("br-2", pi, taskId, "STARTED", true, "stepB", "Шаг Б");
        awaitState(taskId, "Шаг Б");
        assertThat(getState(taskId).get("state").get("id").asText()).isEqualTo("stepB");

        // завершение ветки A: остаточный шаг — B
        publishTaskName("br-3", pi, taskId, "COMPLETED", true, "stepA", "Шаг А");
        // имя «Шаг Б» совпадает с предыдущей записью → ждём по seq (4 = СОЗДАНА
        // + STARTED(A) + STARTED(B) + COMPLETED(A))
        awaitSeq(taskId, 4L);
        JsonNode state = getState(taskId).get("state");
        assertThat(state.get("id").asText())
                .as("остаточный активный шаг (DEC-005)").isEqualTo("stepB");
        assertThat(state.get("name").asText()).isEqualTo("Шаг Б");
        // история append-only: запись COMPLETED(A) добавлена, старая не переписана
        JsonNode history = getHistory(taskId);
        assertThat(history.size()).isEqualTo(4);
        assertHistoryState(history, 3, "Шаг Б");
    }

    /**
     * TASK-013 round-02 (DEC-009, терминальный guard, design §5.3): node-level
     * {@code COMPLETED}, пришедший <b>после</b> {@code PROCESS_COMPLETED}
     * (ретрансляция с <b>новым</b> CloudEvent.id — дедупликация по
     * {@code sourceEventId} не применима), НЕ затирает
     * {@code {completed, «ЗАВЕРШЕНО»}}: no-op — состояние и история не
     * меняются (seq не растёт, дубль/«НЕ ОПРЕДЕЛЕНО» в историю не пишется).
     */
    @Test
    void completedRedeliveryWithNewEventIdAfterProcessCompletedIsNoOp() throws Exception {
        UUID taskId = createTask("DEC-009: guard — COMPLETED после завершения", Urgency.LOW);
        String pi = UUID.randomUUID().toString();

        // демо-цепочка до «ЗАВЕРШЕНО»: СОЗДАНА → STARTED → COMPLETED → PROCESS_COMPLETED
        publishTaskName("dec009-started", pi, taskId, "STARTED", true,
                TASK_DEFINITION_KEY, SAMPLE_TASK_NAME);
        publishTaskName("dec009-completed", pi, taskId, "COMPLETED", true,
                TASK_DEFINITION_KEY, SAMPLE_TASK_NAME);
        publishWithoutTaskName("dec009-process-completed", pi, taskId, "PROCESS_COMPLETED",
                true, null);
        awaitSeq(taskId, 4L);
        JsonNode current = getState(taskId);
        assertThat(current.get("state").get("id").asText()).isEqualTo("completed");
        assertThat(current.get("state").get("name").asText()).isEqualTo(COMPLETED_STATE);
        assertThat(getHistory(taskId).size()).isEqualTo(4);

        // Ретрансляция COMPLETED с НОВЫМ eventId (имитация reorder/ретрансляции:
        // дедуп по sourceEventId не срабатывает — ловит терминальный guard).
        publishTaskName("dec009-completed-redelivery-new-event-id", pi, taskId, "COMPLETED",
                true, TASK_DEFINITION_KEY, SAMPLE_TASK_NAME);

        // Окно «тишины»: потребитель успевает обработать событие; без фикса оно
        // append'ило бы {undefined, «НЕ ОПРЕДЕЛЕНО»} (seq=5).
        awaitQuietWindow();

        JsonNode after = getState(taskId);
        assertThat(after.get("seq").asLong())
                .as("no-op: seq не растёт (в историю ничего не дописано)").isEqualTo(4L);
        assertThat(after.get("state").get("id").asText())
                .as("терминальное состояние не затирается").isEqualTo("completed");
        assertThat(after.get("state").get("name").asText()).isEqualTo(COMPLETED_STATE);
        JsonNode history = getHistory(taskId);
        assertThat(history.size())
                .as("no-op: дубля записи в append-only истории нет").isEqualTo(4);
        assertHistoryState(history, 3, COMPLETED_STATE);
    }

    /**
     * TASK-013 round-02 (DEC-009, терминальный guard, design §5.3): повторная
     * доставка {@code PROCESS_COMPLETED} с <b>новым</b> CloudEvent.id после
     * завершения — тоже no-op: «ЗАВЕРШЕНО» не дублируется в истории,
     * {@code clearProcess} повторно не применяется (seq и история не меняются).
     */
    @Test
    void processCompletedRedeliveryWithNewEventIdIsNoOp() throws Exception {
        UUID taskId = createTask("DEC-009: guard — повторный PROCESS_COMPLETED", Urgency.LOW);
        String pi = UUID.randomUUID().toString();

        publishTaskName("dec009pc-started", pi, taskId, "STARTED", true,
                TASK_DEFINITION_KEY, SAMPLE_TASK_NAME);
        publishTaskName("dec009pc-completed", pi, taskId, "COMPLETED", true,
                TASK_DEFINITION_KEY, SAMPLE_TASK_NAME);
        publishWithoutTaskName("dec009pc-process-completed", pi, taskId, "PROCESS_COMPLETED",
                true, null);
        awaitSeq(taskId, 4L);
        assertThat(getState(taskId).get("state").get("name").asText()).isEqualTo(COMPLETED_STATE);
        assertThat(getHistory(taskId).size()).isEqualTo(4);

        // Повтор PROCESS_COMPLETED с НОВЫМ eventId (не дедуплируется)
        publishWithoutTaskName("dec009pc-process-completed-redelivery-new-event-id", pi, taskId,
                "PROCESS_COMPLETED", true, null);

        awaitQuietWindow();

        JsonNode after = getState(taskId);
        assertThat(after.get("seq").asLong())
                .as("no-op: seq не растёт").isEqualTo(4L);
        assertThat(after.get("state").get("id").asText()).isEqualTo("completed");
        assertThat(after.get("state").get("name").asText()).isEqualTo(COMPLETED_STATE);
        JsonNode history = getHistory(taskId);
        assertThat(history.size())
                .as("no-op: «ЗАВЕРШЕНО» в истории не дублируется").isEqualTo(4);
        assertHistoryState(history, 3, COMPLETED_STATE);
    }

    // ---------------------------------------------------------------
    // Хелперы
    // ---------------------------------------------------------------

    /**
     * Публикует structured-CloudEvents (зеркало контракта движка, ADR-004) с
     * каноническим 7-арг {@link TaskEventPayload} (передаётся {@code taskName};
     * без {@code taskStatus} — ADR-014) и заданным {@code taskDefinitionKey}.
     */
    private void publishTaskName(String eventId, String processInstanceId, UUID businessKey,
                                 String eventType, boolean nodeLevel, String taskDefinitionKey,
                                 String taskName) throws Exception {
        String taskId = nodeLevel ? null : UUID.randomUUID().toString();
        TaskEventPayload data = new TaskEventPayload(
                processInstanceId, taskId, taskDefinitionKey, eventType,
                Instant.now(), businessKey == null ? null : businessKey.toString(), taskName);
        CloudEvent event = new CloudEvent(
                "1.0", eventId, "process-engine",
                "net.tyt.process.task." + typeSuffix(eventType),
                processInstanceId + ":" + (taskDefinitionKey == null ? "null" : taskDefinitionKey),
                Instant.now(), "application/json", data);
        kafkaTemplate.send(TOPIC, objectMapper.writeValueAsString(event)).get();
    }

    /**
     * Публикует structured-CloudEvents через обратно-совместимый 6-арг конструктор
     * ({@code taskName = null}) — имитация старого события без поля {@code taskName}.
     */
    private void publishWithoutTaskName(String eventId, String processInstanceId, UUID businessKey,
                                        String eventType, boolean nodeLevel, String taskDefinitionKey)
            throws Exception {
        String taskId = nodeLevel ? null : UUID.randomUUID().toString();
        TaskEventPayload data = new TaskEventPayload(
                processInstanceId, taskId, taskDefinitionKey, eventType,
                Instant.now(), businessKey == null ? null : businessKey.toString());
        CloudEvent event = new CloudEvent(
                "1.0", eventId, "process-engine",
                "net.tyt.process.task." + typeSuffix(eventType),
                processInstanceId + ":" + (taskDefinitionKey == null ? "null" : taskDefinitionKey),
                Instant.now(), "application/json", data);
        kafkaTemplate.send(TOPIC, objectMapper.writeValueAsString(event)).get();
    }

    /**
     * Публикует <b>сырое</b> structured-CloudEvents через {@link Map} с
     * дополнительным полем {@code data.taskStatus} — имитация события старого
     * контракта (DEC-013/ADR-009 до удаления {@code taskStatus}). Проверяет
     * read-compat (ADR-014): потребитель десериализует событие, игнорируя
     * неизвестный ключ {@code taskStatus}.
     */
    private void publishRawWithTaskStatus(String eventId, String processInstanceId, UUID businessKey,
                                          String eventType, boolean nodeLevel, String taskDefinitionKey,
                                          String taskName, String taskStatus) throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("processInstanceId", processInstanceId);
        data.put("taskId", nodeLevel ? null : UUID.randomUUID().toString());
        data.put("taskDefinitionKey", taskDefinitionKey);
        data.put("eventType", eventType);
        data.put("timestamp", Instant.now().toString());
        data.put("businessKey", businessKey == null ? null : businessKey.toString());
        data.put("taskName", taskName);
        data.put("taskStatus", taskStatus); // лишнее поле старого контракта (read-compat)

        Map<String, Object> event = new LinkedHashMap<>();
        event.put("specversion", "1.0");
        event.put("id", eventId);
        event.put("source", "process-engine");
        event.put("type", "net.tyt.process.task." + typeSuffix(eventType));
        event.put("subject", processInstanceId + ":"
                + (taskDefinitionKey == null ? "null" : taskDefinitionKey));
        event.put("time", Instant.now().toString());
        event.put("datacontenttype", "application/json");
        event.put("data", data);

        kafkaTemplate.send(TOPIC, objectMapper.writeValueAsString(event)).get();
    }

    private static String typeSuffix(String eventType) {
        return switch (eventType) {
            case "STARTED" -> "started";
            case "TASK_CREATED" -> "task-created";
            case "TASK_COMPLETED" -> "task-completed";
            case "COMPLETED" -> "completed";
            case "PROCESS_COMPLETED" -> "process-completed";
            default -> eventType.toLowerCase();
        };
    }

    private UUID createTask(String name, Urgency urgency) throws Exception {
        String body = "{\"name\":\"" + name + "\",\"urgency\":\"" + urgency.name()
                + "\",\"assignee\":null}";
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create(base() + "/api/v1/tasks"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response = http.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertThat(response.statusCode()).isEqualTo(201);
        return UUID.fromString(objectMapper.readTree(response.body()).get("id").asText());
    }

    private JsonNode getState(UUID taskId) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create(base() + "/api/v1/tasks/" + taskId + "/state"))
                .GET().build();
        HttpResponse<String> response = http.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertThat(response.statusCode()).isEqualTo(200);
        return objectMapper.readTree(response.body());
    }

    private JsonNode getHistory(UUID taskId) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create(base() + "/api/v1/tasks/" + taskId + "/history"))
                .GET().build();
        HttpResponse<String> response = http.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertThat(response.statusCode()).isEqualTo(200);
        return objectMapper.readTree(response.body());
    }

    /** Читает задачу целиком (GET /api/v1/tasks/{id}) — поля процесса (AC-08/AC-10). */
    private JsonNode getTask(UUID taskId) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create(base() + "/api/v1/tasks/" + taskId))
                .GET().build();
        HttpResponse<String> response = http.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertThat(response.statusCode()).isEqualTo(200);
        return objectMapper.readTree(response.body());
    }

    /**
     * Обратная связь {@code POST /api/v1/tasks/{id}/process} (ADR-007 §4.3):
     * привязывает задачу к инстансу процесса (AC-08). По ревизии 3 (DEC-012/DEC-015)
     * <b>не</b> создаёт запись состояния — состояние до первого события остаётся
     * «СОЗДАНА». Ожидается 200.
     */
    private void associateProcess(UUID taskId, String processKey, String processInstanceId)
            throws Exception {
        String body = "{\"processKey\":\"" + processKey + "\",\"processInstanceId\":\""
                + processInstanceId + "\"}";
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create(base() + "/api/v1/tasks/" + taskId + "/process"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response = http.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertThat(response.statusCode()).isEqualTo(200);
    }

    /**
     * Ассерт текущего состояния задачи. TASK-013 (ADR-006): JSON-поле
     * {@code state} — объект {@code {id, name}} — текст отображения
     * проверяем по {@code state.name} (display-совместимо со старым
     * строковым текстом, ADR-006 §3).
     */
    private void assertState(UUID taskId, String state, long seq) throws Exception {
        JsonNode current = getState(taskId);
        assertThat(current.get("state").get("name").asText())
                .as("текущее состояние задачи (state.name)").isEqualTo(state);
        assertThat(current.get("seq").asLong()).as("seq текущего состояния").isEqualTo(seq);
    }

    /** Ожидание текста отображения состояния ({@code state.name}, TASK-013/ADR-006). */
    private void awaitState(UUID taskId, String expectedStateName) throws Exception {
        long deadline = System.nanoTime() + AWAIT_TIMEOUT.toNanos();
        while (System.nanoTime() < deadline) {
            try {
                JsonNode current = getState(taskId);
                if (expectedStateName.equals(current.get("state").get("name").asText())) {
                    return;
                }
            } catch (Exception ignore) {
                // потребитель ещё не применил событие — повторяем
            }
            Thread.sleep(200);
        }
        JsonNode current = getState(taskId);
        throw new AssertionError("Задача " + taskId + " не достигла состояния "
                + expectedStateName + "; фактически: " + current.get("state"));
    }

    /**
     * Ожидание применения заданного количества записей состояния (по {@code seq}).
     * Полезно, когда несколько событий (демо-цепочка STARTED → COMPLETED →
     * PROCESS_COMPLETED, DEC-016) применяются подряд: {@code seq} — надёжный признак,
     * что <b>все</b> события применены (устраняет race condition, DEC-018).
     */
    private void awaitSeq(UUID taskId, long expectedSeq) throws Exception {
        long deadline = System.nanoTime() + AWAIT_TIMEOUT.toNanos();
        while (System.nanoTime() < deadline) {
            try {
                JsonNode current = getState(taskId);
                if (current.get("seq").asLong() == expectedSeq) {
                    return;
                }
            } catch (Exception ignore) {
                // потребитель ещё не применил событие — повторяем
            }
            Thread.sleep(200);
        }
        JsonNode current = getState(taskId);
        throw new AssertionError("Задача " + taskId + " не достигла seq=" + expectedSeq
                + "; фактически: " + current.get("seq").asLong() + " (state="
                + current.get("state").asText() + ")");
    }

    /**
     * Окно «тишины» для негативных кейсов no-op (DEC-009, round-02): фиксированная
     * пауза, за которую потребитель (одна партиция, встроенный брокер) гарантированно
     * успевает обработать опубликованное событие; далее ассерты проверяют, что
     * состояние/история <b>не изменились</b>. Нет «позитивного» маркера ожидания —
     * no-op не создаёт наблюдаемых записей.
     */
    private static final long QUIET_WINDOW_MS = 5_000;

    private void awaitQuietWindow() throws InterruptedException {
        Thread.sleep(QUIET_WINDOW_MS);
    }

    /** Ассерт записи истории: seq = index+1 и текст отображения {@code state.name}
     *  (TASK-013/ADR-006: state — объект {id, name}). */
    private void assertHistoryState(JsonNode history, int index, String expectedStateName) {
        JsonNode record = history.get(index);
        assertThat(record.get("seq").asLong()).isEqualTo(index + 1L);
        assertThat(record.get("state").get("name").asText()).isEqualTo(expectedStateName);
    }

    /**
     * Ожидание появления в INFO-логе {@link TaskEventConsumer} строки
     * «Применено событие движка», содержащей {@code taskName=<имя>} (DEC-014.1 —
     * лог-фикс). Опрашивает {@code ListAppender} до {@link #AWAIT_TIMEOUT}, т.к.
     * лог пишется асинхронно потоком-потребителем относительно теста, ожидающего
     * состояние через HTTP.
     */
    private void awaitInfoLogContainsTaskName(ListAppender<ILoggingEvent> appender,
                                              String taskName) throws Exception {
        long deadline = System.nanoTime() + AWAIT_TIMEOUT.toNanos();
        while (System.nanoTime() < deadline) {
            boolean found = appender.list.stream()
                    .filter(e -> e.getLevel().toInt() >= Level.INFO.toInt())
                    .map(ILoggingEvent::getFormattedMessage)
                    .anyMatch(msg -> msg.contains("Применено событие движка")
                            && msg.contains("taskName=" + taskName));
            if (found) {
                return;
            }
            Thread.sleep(200);
        }
        throw new AssertionError("INFO-лог «Применено событие движка» не содержит "
                + "taskName=" + taskName);
    }

    private String base() {
        return "http://127.0.0.1:" + port;
    }
}
