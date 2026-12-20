package net.tyt.process.engine.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

import net.tyt.process.engine.exception.InvalidBpmnException;
import org.camunda.bpm.model.bpmn.Bpmn;
import org.camunda.bpm.model.bpmn.BpmnModelInstance;
import org.camunda.bpm.model.bpmn.instance.BoundaryEvent;
import org.camunda.bpm.model.bpmn.instance.Documentation;
import org.camunda.bpm.model.bpmn.instance.EndEvent;
import org.camunda.bpm.model.bpmn.instance.Process;
import org.camunda.bpm.model.bpmn.instance.SequenceFlow;
import org.camunda.bpm.model.bpmn.instance.ServiceTask;
import org.camunda.bpm.model.bpmn.instance.StartEvent;
import org.camunda.bpm.model.bpmn.instance.SubProcess;
import org.camunda.bpm.model.bpmn.instance.UserTask;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Unit-тесты {@link StepNormalizationService} (TASK-012, T-01, ADR-001/002).
 * Без Spring-контекста: реальные BPMN-модели (fluent-билдер Camunda), парсинг
 * результата — через moddle-API.
 */
class StepNormalizationServiceTest {

    private StepNormalizationService service;

    @BeforeEach
    void setUp() {
        service = new StepNormalizationService();
    }

    private static byte[] toBytes(BpmnModelInstance model) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Bpmn.writeModelToStream(out, model);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static BpmnModelInstance parse(byte[] xml) {
        return Bpmn.readModelFromStream(new ByteArrayInputStream(xml));
    }

    @Test
    void replacesServiceTaskWithUserTaskKeepingIdNameAndFlows() {
        BpmnModelInstance model = Bpmn.createProcess("p")
                .startEvent("start").name("Старт")
                .serviceTask("autoStep").name("Авто шаг")
                .userTask("manualStep").name("Ручной шаг")
                .endEvent("end")
                .done();
        ServiceTask st = (ServiceTask) model.getModelElementById("autoStep");
        Documentation doc = model.newInstance(Documentation.class);
        doc.setTextContent("Описание шага");
        st.addChildElement(doc);

        byte[] normalized = service.normalize(toBytes(model));
        BpmnModelInstance result = parse(normalized);

        assertThat(result.getModelElementsByType(ServiceTask.class)).isEmpty();
        UserTask ut = (UserTask) result.getModelElementById("autoStep");
        assertThat(ut).isNotNull();
        assertThat(ut.getName()).isEqualTo("Авто шаг");
        assertThat(ut.getChildElementsByType(Documentation.class))
                .extracting(Documentation::getTextContent)
                .containsExactly("Описание шага");
        // in/out SequenceFlow переключены на userTask (id узла сохранён).
        assertThat(ut.getIncoming()).hasSize(1)
                .first().satisfies(f -> assertThat(f.getSource().getId()).isEqualTo("start"));
        assertThat(ut.getOutgoing()).hasSize(1)
                .first().satisfies(f -> assertThat(f.getTarget().getId()).isEqualTo("manualStep"));
        // Родной userTask не изменён.
        assertThat((Object) result.getModelElementById("manualStep"))
                .isNotNull().isInstanceOf(UserTask.class);
    }

    @Test
    void removesCamundaImplementationAttributesAndExtensionElements() {
        BpmnModelInstance model = Bpmn.createProcess("p")
                .startEvent("start")
                .serviceTask("autoStep")
                .name("Авто шаг")
                .camundaClass("com.example.MyDelegate")
                .camundaDelegateExpression("${someDelegate}")
                .camundaType("external")
                .camundaExpression("${expr}")
                .userTask("u").endEvent("end")
                .done();
        String xml = new String(toBytes(model), StandardCharsets.UTF_8);
        assertThat(xml).contains("com.example.MyDelegate", "${someDelegate}", "external", "${expr}");

        byte[] normalized = service.normalize(toBytes(model));
        String normalizedXml = new String(normalized, StandardCharsets.UTF_8);
        BpmnModelInstance result = parse(normalized);

        assertThat((Object) result.getModelElementById("autoStep"))
                .isNotNull().isInstanceOf(UserTask.class);
        assertThat(normalizedXml)
                .doesNotContain("com.example.MyDelegate")
                .doesNotContain("${someDelegate}")
                .doesNotContain("camunda:type=\"external\"")
                .doesNotContain("${expr}");
    }

    @Test
    void switchesBoundaryEventAttachedToRef() {
        BpmnModelInstance model = Bpmn.createProcess("p")
                .startEvent("start")
                .serviceTask("autoStep").name("авто")
                .boundaryEvent("timer")
                .userTask("u").endEvent("end")
                .done();
        assertThat(((BoundaryEvent) model.getModelElementById("timer")).getAttachedTo().getId())
                .isEqualTo("autoStep");

        byte[] normalized = service.normalize(toBytes(model));
        BpmnModelInstance result = parse(normalized);

        BoundaryEvent be = (BoundaryEvent) result.getModelElementById("timer");
        assertThat(be).isNotNull();
        // BPMN: boundary-событие — дочерний элемент Process, привязка — через attachedTo.
        assertThat(be.getAttachedTo()).isInstanceOf(UserTask.class);
        assertThat(be.getAttachedTo().getId()).isEqualTo("autoStep");
    }

    @Test
    void returnsOriginalBytesWithoutReserializationWhenNoServiceTask() {
        // Идемпотентность (ADR-002): модель без serviceTask → исходные байты как есть.
        BpmnModelInstance model = Bpmn.createProcess("p")
                .startEvent("start")
                .userTask("u").name("Ручной")
                .endEvent("end")
                .done();
        byte[] xml = toBytes(model);

        byte[] normalized = service.normalize(xml);

        assertThat(normalized).isSameAs(xml);
    }

    @Test
    void normalizesServiceTaskInSubProcess() {
        BpmnModelInstance model = Bpmn.createProcess("p")
                .startEvent("start")
                .endEvent("end")
                .done();
        // Subprocess со serviceTask внутри — moddle-API (fluent не поддерживает выход
        // из вложенного subprocess в этой версии).
        Process process = model.getModelElementsByType(Process.class).iterator().next();
        SubProcess sub = model.newInstance(SubProcess.class);
        sub.setId("sub");
        sub.setName("Подпроцесс");
        StartEvent subStart = model.newInstance(StartEvent.class);
        subStart.setId("subStart");
        ServiceTask inner = model.newInstance(ServiceTask.class);
        inner.setId("innerStep");
        inner.setName("Внутри");
        EndEvent subEnd = model.newInstance(EndEvent.class);
        subEnd.setId("subEnd");
        SequenceFlow sf1 = model.newInstance(SequenceFlow.class);
        sf1.setId("sf1");
        SequenceFlow sf2 = model.newInstance(SequenceFlow.class);
        sf2.setId("sf2");
        // Сначала подключаем элементы к модели, потом ставим ссылки (moddle-требование).
        sub.addChildElement(subStart);
        sub.addChildElement(inner);
        sub.addChildElement(subEnd);
        sub.addChildElement(sf1);
        sub.addChildElement(sf2);
        process.addChildElement(sub);
        sf1.setSource(subStart);
        sf1.setTarget(inner);
        sf2.setSource(inner);
        sf2.setTarget(subEnd);

        byte[] normalized = service.normalize(toBytes(model));
        BpmnModelInstance result = parse(normalized);

        assertThat(result.getModelElementsByType(ServiceTask.class)).isEmpty();
        UserTask ut = (UserTask) result.getModelElementById("innerStep");
        assertThat(ut).isNotNull();
        assertThat(ut.getName()).isEqualTo("Внутри");
        // Узел остался в том же subprocess.
        assertThat(((SubProcess) ut.getParentElement()).getId()).isEqualTo("sub");
    }

    @Test
    void normalizesServiceTasksInMultipleProcesses() {
        BpmnModelInstance model = Bpmn.createProcess("p1")
                .startEvent("s1")
                .serviceTask("a1").name("Шаг 1")
                .endEvent("e1")
                .done();
        // Второй процесс — moddle-API (fluent не поддерживает multi-process).
        Process p2 = model.newInstance(Process.class);
        p2.setId("p2");
        p2.setName("Process 2");
        p2.setExecutable(true);
        model.getDefinitions().addChildElement(p2);
        StartEvent s2 = model.newInstance(StartEvent.class);
        s2.setId("s2");
        ServiceTask a2 = model.newInstance(ServiceTask.class);
        a2.setId("a2");
        a2.setName("Шаг 2");
        EndEvent e2 = model.newInstance(EndEvent.class);
        e2.setId("e2");
        SequenceFlow f1 = model.newInstance(SequenceFlow.class);
        f1.setId("f1");
        SequenceFlow f2 = model.newInstance(SequenceFlow.class);
        f2.setId("f2");
        // Сначала подключаем элементы к модели, потом ставим ссылки (moddle-требование).
        p2.addChildElement(s2);
        p2.addChildElement(a2);
        p2.addChildElement(e2);
        p2.addChildElement(f1);
        p2.addChildElement(f2);
        f1.setSource(s2);
        f1.setTarget(a2);
        f2.setSource(a2);
        f2.setTarget(e2);

        byte[] normalized = service.normalize(toBytes(model));
        BpmnModelInstance result = parse(normalized);

        assertThat(result.getModelElementsByType(ServiceTask.class)).isEmpty();
        UserTask u1 = (UserTask) result.getModelElementById("a1");
        UserTask u2 = (UserTask) result.getModelElementById("a2");
        assertThat(u1).isNotNull();
        assertThat(u1.getName()).isEqualTo("Шаг 1");
        assertThat(u1.getIncoming()).first().satisfies(f -> assertThat(f.getSource().getId()).isEqualTo("s1"));
        assertThat(u2).isNotNull();
        assertThat(u2.getName()).isEqualTo("Шаг 2");
        assertThat(u2.getOutgoing()).first().satisfies(f -> assertThat(f.getTarget().getId()).isEqualTo("e2"));
    }

    @Test
    void handlesServiceTaskWithoutName() {
        BpmnModelInstance model = Bpmn.createProcess("p")
                .startEvent("start")
                .serviceTask("autoStep")
                .endEvent("end")
                .done();
        // Fluent-билдер сам выставляет name = id; «узел без label» — явное удаление name.
        ((ServiceTask) model.getModelElementById("autoStep")).removeAttribute("name");

        byte[] normalized = service.normalize(toBytes(model));
        BpmnModelInstance result = parse(normalized);

        UserTask ut = (UserTask) result.getModelElementById("autoStep");
        assertThat(ut).isNotNull();
        assertThat(ut.getName()).isNull();
        assertThat(ut.getIncoming()).hasSize(1);
        assertThat(ut.getOutgoing()).hasSize(1);
    }

    @Test
    void invalidXmlThrowsInvalidBpmnException() {
        byte[] notXml = "это не XML".getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> service.normalize(notXml))
                .isInstanceOf(InvalidBpmnException.class);
    }

    @Test
    void serializationIsDeterministic() {
        // Детерминизм (ADR-002 п.6): повторная нормализация той же схемы → те же байты
        // (основа enableDuplicateFiltering: без дублей версий при рестартах).
        BpmnModelInstance model = Bpmn.createProcess("p")
                .startEvent("start")
                .serviceTask("autoStep").name("Авто")
                .endEvent("end")
                .done();
        byte[] xml = toBytes(model);

        byte[] first = service.normalize(xml);
        byte[] second = service.normalize(xml);
        byte[] third = service.normalize(first); // повторная нормализация уже нормализованной

        assertThat(second).isEqualTo(first);
        assertThat(third).isEqualTo(first);
    }
}
