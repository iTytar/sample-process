package net.tyt.process.engine.controller;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import net.tyt.process.engine.dto.CompleteStepRequest;
import net.tyt.process.engine.dto.ProcessBpmnDto;
import net.tyt.process.engine.dto.ProcessDefinition;
import net.tyt.process.engine.dto.StartProcessRequest;
import net.tyt.process.engine.dto.StartProcessResponse;
import net.tyt.process.engine.service.ProcessService;
import net.tyt.process.engine.service.StepCompletionService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * REST API запуска процесса и управления определениями (design.md §7, §4.1/§4.2,
 * ADR-005, ADR-001/002, DEC-007/011; TASK-012 — «закончить шаг», ADR-004 рев. 2).
 *
 * <p>Тонкий контроллер: без бизнес-логики (NFR-06), на передачу в
 * {@link ProcessService} и {@link StepCompletionService}. {@code processKey} — путь;
 * пустой/blank проверяется в сервисе → {@code IllegalArgumentException} → 400
 * (path-параметр нельзя аннотировать {@code @Valid}-полями, design.md §7). Парт
 * {@code file} и опц. {@code name} также проверяются в сервисе (ADR-002, TASK-007).
 */
@RestController
@RequestMapping("/api/v1/processes")
public class ProcessController {

    private final ProcessService processService;
    private final StepCompletionService stepCompletionService;

    public ProcessController(ProcessService processService,
                             StepCompletionService stepCompletionService) {
        this.processService = processService;
        this.stepCompletionService = stepCompletionService;
    }

    /**
     * Список загруженных определений: {@code GET /api/v1/processes}.
     * Успех — {@code 200} + массив {@link ProcessDefinition} (последняя версия
     * каждого ключа, по убыванию времени деплоя). Ошибки — 500.
     */
    @GetMapping
    public ResponseEntity<List<ProcessDefinition>> listProcesses() {
        return ResponseEntity.ok(processService.listProcesses());
    }

    /**
     * Деплой BPMN по файлу: {@code POST /api/v1/processes} ({@code multipart/form-data}).
     * Успех — {@code 201} + {@link ProcessDefinition}.
     * Ошибки: 400 (пустой/неверный файл, невалидный BPMN, превышение размера,
     * отсутствующий парт), 500 (прочие ошибки движка, «не маскировать» ADR-002).
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ProcessDefinition> deployProcess(
            @RequestPart("file") MultipartFile file,
            @RequestParam(value = "name", required = false) String name) {
        ProcessDefinition created = processService.deployProcess(file, name);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    /**
     * Запуск процесса по ключу: {@code POST /api/v1/processes/{processKey}/start}.
     * Успех — {@code 202 Accepted} + {@link StartProcessResponse} (processInstanceId).
     * Ошибки: 400 (пустой/невалидный {@code processKey}, невалидный {@code taskId}),
     * 404 (процесс не задеплоен).
     *
     * <p><b>Расширение (TASK-008, ADR-001):</b> тело запроса — опциональное
     * ({@link StartProcessRequest}). При {@code taskId != null} процесс запускается
     * с businessKey/переменной {@code taskId}; без тела (или при {@code taskId =
     * null}) — прежнее поведение (обратная совместимость NFR-05).
     */
    @PostMapping("/{processKey}/start")
    public ResponseEntity<StartProcessResponse> start(
            @PathVariable("processKey") String processKey,
            @RequestBody(required = false) StartProcessRequest request) {
        UUID taskId = (request != null) ? request.taskId() : null;
        String processInstanceId = processService.startProcess(processKey, taskId);
        return ResponseEntity.accepted()
                .body(new StartProcessResponse(processInstanceId));
    }

    /**
     * Получение BPMN-XML последней версии определения:
     * {@code GET /api/v1/processes/{processKey}/bpmn} (design.md §4.1, ADR-002,
     * DEC-003, FR-03). Успех — {@code 200} + {@link ProcessBpmnDto}.
     * Ошибки: 400 (пустой/blank {@code processKey}), 404 (определение не
     * задеплоено), 500 (прочие ошибки движка, «не маскировать» ADR-002).
     */
    @GetMapping("/{processKey}/bpmn")
    public ResponseEntity<ProcessBpmnDto> getProcessBpmn(
            @PathVariable("processKey") String processKey) {
        return ResponseEntity.ok(processService.getProcessBpmn(processKey));
    }

    /**
     * «Закончить шаг»: {@code POST /api/v1/processes/{processInstanceId}/steps/complete}
     * (TASK-012, ADR-004 рев. 2, DEC-005/DEC-008 п.3). Та же обработка, что входной
     * топик {@code step-completions} (единый {@link StepCompletionService},
     * ADR-005 рев. 2); доступна через {@code process-gateway} (существующий маршрут
     * {@code /api/v1/processes/**}).
     *
     * <p>Тело — {@link CompleteStepRequest} ({@code step} обязателен, {@code comment}
     * опционален). Успех — {@code 204 No Content}. Ошибки: 400 (blank path-параметр —
     * в сервисе; {@code step} отсутствует/null или {@code step.id} blank —
     * Bean Validation; невалидное тело), 404 (нет активного инстанса / нет активного
     * шага с {@code step.id}), 500 (прочие ошибки движка).
     */
    @PostMapping("/{processInstanceId}/steps/complete")
    public ResponseEntity<Void> completeStep(
            @PathVariable("processInstanceId") String processInstanceId,
            @Valid @RequestBody CompleteStepRequest request) {
        stepCompletionService.completeStep(processInstanceId, request.step(), request.comment());
        return ResponseEntity.noContent().build();
    }

    /**
     * Каскадное удаление всех версий определения по ключу:
     * {@code DELETE /api/v1/processes/{processKey}} (design.md §4.2, ADR-003,
     * DEC-004, FR-04). Успех — {@code 204 No Content} (тело отсутствует).
     * Ошибки: 400 (пустой/blank {@code processKey}), 404 (нет определения/деплоя,
     * в т.ч. уже удалено), 500 (прочие ошибки движка, «не маскировать» ADR-003).
     */
    @DeleteMapping("/{processKey}")
    public ResponseEntity<Void> deleteProcess(
            @PathVariable("processKey") String processKey) {
        processService.deleteProcess(processKey);
        return ResponseEntity.noContent().build();
    }
}
