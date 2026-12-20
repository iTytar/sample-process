package net.tyt.process.engine.service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import net.tyt.process.engine.exception.InvalidBpmnException;
import org.camunda.bpm.model.bpmn.Bpmn;
import org.camunda.bpm.model.bpmn.BpmnModelInstance;
import org.camunda.bpm.model.bpmn.instance.BoundaryEvent;
import org.camunda.bpm.model.bpmn.instance.Documentation;
import org.camunda.bpm.model.bpmn.instance.SequenceFlow;
import org.camunda.bpm.model.bpmn.instance.ServiceTask;
import org.camunda.bpm.model.bpmn.instance.UserTask;
import org.camunda.bpm.model.xml.instance.ModelElementInstance;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Нормализация BPMN-модели перед деплоем (TASK-012, ADR-001/ADR-002 рев. 2, DEC-001).
 *
 * <p>Единый стандартный механизм ожидания для всех шагов: каждый {@code serviceTask}
 * (любой вложенности: процесс, subprocess) заменяется на {@code userTask} с тем же
 * {@code id}; копируются {@code name} и {@code documentation}; входящие/исходящие
 * {@code sequenceFlow} и boundary-события ({@code attachedToRef}) переключаются на новый
 * узел. camunda-атрибуты реализации ({@code class}/{@code delegateExpression}/
 * {@code expression}/{@code type}) и extension-элементы узла <b>не переносятся</b> —
 * «ручная» реализация serviceTask не используется (DEC-001).
 *
 * <p>Идемпотентна: модель без {@code serviceTask} возвращается без пересериализации
 * (те же исходные байты). Parse-ошибка → {@link InvalidBpmnException} (→ 400 при деплое).
 */
@Service
public class StepNormalizationService {

    private static final Logger log = LoggerFactory.getLogger(StepNormalizationService.class);

    /**
     * Нормализует BPMN-модель: каждый {@code serviceTask} → {@code userTask}
     * (см. класс-комментарий).
     *
     * @param bpmnXml исходный BPMN 2.0 XML (UTF-8)
     * @return нормализованный BPMN 2.0 XML; при отсутствии {@code serviceTask} —
     *         исходные байты без пересериализации
     * @throws InvalidBpmnException если XML/BPMN-модель не разбирается (→ 400)
     */
    public byte[] normalize(byte[] bpmnXml) {
        BpmnModelInstance model;
        try (InputStream in = new ByteArrayInputStream(bpmnXml)) {
            model = Bpmn.readModelFromStream(in);
        } catch (Exception e) {
            throw new InvalidBpmnException("Не удалось разобрать BPMN-модель для нормализации", e);
        }
        List<ServiceTask> serviceTasks = new ArrayList<>(model.getModelElementsByType(ServiceTask.class));
        if (serviceTasks.isEmpty()) {
            // Идемпотентность (ADR-002): без serviceTask — исходные байты без пересериализации.
            return bpmnXml;
        }
        for (ServiceTask serviceTask : serviceTasks) {
            replaceWithUserTask(model, serviceTask);
        }
        // Наблюдаемость (design §13): факт нормализации — DEBUG (без PII).
        log.debug("Нормализация BPMN: заменено serviceTask-узла(ов) = {}", serviceTasks.size());
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Bpmn.writeModelToStream(out, model);
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("Не удалось сериализовать нормализованную BPMN-модель", e);
        }
    }

    /**
     * Заменяет один {@code serviceTask} на {@code userTask} с тем же {@code id}
     * (idempotency ключа корреляции — ADR-005 рев. 2: {@code taskDefinitionKey} = id узла):
     *
     * <ol>
     *   <li>новый {@code userTask} с тем же {@code id}; копируются {@code name} и
     *       {@code documentation};</li>
     *   <li>узел вставляется в тот же родитель (process/subprocess) на том же месте;</li>
     *   <li>входящие/исходящие {@code sequenceFlow} и boundary-события
     *       ({@code attachedToRef}) переключаются на новый узел (id совпадает — ссылки
     *       остаются валидными, переключение выполняется явно);</li>
     *   <li>camunda-атрибуты реализации и extension-элементы узла не переносятся
     *       (новый экземпляр — «чистый» узел, DEC-001);</li>
     *   <li>старый {@code serviceTask} удаляется из модели.</li>
     * </ol>
     *
     * @param model       BPMN-модель (модифицируется)
     * @param serviceTask заменяемый узел
     */
    private void replaceWithUserTask(BpmnModelInstance model, ServiceTask serviceTask) {
        ModelElementInstance parent = serviceTask.getParentElement();

        UserTask userTask = model.newInstance(UserTask.class);
        userTask.setId(serviceTask.getId());
        userTask.setName(serviceTask.getName());
        // Копирование documentation (общий moddle-API: дочерние элементы узла).
        for (Documentation doc : serviceTask.getChildElementsByType(Documentation.class)) {
            Documentation copy = model.newInstance(Documentation.class);
            copy.setTextContent(doc.getTextContent());
            userTask.addChildElement(copy);
        }

        // Замена узла в родителе с сохранением позиции (id совпадает — ссылки
        // sequenceFlow/attachedToRef остаются валидными; переключение — ниже).
        parent.replaceChildElement(serviceTask, userTask);

        // Переключение in/out SequenceFlow (явно, по id узла — ADR-002 §7.1;
        // ссылки в модели типизированные: source/target = FlowNode).
        for (SequenceFlow flow : model.getModelElementsByType(SequenceFlow.class)) {
            if (serviceTask.getId().equals(nodeId(flow.getSource()))) {
                flow.setSource(userTask);
            }
            if (serviceTask.getId().equals(nodeId(flow.getTarget()))) {
                flow.setTarget(userTask);
            }
        }
        // Boundary-события, прикреплённые к узлу (attachedToRef → getAttachedTo).
        for (BoundaryEvent boundary : model.getModelElementsByType(BoundaryEvent.class)) {
            if (serviceTask.getId().equals(nodeId(boundary.getAttachedTo()))) {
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
