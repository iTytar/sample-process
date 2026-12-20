package net.tyt.process.engine.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.tyt.process.engine.dto.ProcessBpmnDto;
import net.tyt.process.engine.dto.ProcessDefinition;
import net.tyt.process.engine.exception.InvalidBpmnException;
import net.tyt.process.engine.exception.ProcessNotFoundException;
import org.camunda.bpm.engine.ProcessEngineException;
import org.camunda.bpm.engine.RepositoryService;
import org.camunda.bpm.engine.RuntimeService;
import org.camunda.bpm.engine.repository.Deployment;
import org.camunda.bpm.engine.repository.DeploymentBuilder;
import org.camunda.bpm.engine.runtime.ProcessInstance;
import org.camunda.bpm.model.bpmn.BpmnModelInstance;
import org.camunda.bpm.model.bpmn.instance.FlowNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

    private static final Logger log = LoggerFactory.getLogger(ProcessService.class);

    private final RuntimeService runtimeService;
    private final RepositoryService repositoryService;
    private final StepNormalizationService stepNormalizationService;

    public ProcessService(RuntimeService runtimeService,
                          RepositoryService repositoryService,
                          StepNormalizationService stepNormalizationService) {
        this.runtimeService = runtimeService;
        this.repositoryService = repositoryService;
        this.stepNormalizationService = stepNormalizationService;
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
        // Усиленный лог запуска (DELIVERY_REWORK): ключ определения, businessKey
        // (caller-provided) и результат — id инстанса процесса. INFO: пользователь
        // видит момент старта и связывает его с последующими STARTED/COMPLETED.
        log.info("Запуск процесса: processKey={}, processInstanceId={}, businessKey={}",
                processKey, processInstance.getProcessInstanceId(),
                processInstance.getBusinessKey());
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
     * Возвращает BPMN 2.0 XML последней версии определения по ключу
     * (design.md §4.1, ADR-002, DEC-003 — «Редактировать»).
     *
     * <p>Пустой/blank {@code processKey} → {@link IllegalArgumentException} (400);
     * определение с ключом не задеплоено → {@link ProcessNotFoundException} (404).
     * Прочие ошибки движка (чтение ресурса/конфигурация) НЕ маскируются — ошибка
     * запроса к движку пробрасывается наружу → generic → 500, чтобы реальная
     * причина не скрывалась ({@code getProcessModel} — не ошибка клиента).
     *
     * @param processKey ключ определения процесса
     * @return {@link ProcessBpmnDto} с содержимым BPMN последней версии (UTF-8)
     * @throws IllegalArgumentException если {@code processKey} пустой/blank (400)
     * @throws ProcessNotFoundException если определение не задеплоено (404)
     */
    public ProcessBpmnDto getProcessBpmn(String processKey) {
        validateProcessKey(processKey);
        org.camunda.bpm.engine.repository.ProcessDefinition definition =
                repositoryService.createProcessDefinitionQuery()
                        .processDefinitionKey(processKey)
                        .latestVersion()
                        .singleResult();
        if (definition == null) {
            throw new ProcessNotFoundException(processKey);
        }
        String bpmnXml = readProcessModel(definition.getId());
        return new ProcessBpmnDto(
                definition.getKey(),
                definition.getVersion(),
                definition.getDeploymentId(),
                definition.getResourceName(),
                bpmnXml);
    }

    /**
     * Каскадно удаляет ВСЕ версии определения по ключу (design.md §4.2, ADR-003,
     * DEC-004): для каждого найденного {@code deploymentId} — 
     * {@code deleteDeployment(id, cascade=true)} (все версии + инстансы + история).
     *
     * <p>Пустой/blank {@code processKey} → {@link IllegalArgumentException} (400);
     * нет деплоев/определений по ключу (в т.ч. уже удалено) →
     * {@link ProcessNotFoundException} (404). Ошибки движка при каскадном удалении
     * (целостность/конфигурация) НЕ маскируются → generic → 500 («не маскировать»,
     * наследует ADR-005 TASK-003).
     *
     * @param processKey ключ определения процесса
     * @throws IllegalArgumentException если {@code processKey} пустой/blank (400)
     * @throws ProcessNotFoundException если нет определения/деплоя по ключу (404)
     */
    public void deleteProcess(String processKey) {
        validateProcessKey(processKey);
        Set<String> deploymentIds = new LinkedHashSet<>();
        List<org.camunda.bpm.engine.repository.ProcessDefinition> definitions =
                repositoryService.createProcessDefinitionQuery()
                        .processDefinitionKey(processKey)
                        .list();
        for (org.camunda.bpm.engine.repository.ProcessDefinition definition : definitions) {
            deploymentIds.add(definition.getDeploymentId());
        }
        if (deploymentIds.isEmpty()) {
            throw new ProcessNotFoundException(processKey);
        }
        for (String deploymentId : deploymentIds) {
            repositoryService.deleteDeployment(deploymentId, true);
        }
    }

    /**
     * Проверяет {@code processKey} (пустой/blank → 400) — общий приём для
     * path-параметра (design.md §4.3, ADR-005 TASK-003): путь-параметр нельзя
     * аннотировать {@code @Valid}-полями, проверка в сервисе.
     *
     * @param processKey ключ процесса
     * @throws IllegalArgumentException если {@code processKey} {@code null}/blank
     */
    private void validateProcessKey(String processKey) {
        if (processKey == null || processKey.isBlank()) {
            throw new IllegalArgumentException("processKey не может быть пустым");
        }
    }

    /**
     * Читает BPMN-модель в UTF-8-строку из {@link InputStream} (ADR-002).
     *
     * <p>Ошибка чтения ресурса — сбой движка/конфигурации, а не запроса клиента,
     * поэтому НЕ переводится в 4xx: оборачивается в unchecked → generic → 500
     * («не маскировать», details в ERROR-логе).
     *
     * @param processDefinitionId идентификатор определения (для {@code getProcessModel})
     * @return содержимое BPMN 2.0 XML (UTF-8)
     * @throws IllegalStateException если ресурс не удалось прочитать (→ 500)
     */
    private String readProcessModel(String processDefinitionId) {
        try (InputStream is = repositoryService.getProcessModel(processDefinitionId)) {
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Не удалось прочитать BPMN-модель", e);
        }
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
     * <p><b>Нормализация (TASK-012, ADR-002 рев. 2):</b> после
     * {@code validateFile}, до {@code createDeployment()} —
     * {@link StepNormalizationService#normalize(byte[])}: каждый {@code serviceTask}
     * заменяется на {@code userTask} (единая стандартная реализация шагов, DEC-001);
     * в деплой уходят нормализованные байты под тем же именем ресурса.
     *
     * <p>Parse-ошибка невалидного BPMN (в т.ч. при нормализации) переводится в
     * {@link InvalidBpmnException} → 400 (ADR-002, «не маскировать»: это ошибка
     * запроса клиента, а не сбой движка). Прочая {@code ProcessEngineException} НЕ
     * перехватывается → generic → 500 (текущий обработчик), чтобы реальная причина
     * не скрывалась.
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
            // TASK-012 (ADR-002 рев. 2, DEC-001): единая стандартная реализация шагов —
            // нормализация serviceTask → userTask ДО createDeployment: деплоятся
            // нормализованные байты под тем же именем ресурса; parse-ошибка при
            // нормализации → InvalidBpmnException (400). enableDuplicateFiltering —
            // без изменений (нормализованные байты детерминированы → без дублей версий).
            byte[] normalizedBpmn = stepNormalizationService.normalize(file.getBytes());
            DeploymentBuilder builder = repositoryService.createDeployment()
                    .name(displayName)
                    .addInputStream(resourceName, new ByteArrayInputStream(normalizedBpmn))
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

        ProcessDefinition deployed = findDeployed(deployment);
        // Усиленный лог деплоя (DELIVERY_REWORK): id деплоя, ключ/версия/имя определения,
        // ресурс и перечень BPMN-узлов (имя(id)). INFO — видно при каждом деплое;
        // перечень узлов — DEBUG (может быть длинным). Без PII (NFR-04).
        log.info("Деплой процесса: deploymentId={}, key={}, version={}, name={}, resource={}",
                deployment.getId(), deployed.processKey(), deployed.version(),
                deployed.name(), deployed.resourceName());
        log.debug("Шаги (BPMN-узлы) процесса [{}]: {}", deployed.processKey(),
                nodeNames(deployment.getId()));
        return deployed;
    }

    /**
     * Перечисляет имена (и id) BPMN-узлов — {@code FlowNode} — определения по id
     * деплоя (design.md §4.2, ADR-002; DELIVERY_REWORK — наглядный перечень шагов).
     *
     * <p>Источник — {@code BpmnModelInstance} (модель Camunda); безопасно к отсутствию
     * модели/узлов: при недоступности возвращается пустой список (не маскируем ошибки
     * движка, но и не роняем деплой из-за диагностического перечисления).
     *
     * @param deploymentId идентификатор деплоя
     * @return список строк {@code "имя(id)"} узлов процесса
     */
    List<String> nodeNames(String deploymentId) {
        org.camunda.bpm.engine.repository.ProcessDefinition definition =
                repositoryService.createProcessDefinitionQuery()
                        .deploymentId(deploymentId)
                        .list()
                        .stream()
                        .findFirst()
                        .orElse(null);
        if (definition == null) {
            return List.of();
        }
        BpmnModelInstance model = repositoryService.getBpmnModelInstance(definition.getId());
        if (model == null) {
            return List.of();
        }
        return model.getModelElementsByType(FlowNode.class).stream()
                .map(node -> node.getName() == null || node.getName().isBlank()
                        ? node.getId()
                        : node.getName() + "(" + node.getId() + ")")
                .toList();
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
