package net.tyt.process.engine.service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import net.tyt.process.engine.exception.InvalidBpmnException;
import org.camunda.bpm.model.bpmn.Bpmn;
import org.camunda.bpm.model.bpmn.BpmnModelInstance;
import org.camunda.bpm.model.bpmn.instance.BoundaryEvent;
import org.camunda.bpm.model.bpmn.instance.Documentation;
import org.camunda.bpm.model.bpmn.instance.ExtensionElements;
import org.camunda.bpm.model.bpmn.instance.Process;
import org.camunda.bpm.model.bpmn.instance.SequenceFlow;
import org.camunda.bpm.model.bpmn.instance.Task;
import org.camunda.bpm.model.bpmn.instance.UserTask;
import org.camunda.bpm.model.bpmn.instance.camunda.CamundaExecutionListener;
import org.camunda.bpm.model.xml.instance.ModelElementInstance;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Нормализация BPMN-модели перед деплоем (TASK-012, ADR-001/ADR-002 рев. 2, DEC-001;
 * TASK-013 round-02, DEC-010 — process-level завершающий listener; TASK-013 round-03,
 * DEC-011/ADR-008 — ВСЕ task-узлы, кроме {@code userTask}).
 *
 * <p>Единый стандартный механизм ожидания для всех шагов («каждый шаг останавливается
 * и ожидает продолжения по клику» — DEC-011): каждый task-узел семейства
 * {@code bpmn:Task}, <b>кроме {@code userTask}</b> — {@code task} (plain),
 * {@code serviceTask}, {@code scriptTask}, {@code businessRuleTask}, {@code sendTask},
 * {@code manualTask}, {@code receiveTask} (любой вложенности: процесс, subprocess) —
 * заменяется на {@code userTask} с тем же {@code id}; копируются {@code name} и
 * {@code documentation}; входящие/исходящие {@code sequenceFlow} и boundary-события
 * ({@code attachedToRef}) переключаются на новый узел. camunda-атрибуты реализации
 * ({@code class}/{@code delegateExpression}/{@code expression}/{@code type}),
 * BPMN-специфичные атрибуты ({@code script}/{@code scriptFormat},
 * {@code implementation}, {@code messageRef}) и extension-элементы узла
 * <b>не переносятся</b> — «ручная» реализация не используется, единый wait-state
 * «шаг ждёт клик» (DEC-001, DEC-011). {@code userTask} — без изменений (нативный
 * wait-state + задача в tasklist); {@code CallActivity},
 * {@code SubProcess}/{@code AdHocSubProcess}/{@code ImplicitSubProcess}/{@code Transaction},
 * события/шлюзы/потоки — не трогать (не task-узлы; шаги <b>внутри</b> контейнеров
 * конвертируются тем же проходом по всей модели). {@code receiveTask} конвертируется
 * намеренно (ADR-008 «Граничные случаи»: в движке нет message-инфраструктуры, клик
 * работает только через tasklist — иначе процесс завис бы навсегда).
 *
 * <p><b>Гарантия process-level завершающего listener'а (DEC-010):</b> на каждом
 * {@code <process>} модели гарантируется
 * {@code camunda:executionListener event="end"
 * delegateExpression="${processCompletionListener}"} (конвенция
 * {@code sample-process.bpmn}) — публикация {@code PROCESS_COMPLETED} становится
 * свойством любого деплоя (REST и classpath-автодеплой — общая точка нормализации),
 * включая определения, созданные в UI и старые, не несущие вшитого listener'а.
 * Идемпотентно: идентичный listener уже присутствует → дубль не добавляется.
 *
 * <p>Идемпотентна: модель <b>без task-узлов, требующих конверсии</b> (только
 * {@code userTask} и не-task-элементы) <b>и</b> со всем набором process-level
 * listener'ов возвращается без пересериализации (те же исходные байты).
 * Parse-ошибка → {@link InvalidBpmnException} (→ 400 при деплое).
 */
@Service
public class StepNormalizationService {

    private static final Logger log = LoggerFactory.getLogger(StepNormalizationService.class);

    /**
     * Delegate-выражение process-level завершающего listener'а (конвенция
     * {@code sample-process.bpmn}, TASK-008/ADR-003; DEC-010 TASK-013).
     */
    static final String PROCESS_COMPLETION_LISTENER = "${processCompletionListener}";

    /** Имя события Camunda на завершении инстанса процесса. */
    static final String PROCESS_END_EVENT = "end";

    /**
     * Нормализует BPMN-модель: каждый task-узел семейства {@code bpmn:Task},
     * кроме {@code userTask} → {@code userTask} (см. класс-комментарий, DEC-011/ADR-008)
     * + гарантия process-level завершающего listener'а на каждом {@code <process>}
     * (DEC-010).
     *
     * <p>Проход — {@code model.getModelElementsByType(Task.class)} (moddle отдаёт
     * ВСЕ элементы с типом, являющимся подтипом {@code bpmn:task}: plain {@code task},
     * {@code serviceTask}, {@code scriptTask}, {@code businessRuleTask},
     * {@code sendTask}, {@code manualTask}, {@code receiveTask}, {@code userTask});
     * отбор — кроме {@code UserTask} (нативный wait-state, как есть).
     *
     * @param bpmnXml исходный BPMN 2.0 XML (UTF-8)
     * @return нормализованный BPMN 2.0 XML; если ни task-узлов, требующих конверсии,
     *         ни отсутствующих process-level listener'ов нет — исходные байты без
     *         пересериализации
     * @throws InvalidBpmnException если XML/BPMN-модель не разбирается (→ 400)
     */
    public byte[] normalize(byte[] bpmnXml) {
        BpmnModelInstance model;
        try (InputStream in = new ByteArrayInputStream(bpmnXml)) {
            model = Bpmn.readModelFromStream(in);
        } catch (Exception e) {
            throw new InvalidBpmnException("Не удалось разобрать BPMN-модель для нормализации", e);
        }
        // DEC-011 (ADR-008): единый проход по семейству bpmn:Task (moddle — включая
        // подтипы); userTask исключается — нативный wait-state.
        List<Task> tasksToConvert = new ArrayList<>(model.getModelElementsByType(Task.class)).stream()
                .filter(task -> !(task instanceof UserTask))
                .toList();
        int listenersAdded = ensureProcessCompletionListeners(model);
        if (tasksToConvert.isEmpty() && listenersAdded == 0) {
            // Идемпотентность (ADR-002, расширена ADR-008): без task-узлов,
            // требующих конверсии, и process-level listener'ы (DEC-010) уже на месте
            // — исходные байты без пересериализации.
            return bpmnXml;
        }
        for (Task task : tasksToConvert) {
            replaceWithUserTask(model, task);
        }
        // Наблюдаемость (design §13): факт нормализации — DEBUG (без PII).
        log.debug("Нормализация BPMN: конвертировано task-узлов (кроме userTask) = {} [{}], "
                + "добавлено process-level listener'ов (DEC-010) = {}",
                tasksToConvert.size(), convertedByType(tasksToConvert), listenersAdded);
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Bpmn.writeModelToStream(out, model);
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("Не удалось сериализовать нормализованную BPMN-модель", e);
        }
    }

    /**
     * Сводка конвертированных узлов по типам для DEBUG-лога (без PII), напр.
     * {@code task=1, receiveTask=1} (имена — moddle-типы без префикса {@code bpmn:}).
     */
    private static String convertedByType(List<Task> tasks) {
        Map<String, Integer> byType = new TreeMap<>();
        for (Task task : tasks) {
            byType.merge(typeNameWithoutPrefix(task), 1, Integer::sum);
        }
        StringBuilder summary = new StringBuilder();
        byType.forEach((type, count) -> {
            if (summary.length() > 0) {
                summary.append(", ");
            }
            summary.append(type).append('=').append(count);
        });
        return summary.toString();
    }

    /** Имя moddle-типа узла без префикса пространства имён ({@code bpmn:task} → {@code task}). */
    private static String typeNameWithoutPrefix(Task task) {
        String typeName = task.getElementType().getTypeName();
        int idx = typeName.indexOf(':');
        return idx >= 0 ? typeName.substring(idx + 1) : typeName;
    }

    /**
     * Гарантирует process-level завершающий listener (DEC-010): на каждом
     * {@code <process>} модели — {@code camunda:executionListener event="end"
     * delegateExpression="${processCompletionListener}"} (конвенция
     * {@code sample-process.bpmn}). Listener добавляется в {@code extensionElements}
     * (при отсутствии — создаётся типизированным сеттером
     * {@code setExtensionElements}; позиция среди дочерних элементов процесса
     * функционально не значима для парсера Camunda, формат элемента и атрибутов —
     * идентичен конвенции); процесс без {@code id} обрабатывается так же
     * (moddle-элемент не требует id). Идемпотентно: идентичный listener
     * (event + delegateExpression) уже присутствует → дубль не добавляется;
     * чужие listener'ы (иное событие/выражение) не влияют — свой гарантируется.
     *
     * @param model BPMN-модель (модифицируется)
     * @return количество добавленных listener'ов (0 — на всех процессах уже есть)
     */
    private int ensureProcessCompletionListeners(BpmnModelInstance model) {
        int added = 0;
        for (Process process : model.getModelElementsByType(Process.class)) {
            if (hasProcessCompletionListener(process)) {
                continue;
            }
            ExtensionElements extensionElements = process.getExtensionElements();
            if (extensionElements == null) {
                extensionElements = model.newInstance(ExtensionElements.class);
                // Типизированный сеттер (moddle): добавляет child-элемент процесса;
                // позиция функционально не значима для парсера Camunda.
                process.setExtensionElements(extensionElements);
            }
            CamundaExecutionListener listener =
                    model.newInstance(CamundaExecutionListener.class);
            listener.setCamundaEvent(PROCESS_END_EVENT);
            listener.setCamundaDelegateExpression(PROCESS_COMPLETION_LISTENER);
            extensionElements.addChildElement(listener);
            added++;
        }
        return added;
    }

    /**
     * Есть ли у процесса уже идентичный process-level завершающий listener
     * ({@code event="end"} + {@code delegateExpression="${processCompletionListener}"}).
     */
    private boolean hasProcessCompletionListener(Process process) {
        ExtensionElements extensionElements = process.getExtensionElements();
        if (extensionElements == null) {
            return false;
        }
        for (CamundaExecutionListener listener :
                extensionElements.getChildElementsByType(CamundaExecutionListener.class)) {
            if (PROCESS_END_EVENT.equals(listener.getCamundaEvent())
                    && PROCESS_COMPLETION_LISTENER.equals(listener.getCamundaDelegateExpression())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Заменяет один task-узел семейства {@code bpmn:Task} (кроме {@code userTask} —
     * он в этот метод не попадает, отбор в {@link #normalize(byte[])}) на
     * {@code userTask} с тем же {@code id} (idempotency ключа корреляции —
     * ADR-005 рев. 2: {@code taskDefinitionKey} = id узла):
     *
     * <ol>
     *   <li>новый {@code userTask} с тем же {@code id}; копируются {@code name} и
     *       {@code documentation} (метод работает только с общими для всего
     *       {@code Task}-семейства атрибутами/дочерними элементами — общий код
     *       для всех типов, ADR-008);</li>
     *   <li>узел вставляется в тот же родитель (process/subprocess) на том же месте;</li>
     *   <li>входящие/исходящие {@code sequenceFlow} и boundary-события
     *       ({@code attachedToRef}) переключаются на новый узел (id совпадает — ссылки
     *       остаются валидными, переключение выполняется явно);</li>
     *   <li>camunda-атрибуты реализации, BPMN-специфичные атрибуты ({@code script},
     *       {@code messageRef}, ...) и extension-элементы узла не переносятся
     *       (новый экземпляр — «чистый» узел, DEC-001/DEC-011);</li>
     *   <li>старый task-узел удаляется из модели.</li>
     * </ol>
     *
     * @param model BPMN-модель (модифицируется)
     * @param task  заменяемый узел (любой подтип {@code Task}, кроме {@code UserTask})
     */
    private void replaceWithUserTask(BpmnModelInstance model, Task task) {
        ModelElementInstance parent = task.getParentElement();

        UserTask userTask = model.newInstance(UserTask.class);
        userTask.setId(task.getId());
        userTask.setName(task.getName());
        // Копирование documentation (общий moddle-API: дочерние элементы узла).
        for (Documentation doc : task.getChildElementsByType(Documentation.class)) {
            Documentation copy = model.newInstance(Documentation.class);
            copy.setTextContent(doc.getTextContent());
            userTask.addChildElement(copy);
        }

        // Замена узла в родителе с сохранением позиции (id совпадает — ссылки
        // sequenceFlow/attachedToRef остаются валидными; переключение — ниже).
        parent.replaceChildElement(task, userTask);

        // Переключение in/out SequenceFlow (явно, по id узла — ADR-002 §7.1;
        // ссылки в модели типизированные: source/target = FlowNode).
        for (SequenceFlow flow : model.getModelElementsByType(SequenceFlow.class)) {
            if (task.getId().equals(nodeId(flow.getSource()))) {
                flow.setSource(userTask);
            }
            if (task.getId().equals(nodeId(flow.getTarget()))) {
                flow.setTarget(userTask);
            }
        }
        // Boundary-события, прикреплённые к узлу (attachedToRef → getAttachedTo).
        for (BoundaryEvent boundary : model.getModelElementsByType(BoundaryEvent.class)) {
            if (task.getId().equals(nodeId(boundary.getAttachedTo()))) {
                boundary.setAttachedTo(userTask);
            }
        }
    }

    /**
     * id узла-ссылки ({@code null}-безопасно).
     */
    private static String nodeId(org.camunda.bpm.model.bpmn.instance.FlowNode node) {
        return node == null ? null : node.getId();
    }
}
