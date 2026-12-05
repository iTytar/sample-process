package net.tyt.process.engine.service;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.tyt.process.engine.dto.ProcessDefinition;
import net.tyt.process.engine.exception.InvalidBpmnException;
import net.tyt.process.engine.exception.ProcessNotFoundException;
import org.camunda.bpm.engine.ProcessEngineException;
import org.camunda.bpm.engine.RepositoryService;
import org.camunda.bpm.engine.RuntimeService;
import org.camunda.bpm.engine.repository.Deployment;
import org.camunda.bpm.engine.repository.DeploymentBuilder;
import org.camunda.bpm.engine.runtime.ProcessInstance;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * Запуск процесса и управление определениями (design.md §7, §10, §4.1/§4.2, ADR-005, ADR-001/002).
 *
 * <p>Публичный контракт unit-тестов: {@link #startProcess(String)},
 * {@link #listProcesses()}, {@link #deployProcess(MultipartFile, String)}. Движок
 * доступен через бины, зарегистрированные в {@code config/ProcessEngineConfig}
 * ({@link RuntimeService}, {@link RepositoryService}, standalone-ядро, DEC-017).
 */
@Service
public class ProcessService {

    /** Расширения загружаемого BPMN-файла (DEC-002, design.md §4.2). */
    private static final String EXTENSION_BPMN = ".bpmn";
    private static final String EXTENSION_BPMN20 = ".bpmn20.xml";
    /** Максимальная длина опционального имени (design.md §4.3). */
    private static final int NAME_MAX_LENGTH = 255;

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
     * Прочие ошибки движка ({@code ProcessEngineException}) НЕ маскируются под 404 —
     * пробрасываются наружу и обрабатываются как 500 (design.md §7, ADR-005),
     * чтобы реальная причина (конфигурирование/DI/выполнение) не скрывалась.
     *
     * <p><b>Расширение (TASK-008, ADR-001, DEC-002):</b> при {@code taskId != null}
     * процесс запускается с {@code businessKey = taskId} и processVariable
     * {@code taskId} (ид доменной задачи). При {@code taskId == null} — прежнее
     * поведение ({@link RuntimeService#startProcessInstanceByKey(String)},
     * обратная совместимость NFR-05).
     *
     * @param processKey ключ определения процесса
     * @param taskId     id доменной задачи {@code process-model}; {@code null} —
     *                   запуск без привязки к задаче
     * @return идентификатор запущенного инстанса процесса (Camunda)
     */
    public String startProcess(String processKey, UUID taskId) {
        if (processKey == null || processKey.isBlank()) {
            throw new IllegalArgumentException("processKey не может быть пустым");
        }
        boolean deployed = repositoryService.createProcessDefinitionQuery()
                .processDefinitionKey(processKey)
                .count() > 0;
        if (!deployed) {
            throw new ProcessNotFoundException(processKey);
        }
        ProcessInstance processInstance;
        if (taskId != null) {
            // ADR-001: businessKey = id задачи + processVariable "taskId" = id задачи
            // (DEC-002); единый идентификатор для корреляции событий (ADR-002).
            processInstance = runtimeService.startProcessInstanceByKey(
                    processKey, taskId.toString(), Map.of("taskId", taskId.toString()));
        } else {
            processInstance = runtimeService.startProcessInstanceByKey(processKey);
        }
        return processInstance.getProcessInstanceId();
    }

    /**
     * Возвращает список актуальных (последних) определений процессов, по убыванию
     * времени деплоя (design.md §4.1, ADR-001).
     *
     * <p>Через {@code ProcessDefinitionQuery.latestVersion()} — ровно одна
     * (актуальная) запись на {@code processKey}; пагинации нет (ADR-001, полный
     * список). Ошибки запроса — generic → 500 (единый {@code ApiError}).
     *
     * @return список {@link ProcessDefinition} (маппинг явный, {@code deploymentTime} → {@link Instant})
     */
    public List<ProcessDefinition> listProcesses() {
        return repositoryService.createProcessDefinitionQuery()
                .latestVersion()
                .orderByDeploymentTime().desc()
                .list()
                .stream()
                .map(this::toDto)
                .toList();
    }

    /**
     * Время деплоя определения. Замечание (Q-DEV-02, TASK-007): интерфейс
     * {@code org.camunda.bpm.engine.repository.ProcessDefinition} в Camunda 7.24
     * НЕ предоставляет {@code getDeploymentTime()} (в отличие от предположения
     * design.md §4.1); время деплоя доступно на {@link Deployment}. Поэтому
     * значение резолвится через {@code deploymentId} (запрос по деплою).
     *
     * @param deploymentId идентификатор деплоя определения
     * @return {@link Instant} время деплоя (UTC), из {@link Deployment#getDeploymentTime()}
     */
    private Instant deploymentTime(String deploymentId) {
        Deployment deployment = repositoryService.createDeploymentQuery()
                .deploymentId(deploymentId)
                .singleResult();
        return deployment == null
                ? Instant.EPOCH
                : deployment.getDeploymentTime().toInstant();
    }

    /**
     * Деплоит загруженный BPMN-файл как новое (или уже существующее, при
     * идемпотентности с {@code enableDuplicateFiltering}) определение Camunda
     * (design.md §4.2, ADR-002).
     *
     * <p>Сервисные проверки (412, ADR-002): файл не {@code null}/пустой контент,
     * расширение {@code .bpmn}/{@code .bpmn20.xml}, опциональное {@code name}
     * ({@code blank} → {@code null}, {@code maxLength} 255). Параметр — как
     * {@code processKey} в ADR-005 TASK-003: парт {@code @Valid}-полями не
     * аннотируется, проверки в сервисе.
     *
     * <p>Parse-ошибка невалидного BPMN переводится в {@link InvalidBpmnException}
     * → 400 (ADR-002, «не маскировать»: это ошибка запроса клиента, а не сбой
     * движка). Прочая {@code ProcessEngineException} НЕ перехватывается → generic
     * → 500 (текущий обработчик), чтобы реальная причина не скрывалась.
     *
     * @param file BPMN-файл ({@code multipart}, обязательный)
     * @param name опциональное имя деплоя ({@code null}/{@code blank} → имя файла)
     * @return {@link ProcessDefinition} актуального определения после деплоя
     * @throws InvalidBpmnException если файл отсутствует/пуст/неверное расширение
     *                             либо BPMN повреждён/невалиден (400)
     */
    public ProcessDefinition deployProcess(MultipartFile file, String name) {
        validateFile(file);
        String resourceName = file.getOriginalFilename();
        String displayName = (name == null || name.isBlank()) ? resourceName : name;
        if (displayName == null || displayName.isBlank()) {
            throw new InvalidBpmnException("Имя файла не может быть пустым");
        }
        if (name != null && name.length() > NAME_MAX_LENGTH) {
            throw new InvalidBpmnException("Имя процесса не должно превышать " + NAME_MAX_LENGTH + " символов");
        }

        Deployment deployment;
        try {
            DeploymentBuilder builder = repositoryService.createDeployment()
                    .name(displayName)
                    .addInputStream(resourceName, file.getInputStream())
                    .enableDuplicateFiltering();
            deployment = builder.deploy();
        } catch (ProcessEngineException e) {
            // ADR-002: parse-ошибка невалидного BPMN → 400; прочие ошибки движка НЕ маскируем.
            if (isBpmnParseError(e)) {
                throw new InvalidBpmnException(e);
            }
            throw e;
        } catch (IOException e) {
            throw new InvalidBpmnException("Не удалось прочитать файл BPMN", e);
        }

        return findDeployed(deployment);
    }

    /**
     * Возвращает актуальное определение по идентификатору деплоя
     * {@code deploymentId} (design.md §4.2, ADR-002).
     *
     * @param deployment результат деплоя Camunda
     * @return {@link ProcessDefinition} определения деплоя
     * @throws ProcessEngineException если определение по деплою не найдено
     */
    private ProcessDefinition findDeployed(Deployment deployment) {
        return repositoryService.createProcessDefinitionQuery()
                .deploymentId(deployment.getId())
                .list()
                .stream()
                .findFirst()
                .map(this::toDto)
                .orElseThrow(() -> new ProcessEngineException(
                        "Определение не найдено для деплоя " + deployment.getId()));
    }

    /**
     * Определяет, является ли исключение движка parse-ошибкой BPMN-модели,
     * т.е. дефектом запроса клиента (невалидный/повреждённый BPMN), а не сбоем
     * движка (DEC-007, ADR-002).
     *
     * <p>Проверено экспериментально (ADR-002, TASK-007), два фактических типа:
     * <ul>
     *   <li>невалидная BPMN-модель (корректный XML, нарушенная структура) →
     *       {@code org.camunda.bpm.engine.ParseException} (подкласс
     *       {@code ProcessEngineException}, код ENGINE-09005 «Could not parse
     *       BPMN process»);</li>
     *   <li>файл, не являющийся корректным XML (мусорная строка с расширением
     *       {@code .bpmn}) → базовый {@code ProcessEngineException} с корневой
     *       причиной {@code org.xml.sax.SAXParseException} (код ENGINE-09003).</li>
     * </ul>
     *
     * <p>Оба случая — это ошибка запроса клиента («повреждённый BPMN», AC-05),
     * поэтому ловим и то и другое точечно (вариант B по DEC-007): либо тип
     * {@code ParseException}, либо {@code ProcessEngineException}, у которого в
     * цепочке причин есть {@code SAXParseException}. Другие ошибки движка
     * (конфигурация/DI/выполнение) НЕ маскируются — пробрасываются наружу →
     * generic → 500 («не маскировать», ADR-002, наследует ADR-005 TASK-003).
     *
     * @param e исключение движка
     * @return {@code true}, если это parse-ошибка BPMN-модели (дефект клиента)
     */
    private boolean isBpmnParseError(ProcessEngineException e) {
        // DEC-007 (вариант B): невалидная модель → ParseException (ENGINE-09005).
        if (e instanceof org.camunda.bpm.engine.ParseException) {
            return true;
        }
        // DEC-007 (вариант B): файл-не-XML → ProcessEngineException с причиной
        // SAXParseException (ENGINE-09003). Обходим всю цепочку причин, не
        // сворачивая произвольные ProcessEngineException в 400.
        for (Throwable cause = e.getCause(); cause != null; cause = cause.getCause()) {
            if (cause instanceof org.xml.sax.SAXParseException) {
                return true;
            }
        }
        return false;
    }

    /**
     * Явный маппинг {@code org.camunda.bpm.engine.repository.ProcessDefinition}
     * в публичный DTO {@link ProcessDefinition} (ADR-001, ADR-008 TASK-002).
     *
     * @param definition определение Camunda
     * @return {@link ProcessDefinition} (DTO)
     */
    private ProcessDefinition toDto(org.camunda.bpm.engine.repository.ProcessDefinition definition) {
        Instant deploymentTime = deploymentTime(definition.getDeploymentId());
        return new ProcessDefinition(
                definition.getKey(),
                definition.getName(),
                definition.getVersion(),
                deploymentTime,
                definition.getDeploymentId(),
                definition.getResourceName());
    }

    /**
     * Проверки загружаемого файла (ADR-002): не {@code null}, непустой контент,
     * расширение {@code .bpmn}/{@code .bpmn20.xml}.
     *
     * @param file загруженный {@link MultipartFile}
     * @throws InvalidBpmnException если файл отсутствует/пуст/неверное расширение
     */
    private void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new InvalidBpmnException("Не указан файл BPMN");
        }
        String resourceName = file.getOriginalFilename();
        if (resourceName == null || resourceName.isBlank()) {
            throw new InvalidBpmnException("Имя файла BPMN не указано");
        }
        String lower = resourceName.toLowerCase();
        if (!(lower.endsWith(EXTENSION_BPMN) || lower.endsWith(EXTENSION_BPMN20))) {
            throw new InvalidBpmnException(
                    "Допустимые расширения файла: .bpmn или .bpmn20.xml");
        }
    }
}
