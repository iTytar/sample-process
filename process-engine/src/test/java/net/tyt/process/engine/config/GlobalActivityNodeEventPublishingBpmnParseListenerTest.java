package net.tyt.process.engine.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import net.tyt.process.engine.listener.TaskEventPublishingListener;
import org.camunda.bpm.engine.delegate.ExecutionListener;
import org.camunda.bpm.engine.impl.bpmn.listener.DelegateExpressionExecutionListener;
import org.camunda.bpm.engine.impl.bpmn.listener.ExpressionExecutionListener;
import org.camunda.bpm.engine.impl.pvm.process.ActivityImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Unit-тесты {@link GlobalActivityNodeEventPublishingBpmnParseListener} (design.md
 * §3.7, ADR-013, AC-01..05 часть). Без Spring-контекста: mock {@link ActivityImpl},
 * {@link TaskEventPublishingListener}.
 *
 * <p>Проверяется: на каждый task-семантический activity-узел добавляются node-listener'ы
 * {@code start}/{@code end}; структурные элементы (start/end/gateway/flow) — НЕ
 * затрагиваются; при уже присутствующем node-listener'е — повторное добавление
 * отсутствует (защита от двойной публикации).
 */
@ExtendWith(MockitoExtension.class)
class GlobalActivityNodeEventPublishingBpmnParseListenerTest {

    @Mock
    private TaskEventPublishingListener taskEventPublishingListener;

    private GlobalActivityNodeEventPublishingBpmnParseListener parseListener;

    @BeforeEach
    void setUp() {
        parseListener = new GlobalActivityNodeEventPublishingBpmnParseListener(
                taskEventPublishingListener);
    }

    /**
     * Вызывает метод парсинга узла и проверяет, что на {@code start}/{@code end}
     * добавлен {@link TaskEventPublishingListener}. Считает, что у узла ещё нет
     * node-listener'ов (по умолчанию mock возвращает пустой список).
     */
    private void assertAddsStartEnd(ThrowingParse parse) {
        ActivityImpl activity = mock(ActivityImpl.class);
        invoke(parse, activity);
        verify(activity).addExecutionListener(
                ExecutionListener.EVENTNAME_START, taskEventPublishingListener);
        verify(activity).addExecutionListener(
                ExecutionListener.EVENTNAME_END, taskEventPublishingListener);
    }

    private void invoke(ThrowingParse parse, ActivityImpl activity) {
        try {
            parse.invoke(parseListener, activity);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void parseUserTask_addsStartAndEnd() {
        assertAddsStartEnd((l, a) -> l.parseUserTask(null, null, a));
    }

    @Test
    void parseServiceTask_addsStartAndEnd() {
        assertAddsStartEnd((l, a) -> l.parseServiceTask(null, null, a));
    }

    @Test
    void parseScriptTask_addsStartAndEnd() {
        assertAddsStartEnd((l, a) -> l.parseScriptTask(null, null, a));
    }

    @Test
    void parseManualTask_addsStartAndEnd() {
        assertAddsStartEnd((l, a) -> l.parseManualTask(null, null, a));
    }

    @Test
    void parseBusinessRuleTask_addsStartAndEnd() {
        assertAddsStartEnd((l, a) -> l.parseBusinessRuleTask(null, null, a));
    }

    @Test
    void parseReceiveTask_addsStartAndEnd() {
        assertAddsStartEnd((l, a) -> l.parseReceiveTask(null, null, a));
    }

    @Test
    void parseSendTask_addsStartAndEnd() {
        assertAddsStartEnd((l, a) -> l.parseSendTask(null, null, a));
    }

    @Test
    void parseTask_addsStartAndEnd() {
        assertAddsStartEnd((l, a) -> l.parseTask(null, null, a));
    }

    @Test
    void parseCallActivity_addsStartAndEnd() {
        assertAddsStartEnd((l, a) -> l.parseCallActivity(null, null, a));
    }

    @Test
    void parseSubProcess_addsStartAndEnd() {
        assertAddsStartEnd((l, a) -> l.parseSubProcess(null, null, a));
    }

    @Test
    void parseTransaction_addsStartAndEnd() {
        assertAddsStartEnd((l, a) -> l.parseTransaction(null, null, a));
    }

    @Test
    void structuralElements_doNotAddNodeListener() {
        // DEC-011: структурные элементы (start/end/gateway/sequenceFlow/boundaryEvent/
        // intermediate*Event) не охватываются — переопределение соответствующих
        // parse-методов отсутствует, поэтому addExecutionListener не вызывается.
        ActivityImpl activity = mock(ActivityImpl.class);

        invoke((l, a) -> l.parseStartEvent(null, null, a), activity);
        invoke((l, a) -> l.parseEndEvent(null, null, a), activity);
        invoke((l, a) -> l.parseExclusiveGateway(null, null, a), activity);
        invoke((l, a) -> l.parseParallelGateway(null, null, a), activity);
        invoke((l, a) -> l.parseSequenceFlow(null, null, null), activity);
        invoke((l, a) -> l.parseBoundaryEvent(null, null, a), activity);
        invoke((l, a) -> l.parseIntermediateThrowEvent(null, null, a), activity);
        invoke((l, a) -> l.parseIntermediateCatchEvent(null, null, a), activity);

        verify(activity, never()).addExecutionListener(
                eq(ExecutionListener.EVENTNAME_START), eq(taskEventPublishingListener));
        verify(activity, never()).addExecutionListener(
                eq(ExecutionListener.EVENTNAME_END), eq(taskEventPublishingListener));
    }

    @Test
    void existingNodeListener_startIsNotDuplicated() {
        // Защита от двойной публикации (ADR-013 §5): если на "start" уже есть
        // TaskEventPublishingListener — повторно не добавляем; на "end" — добавляем.
        ActivityImpl activity = mock(ActivityImpl.class);
        when(activity.getExecutionListeners(ExecutionListener.EVENTNAME_START))
                .thenReturn(List.of(taskEventPublishingListener));
        when(activity.getExecutionListeners(ExecutionListener.EVENTNAME_END))
                .thenReturn(List.of());

        invoke((l, a) -> l.parseUserTask(null, null, a), activity);

        verify(activity, never()).addExecutionListener(
                ExecutionListener.EVENTNAME_START, taskEventPublishingListener);
        verify(activity).addExecutionListener(
                ExecutionListener.EVENTNAME_END, taskEventPublishingListener);
    }

    @Test
    void existingNodeListener_bothAreNotDuplicated() {
        ActivityImpl activity = mock(ActivityImpl.class);
        when(activity.getExecutionListeners(ExecutionListener.EVENTNAME_START))
                .thenReturn(List.of(taskEventPublishingListener));
        when(activity.getExecutionListeners(ExecutionListener.EVENTNAME_END))
                .thenReturn(List.of(taskEventPublishingListener));

        invoke((l, a) -> l.parseServiceTask(null, null, a), activity);

        verify(activity, never()).addExecutionListener(
                eq(ExecutionListener.EVENTNAME_START), eq(taskEventPublishingListener));
        verify(activity, never()).addExecutionListener(
                eq(ExecutionListener.EVENTNAME_END), eq(taskEventPublishingListener));
    }

    @Test
    void nullActivity_doesNotThrow() {
        parseListener.parseUserTask(null, null, null);
        parseListener.parseServiceTask(null, null, null);
        assertThat(parseListener).isNotNull();
    }

    // --- Защита от двойной публикации при ручном camunda:executionListener in BPMN ---
    // (риск №6 ADR-013: ручной listener парсится Camunda в DelegateExpressionExecutionListener /
    // ExpressionExecutionListener — другой объект, а не Spring-бин; проверка только по
    // идентичности через List.contains(bean) его «пропускала» → двойная публикация.)

    @Test
    void manualDelegateExpressionListener_forTaskEventPublishing_isNotDuplicated() {
        // Ручной camunda:executionListener delegateExpression="${taskEventPublishingListener}"
        // парсится Camunda в DelegateExpressionExecutionListener (не Spring-бин).
        DelegateExpressionExecutionListener manual = mock(DelegateExpressionExecutionListener.class);
        when(manual.getExpressionText()).thenReturn("${taskEventPublishingListener}");

        ActivityImpl activity = mock(ActivityImpl.class);
        when(activity.getExecutionListeners(ExecutionListener.EVENTNAME_START)).thenReturn(List.of(manual));
        when(activity.getExecutionListeners(ExecutionListener.EVENTNAME_END)).thenReturn(List.of(manual));

        invoke((l, a) -> l.parseUserTask(null, null, a), activity);

        verify(activity, never()).addExecutionListener(
                eq(ExecutionListener.EVENTNAME_START), eq(taskEventPublishingListener));
        verify(activity, never()).addExecutionListener(
                eq(ExecutionListener.EVENTNAME_END), eq(taskEventPublishingListener));
    }

    @Test
    void manualExpressionListener_forTaskEventPublishing_isNotDuplicated() {
        // Вариант camunda:executionListener expression="${taskEventPublishingListener}"
        // парсится в ExpressionExecutionListener — также должен распознаваться.
        ExpressionExecutionListener manual = mock(ExpressionExecutionListener.class);
        when(manual.getExpressionText()).thenReturn("${taskEventPublishingListener}");

        ActivityImpl activity = mock(ActivityImpl.class);
        when(activity.getExecutionListeners(ExecutionListener.EVENTNAME_START)).thenReturn(List.of(manual));

        invoke((l, a) -> l.parseServiceTask(null, null, a), activity);

        verify(activity, never()).addExecutionListener(
                eq(ExecutionListener.EVENTNAME_START), eq(taskEventPublishingListener));
        // на end — ручного слушателя нет → глобальный добавляется (не-регресс).
        verify(activity).addExecutionListener(
                ExecutionListener.EVENTNAME_END, taskEventPublishingListener);
    }

    @Test
    void manualDelegateExpressionListener_forOtherBean_stillAddsPublisher() {
        // Посторонний ручной слушатель (другой бин) НЕ должен блокировать глобальную
        // автопростановку публикатора (иначе узел остался бы без node-событий).
        DelegateExpressionExecutionListener other = mock(DelegateExpressionExecutionListener.class);
        when(other.getExpressionText()).thenReturn("${someOtherListener}");
        ExecutionListener unrelated = mock(ExecutionListener.class);

        ActivityImpl activity = mock(ActivityImpl.class);
        when(activity.getExecutionListeners(ExecutionListener.EVENTNAME_START))
                .thenReturn(List.of(other, unrelated));

        invoke((l, a) -> l.parseUserTask(null, null, a), activity);

        verify(activity).addExecutionListener(
                ExecutionListener.EVENTNAME_START, taskEventPublishingListener);
    }

    @Test
    void manualDelegateExpressionListener_forTaskEventPublishing_hashVariant_isNotDuplicated() {
        // Нормализация #{beanName} — такая же ссылка на бин, как ${beanName}.
        DelegateExpressionExecutionListener hash = mock(DelegateExpressionExecutionListener.class);
        when(hash.getExpressionText()).thenReturn("#{taskEventPublishingListener}");

        ActivityImpl activity = mock(ActivityImpl.class);
        when(activity.getExecutionListeners(ExecutionListener.EVENTNAME_START)).thenReturn(List.of(hash));

        invoke((l, a) -> l.parseTask(null, null, a), activity);

        verify(activity, never()).addExecutionListener(
                eq(ExecutionListener.EVENTNAME_START), eq(taskEventPublishingListener));
    }

    @Test
    void manualDelegateExpressionListener_forTaskEventPublishing_bareBeanName_isNotDuplicated() {
        // Голое имя бина без скобок — тоже распознаётся как «уже публикует».
        DelegateExpressionExecutionListener bare = mock(DelegateExpressionExecutionListener.class);
        when(bare.getExpressionText()).thenReturn("taskEventPublishingListener");

        ActivityImpl activity = mock(ActivityImpl.class);
        when(activity.getExecutionListeners(ExecutionListener.EVENTNAME_START)).thenReturn(List.of(bare));

        invoke((l, a) -> l.parseTask(null, null, a), activity);

        verify(activity, never()).addExecutionListener(
                eq(ExecutionListener.EVENTNAME_START), eq(taskEventPublishingListener));
    }

    @FunctionalInterface
    private interface ThrowingParse {
        void invoke(GlobalActivityNodeEventPublishingBpmnParseListener listener, ActivityImpl activity)
                throws Exception;
    }
}
