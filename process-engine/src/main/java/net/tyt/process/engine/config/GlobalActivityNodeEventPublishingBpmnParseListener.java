package net.tyt.process.engine.config;

import java.util.List;

import net.tyt.process.engine.listener.TaskEventPublishingListener;
import org.camunda.bpm.engine.delegate.ExecutionListener;
import org.camunda.bpm.engine.impl.bpmn.listener.DelegateExpressionExecutionListener;
import org.camunda.bpm.engine.impl.bpmn.listener.ExpressionExecutionListener;
import org.camunda.bpm.engine.impl.bpmn.parser.AbstractBpmnParseListener;
import org.camunda.bpm.engine.impl.pvm.process.ActivityImpl;
import org.camunda.bpm.engine.impl.pvm.process.ScopeImpl;
import org.camunda.bpm.engine.impl.util.xml.Element;
import org.springframework.stereotype.Component;

/**
 * Глобальный parse-listener: автопростановка node-level {@link ExecutionListener}
 * {@code start}/{@code end} на <b>все task-семантические activity-узлы</b> при
 * парсинге BPMN (design.md §3.7, ADR-013 Accepted, DEC-009/DEC-010/DEC-011).
 *
 * <p>Проблема (DEC-009): node-level события {@code STARTED}/{@code COMPLETED}
 * публиковались только на узле {@code sampleTask} — ручной
 * {@code camunda:executionListener} ({@code ${taskEventPublishingListener}}) в BPMN.
 * Добавленные моделлером узлы (например userTask «Шаг 3») такого слушателя не имели →
 * для них {@code STARTED}/{@code COMPLETED} с именем шага не приходили (симптом
 * «процесс остановился после шага 1»). Требование (DEC-010): node-события должны
 * публиковаться для всех узлов глобально, без ручного проставления в BPMN.
 *
 * <p>Механизм — {@link AbstractBpmnParseListener}, переопределяющий per-тип методы
 * парсинга task-семантических узлов; каждый делегирует в общий
 * {@link #addNodeExecutionListeners(ActivityImpl)}, который добавляет существующий
 * Spring-бин {@link TaskEventPublishingListener} на {@code start} ({@code STARTED})
 * и {@code end} ({@code COMPLETED}) узла. Такой бин уже публикует node-level события
 * с корректным {@code taskName} (источник — {@code getCurrentActivityName()} с
 * fallback на id, ADR-011); parse-listener лишь гарантирует его вызов на каждом узле.
 *
 * <p><b>Охват (DEC-011) — task-семантические activity-узлы</b> (жизненный цикл
 * входа/выхода, для которых осмыслен node-level {@code STARTED}/{@code COMPLETED}):
 * {@code userTask}, {@code serviceTask}, {@code scriptTask}, {@code manualTask},
 * {@code businessRuleTask}, {@code receiveTask}, {@code sendTask}, {@code task},
 * {@code callActivity}, {@code subProcess}, {@code transaction}. Структурные элементы
 * ({@code startEvent}, {@code endEvent}, {@code gateway}*, {@code sequenceFlow},
 * {@code boundaryEvent}, {@code intermediate*Event}) <b>не охватываются</b> — их
 * перечитывающие методы здесь не переопределяются.
 *
 * <p><b>Защита от дублирования (ADR-013 §5):</b> перед добавлением helper проверяет,
 * не присутствует ли на {@code start}/{@code end} уже {@link TaskEventPublishingListener}
 * — как по тождеству с инжектируемым бином, так и по delegate-выражению
 * {@code ${taskEventPublishingListener}} ручного {@code camunda:executionListener}
 * (иначе ручной слушатель, обёрнутый Camunda в
 * {@link DelegateExpressionExecutionListener}, «проскальзывал» мимо проверки.
 * Путь — {@code List.contains(bean)} по идентичности — и узел публиковал дважды;
 * см. {@link #hasTaskEventPublishingListener}). Это страховка при переносе старых
 * и внешне задеплоенных BPMN, где ручной node-listener ещё остался (целевое
 * состояние — BPMN без ручных node-listener'ов, вычищены в T-15).
 *
 * <p>Регистрируется на standalone-конфиге через
 * {@link ProcessEngineConfig#springProcessEngineConfiguration} —
 * {@code setCustomPreBPMNParseListeners(List.of(...))} (ADR-013 §2); {@code pre}-путь
 * соответствует официальному примеру Camunda (добавление execution listener в
 * {@code parse*} работает в pre).
 */
@Component
public class GlobalActivityNodeEventPublishingBpmnParseListener extends AbstractBpmnParseListener {

    /**
     * Имя Spring-бина {@link TaskEventPublishingListener} в контексте движка
     * ({@code @Component("taskEventPublishingListener")}). Именно на этот бин
     * ссылается ручной {@code camunda:executionListener delegateExpression}
     * {@code ${taskEventPublishingListener}} в старых/внешне задеплоенных BPMN.
     * Используется для детекции уже присутствующего node-публикующего слушателя
     * (по delegateExpression), чтобы не продублировать публикацию (ADR-013 §5,
     * риск №6 — двойная публикация node-событий на «шаг 2»).
     */
    private static final String TASK_EVENT_PUBLISHING_LISTENER_BEAN = "taskEventPublishingListener";

    private final TaskEventPublishingListener taskEventPublishingListener;

    public GlobalActivityNodeEventPublishingBpmnParseListener(
            TaskEventPublishingListener taskEventPublishingListener) {
        this.taskEventPublishingListener = taskEventPublishingListener;
    }

    @Override
    public void parseUserTask(Element userTaskElement, ScopeImpl scope, ActivityImpl activity) {
        addNodeExecutionListeners(activity);
    }

    @Override
    public void parseServiceTask(Element serviceTaskElement, ScopeImpl scope, ActivityImpl activity) {
        addNodeExecutionListeners(activity);
    }

    @Override
    public void parseScriptTask(Element scriptTaskElement, ScopeImpl scope, ActivityImpl activity) {
        addNodeExecutionListeners(activity);
    }

    @Override
    public void parseManualTask(Element manualTaskElement, ScopeImpl scope, ActivityImpl activity) {
        addNodeExecutionListeners(activity);
    }

    @Override
    public void parseBusinessRuleTask(Element businessRuleTaskElement, ScopeImpl scope, ActivityImpl activity) {
        addNodeExecutionListeners(activity);
    }

    @Override
    public void parseReceiveTask(Element receiveTaskElement, ScopeImpl scope, ActivityImpl activity) {
        addNodeExecutionListeners(activity);
    }

    @Override
    public void parseSendTask(Element sendTaskElement, ScopeImpl scope, ActivityImpl activity) {
        addNodeExecutionListeners(activity);
    }

    @Override
    public void parseTask(Element taskElement, ScopeImpl scope, ActivityImpl activity) {
        addNodeExecutionListeners(activity);
    }

    @Override
    public void parseCallActivity(Element callActivityElement, ScopeImpl scope, ActivityImpl activity) {
        addNodeExecutionListeners(activity);
    }

    @Override
    public void parseSubProcess(Element subProcessElement, ScopeImpl scope, ActivityImpl activity) {
        addNodeExecutionListeners(activity);
    }

    @Override
    public void parseTransaction(Element transactionElement, ScopeImpl scope, ActivityImpl activity) {
        addNodeExecutionListeners(activity);
    }

    /**
     * Единый helper: добавляет {@link TaskEventPublishingListener} на {@code start}
     * ({@code STARTED}) и {@code end} ({@code COMPLETED}) узла, если его ещё нет —
     * защита от двойной публикации при остатке ручного node-listener'а (ADR-013 §5).
     *
     * @param activity task-семантический activity-узел (не {@code null})
     */
    private void addNodeExecutionListeners(ActivityImpl activity) {
        if (activity == null) {
            return;
        }
        addNodeExecutionListenerIfAbsent(activity, ExecutionListener.EVENTNAME_START);
        addNodeExecutionListenerIfAbsent(activity, ExecutionListener.EVENTNAME_END);
    }

    private void addNodeExecutionListenerIfAbsent(ActivityImpl activity, String eventName) {
        List<ExecutionListener> existing = activity.getExecutionListeners(eventName);
        if (existing == null || !hasTaskEventPublishingListener(existing)) {
            activity.addExecutionListener(eventName, taskEventPublishingListener);
        }
    }

    /**
     * Определяет, есть ли на узле уже node-уровневый {@link ExecutionListener},
     * который публикует события через {@link TaskEventPublishingListener}.
     *
     * <p><b>Почему недостаточно {@code contains(taskEventPublishingListener)}:</b>
     * ручной {@code camunda:executionListener delegateExpression=
     * "${taskEventPublishingListener}"} парсится Camunda в экземпляр
     * {@link DelegateExpressionExecutionListener} (или {@link ExpressionExecutionListener})
     * — <b>другой объект</b>, оборачивающий выражение. Класс не переопределяет
     * {@code equals()}, поэтому {@code List.contains(bean)} (сравнение по
     * идентичности) возвращает {@code false}, и глобальный parse-listener добавляет
     * свой слушатель → <b>двойная публикация</b> {@code STARTED}/{@code COMPLETED}
     * (риск №6 ADR-013, дефект «шаг 2» во внешне задеплоенной
     * {@code user-v5-process.bpmn}).
     *
     * <p><b>Решение:</b> помимо тождества с инжектируемым бином распознаём
     * уже присутствующий слушатель по <b>тексту delegate-выражения</b>, ссылающемуся
     * на тот же Spring-бин ({@code ${taskEventPublishingListener}}); в этом случае
     * повторное добавление пропускается. Узлы <b>без</b> ручного слушателя (в т.ч.
     * {@code sample-process.bpmn}, где ручные node-listener'ы вычищены — T-15)
     * по-прежнему получают глобальный слушатель ровно один раз.
     */
    private boolean hasTaskEventPublishingListener(List<ExecutionListener> existing) {
        if (existing == null) {
            return false;
        }
        for (ExecutionListener listener : existing) {
            if (listener == taskEventPublishingListener) {
                return true;
            }
            String expressionText = expressionTextOf(listener);
            if (expressionText != null
                    && TASK_EVENT_PUBLISHING_LISTENER_BEAN.equals(stripExpressionBody(expressionText))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Извлекает текст delegate-expression из Camunda-обёрток node-слушателя, если
     * {@code listener} — одна из них; иначе {@code null}.
     */
    private String expressionTextOf(ExecutionListener listener) {
        if (listener instanceof DelegateExpressionExecutionListener delegateExpression) {
            return delegateExpression.getExpressionText();
        }
        if (listener instanceof ExpressionExecutionListener expression) {
            return expression.getExpressionText();
        }
        return null;
    }

    /**
     * Нормализует {@code ${beanName}} / {@code #{beanName}} / {@code beanName} к
     * чистому имени бина {@code beanName}.
     */
    private static String stripExpressionBody(String expressionText) {
        String text = expressionText == null ? "" : expressionText.trim();
        if ((text.startsWith("${") || text.startsWith("#{")) && text.endsWith("}")) {
            return text.substring(2, text.length() - 1).trim();
        }
        return text;
    }
}
