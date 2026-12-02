package net.tyt.process.engine.controller;

import net.tyt.process.engine.dto.StartProcessResponse;
import net.tyt.process.engine.service.ProcessService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST API запуска процесса (design.md §7, ADR-005, DEC-007/011).
 *
 * <p>Тонкий контроллер: без бизнес-логики (NFR-06), на передачу в
 * {@link ProcessService}. {@code processKey} — путь; пустой/blank проверяется
 * в сервисе → {@code IllegalArgumentException} → 400 (path-параметр нельзя
 * аннотировать {@code @Valid}-полями, design.md §7).
 */
@RestController
@RequestMapping("/api/v1/processes")
public class ProcessController {

    private final ProcessService processService;

    public ProcessController(ProcessService processService) {
        this.processService = processService;
    }

    /**
     * Запуск процесса по ключу: {@code POST /api/v1/processes/{processKey}/start}.
     * Успех — {@code 202 Accepted} + {@link StartProcessResponse} (processInstanceId).
     * Ошибки: 400 (пустой/невалидный {@code processKey}), 404 (процесс не задеплоен).
     */
    @PostMapping("/{processKey}/start")
    public ResponseEntity<StartProcessResponse> start(
            @PathVariable("processKey") String processKey) {
        String processInstanceId = processService.startProcess(processKey);
        return ResponseEntity.accepted()
                .body(new StartProcessResponse(processInstanceId));
    }
}
