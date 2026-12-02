package net.tyt.process.engine.service;

import net.tyt.process.engine.exception.ProcessNotFoundException;
import org.camunda.bpm.engine.ProcessEngineException;
import org.camunda.bpm.engine.RepositoryService;
import org.camunda.bpm.engine.RuntimeService;
import org.camunda.bpm.engine.runtime.ProcessInstance;
import org.springframework.stereotype.Service;

/**
 * Запуск процесса по ключу (design.md §7, §10, ADR-005).
 *
 * <p>Публичный контракт unit-тестов: {@link #startProcess(String)}. Движок
 * доступен через бины, зарегистрированные в {@code config/ProcessEngineConfig}
 * ({@link RuntimeService}, {@link RepositoryService}, standalone-ядро, DEC-017).
 */
@Service
public class ProcessService {

    private final RuntimeService runtimeService;
    private final RepositoryService repositoryService;

    public ProcessService(RuntimeService runtimeService, RepositoryService repositoryService) {
        this.runtimeService = runtimeService;
        this.repositoryService = repositoryService;
    }

    /**
     * Запускает процесс по ключу {@code processKey} и возвращает
     * {@code processInstanceId}.
     *
     * <p>Пустой/blank {@code processKey} → {@link IllegalArgumentException} (400);
     * определение не задеплоено → {@link ProcessNotFoundException} (404, ADR-005).
     */
    public String startProcess(String processKey) {
        if (processKey == null || processKey.isBlank()) {
            throw new IllegalArgumentException("processKey не может быть пустым");
        }
        boolean deployed = repositoryService.createProcessDefinitionQuery()
                .processDefinitionKey(processKey)
                .count() > 0;
        if (!deployed) {
            throw new ProcessNotFoundException(processKey);
        }
        try {
            ProcessInstance processInstance =
                    runtimeService.startProcessInstanceByKey(processKey);
            return processInstance.getProcessInstanceId();
        } catch (ProcessEngineException e) {
            // запасной случай: определение не найдено движком — трактуем как 404
            throw new ProcessNotFoundException(processKey);
        }
    }
}
