package net.tyt.process.engine.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import net.tyt.process.engine.exception.InvalidBpmnException;
import org.camunda.bpm.model.bpmn.Bpmn;
import org.camunda.bpm.model.bpmn.BpmnModelInstance;
import org.camunda.bpm.model.bpmn.instance.BoundaryEvent;
import org.camunda.bpm.model.bpmn.instance.Documentation;
import org.camunda.bpm.model.bpmn.instance.EndEvent;
import org.camunda.bpm.model.bpmn.instance.ExtensionElements;
import org.camunda.bpm.model.bpmn.instance.Process;
import org.camunda.bpm.model.bpmn.instance.SequenceFlow;
import org.camunda.bpm.model.bpmn.instance.ServiceTask;
import org.camunda.bpm.model.bpmn.instance.StartEvent;
import org.camunda.bpm.model.bpmn.instance.SubProcess;
import org.camunda.bpm.model.bpmn.instance.UserTask;
import org.camunda.bpm.model.bpmn.instance.camunda.CamundaExecutionListener;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Unit-тесты {@link StepNormalizationService} (TASK-012, T-01, ADR-001/002;
 * TASK-013 round-02, DEC-010 — process-level завершающий listener).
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

    /**
     * Добавляет в процесс идентичный process-level завершающий listener
     * (конвенция {@code sample-process.bpmn}: {@code event="end"} +
     * {@code delegateExpression="${processCompletionListener}"}).
     */
    private static void addCompletionListener(BpmnModelInstance model, Process process) {
        ExtensionElements ee = model.newInstance(ExtensionElements.class);
        CamundaExecutionListener listener =
                model.newInstance(CamundaExecutionListener.class);
        listener.setCamundaEvent("end");
        listener.setCamundaDelegateExpression("${processCompletionListener}");
        ee.addChildElement(listener);
        process.setExtensionElements(ee);
    }

    /**
     * Идентичные process-level завершающие listener'ы процесса
     * ({@code event="end"} + {@code delegateExpression="${processCompletionListener}"}).
     */
    private static List<CamundaExecutionListener> completionListeners(Process process) {
        List<CamundaExecutionListener> found = new java.util.ArrayList<>();
        ExtensionElements ee = process.getExtensionElements();
        if (ee == null) {
            return found;
        }
        for (CamundaExecutionListener listener :
                ee.getChildElementsByType(CamundaExecutionListener.class)) {
            if ("end".equals(listener.getCamundaEvent())
                    && "${processCompletionListener}".equals(listener.getCamundaDelegateExpression())) {
                found.add(listener);
            }
        }
        return found;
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
    void returnsOriginalBytesWithoutReserializationWhenNoServiceTaskAndListenerPresent() {
        // Идемпотентность (ADR-002, расширена DEC-010): без serviceTask И
        // process-level listener'ы уже на месте (демо-конвенция) → исходные
        // байты без пересериализации.
        BpmnModelInstance model = Bpmn.createProcess("p")
                .startEvent("start")
                .userTask("u").name("Ручной")
                .endEvent("end")
                .done();
        addCompletionListener(model, (Process) model.getModelElementById("p"));
        byte[] xml = toBytes(model);

        byte[] normalized = service.normalize(xml);

        assertThat(normalized).isSameAs(xml);
    }

    // --- DEC-010 (TASK-013 round-02): гарантия process-level завершающего
    // listener'а на каждом <process> ---

    @Test
    void addsProcessCompletionListenerWhenAbsent() {
        // Старое определение без listener'а (в т.ч. без serviceTask'ов — plain
        // task-узлы не нормализуются): listener гарантируется, пересериализация
        // допустима и обязательна (XML-формат — конвенция sample-process.bpmn).
        BpmnModelInstance model = Bpmn.createProcess("p")
                .startEvent("start")
                .endEvent("end")
                .done();
        Process p = (Process) model.getModelElementById("p");
        org.camunda.bpm.model.bpmn.instance.Task plain =
                model.newInstance(org.camunda.bpm.model.bpmn.instance.Task.class);
        plain.setId("plainStep");
        plain.setName("Plain");
        p.addChildElement(plain);
        org.camunda.bpm.model.bpmn.instance.SequenceFlow f1 =
                model.newInstance(SequenceFlow.class);
        f1.setId("f1");
        org.camunda.bpm.model.bpmn.instance.SequenceFlow f2 =
                model.newInstance(SequenceFlow.class);
        f2.setId("f2");
        p.addChildElement(f1);
        p.addChildElement(f2);
        f1.setSource(model.getModelElementsByType(StartEvent.class).iterator().next());
        f1.setTarget(plain);
        f2.setSource(plain);
        f2.setTarget(model.getModelElementsByType(EndEvent.class).iterator().next());

        byte[] normalized = service.normalize(toBytes(model));
        BpmnModelInstance result = parse(normalized);
        Process resultProcess = (Process) result.getModelElementById("p");

        // listener добавлен, ровно один, атрибуты — конвенция sample-process.bpmn
        assertThat(completionListeners(resultProcess)).hasSize(1);
        String xml = new String(normalized, StandardCharsets.UTF_8);
        assertThat(xml)
                .contains("camunda:executionListener")
                .contains("event=\"end\"")
                .contains("delegateExpression=\"${processCompletionListener}\"");
    }

    @Test
    void doesNotDuplicateExistingProcessCompletionListener() {
        // Демо-схема (sample-process.bpmn): listener уже вшит → при нормализации
        // (есть serviceTask) дубль не добавляется.
        BpmnModelInstance model = Bpmn.createProcess("p")
                .startEvent("start")
                .serviceTask("autoStep").name("Авто")
                .endEvent("end")
                .done();
        addCompletionListener(model, (Process) model.getModelElementById("p"));

        byte[] normalized = service.normalize(toBytes(model));
        BpmnModelInstance result = parse(normalized);

        assertThat(completionListeners((Process) result.getModelElementById("p"))).hasSize(1);
        // serviceTask при этом нормализован как раньше
        assertThat((Object) result.getModelElementById("autoStep"))
                .isNotNull().isInstanceOf(UserTask.class);
    }

    @Test
    void ensuresListenerEvenWithoutServiceTask() {
        // Модель только с userTask и БЕЗ listener'а: listener всё равно
        // гарантируется (пересериализация допустима — DEC-010).
        BpmnModelInstance model = Bpmn.createProcess("p")
                .startEvent("start")
                .userTask("u").name("Ручной")
                .endEvent("end")
                .done();
        byte[] xml = toBytes(model);

        byte[] normalized = service.normalize(xml);
        BpmnModelInstance result = parse(normalized);

        assertThat(normalized).isNotSameAs(xml);
        assertThat(completionListeners((Process) result.getModelElementById("p"))).hasSize(1);
    }

    @Test
    void addsListenerToEachProcessInMultiProcessModel() {
        // Несколько <process> — listener гарантируется на каждом.
        BpmnModelInstance model = Bpmn.createProcess("p1")
                .startEvent("s1")
                .endEvent("e1")
                .done();
        Process p2 = model.newInstance(Process.class);
        p2.setId("p2");
        p2.setExecutable(true);
        model.getDefinitions().addChildElement(p2);
        StartEvent s2 = model.newInstance(StartEvent.class);
        s2.setId("s2");
        EndEvent e2 = model.newInstance(EndEvent.class);
        e2.setId("e2");
        p2.addChildElement(s2);
        p2.addChildElement(e2);

        byte[] normalized = service.normalize(toBytes(model));
        BpmnModelInstance result = parse(normalized);

        assertThat(completionListeners((Process) result.getModelElementById("p1"))).hasSize(1);
        assertThat(completionListeners((Process) result.getModelElementById("p2"))).hasSize(1);
    }

    @Test
    void addsListenerToProcessWithoutId() {
        // Процесс без id: moddle-конвенция — при сериализации moddle автогенерирует
        // недостающий id, listener гарантируется на ВСЕХ процессах модели (на каждом
        // {@code <process>} — независимо от id).
        BpmnModelInstance model = Bpmn.createProcess("p1")
                .startEvent("s1")
                .endEvent("e1")
                .done();
        Process noId = model.newInstance(Process.class);
        noId.setExecutable(true);
        model.getDefinitions().addChildElement(noId);
        StartEvent s2 = model.newInstance(StartEvent.class);
        s2.setId("s2");
        EndEvent e2 = model.newInstance(EndEvent.class);
        e2.setId("e2");
        noId.addChildElement(s2);
        noId.addChildElement(e2);

        byte[] normalized = service.normalize(toBytes(model));
        BpmnModelInstance result = parse(normalized);

        assertThat(result.getModelElementsByType(Process.class)).hasSize(2);
        List<Process> processes = result.getModelElementsByType(Process.class).stream()
                .toList();
        assertThat(processes.get(0).getId()).isEqualTo("p1");
        // Второй процесс (создавался без id) — moddle автогенерировал id при
        // сериализации; listener на нём присутствует ровно один.
        assertThat(processes.get(1).getId()).isNotNull().isNotEqualTo("p1");
        assertThat(completionListeners(processes.get(0))).hasSize(1);
        assertThat(completionListeners(processes.get(1))).hasSize(1);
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
