package net.tyt.process.engine.delegate;

import org.camunda.bpm.engine.delegate.DelegateExecution;
import org.camunda.bpm.engine.delegate.JavaDelegate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * No-op {@link JavaDelegate} для IT-ресурсов (TASK-012, T-02, R11) — <b>test scope</b>.
 *
 * <p>Введён после удаления main-делегата {@code SampleAutoCompleteDelegate}
 * (ADR-002 рев. 2): IT-ресурсы, деплоящие serviceTask напрямую через
 * {@code RepositoryService} (обход нормализации), ссылаются на бин
 * {@code ${noOpTestDelegate}} — поведение авто-завершения этих процессов
 * сохраняется (узел входит и сразу выходит), покрытие node-событий на
 * «настоящих» serviceTask и валидность {@code camunda:class}/
 * {@code delegateExpression} в обновлённых IT (T-07) не теряется.
 *
 * <p>Подхватывается сканированием контекста при {@code @SpringBootTest}
 * (пакет {@code net.tyt.process.engine}); в main-коде не используется.
 */
@Component("noOpTestDelegate")
public class NoOpTestDelegate implements JavaDelegate {

    private static final Logger log = LoggerFactory.getLogger(NoOpTestDelegate.class);

    @Override
    public void execute(DelegateExecution execution) {
        log.debug("No-op test-делегат: node={}, processInstanceId={}",
                execution.getCurrentActivityId(), execution.getProcessInstanceId());
    }
}
