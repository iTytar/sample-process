package net.tyt.process.model.controller;

import java.net.URI;
import java.util.UUID;

import jakarta.validation.Valid;

import net.tyt.process.model.dto.TaskCreateRequest;
import net.tyt.process.model.dto.TaskHistoryResponse;
import net.tyt.process.model.dto.TaskResponse;
import net.tyt.process.model.dto.TaskStateChangeRequest;
import net.tyt.process.model.dto.TaskStateResponse;
import net.tyt.process.model.service.TaskService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST API задач (design.md §7.1, порт 8081 — DEC-006).
 * Тонкий контроллер: без бизнес-логики (design.md §8).
 */
@RestController
@RequestMapping("/api/v1/tasks")
public class TaskController {

    private final TaskService taskService;

    public TaskController(TaskService taskService) {
        this.taskService = taskService;
    }

    /** 1. POST /api/v1/tasks → 201, Location: /api/v1/tasks/{id} (design.md §7.1). */
    @PostMapping
    public ResponseEntity<TaskResponse> create(@Valid @RequestBody TaskCreateRequest request) {
        TaskResponse response = taskService.createTask(request);
        return ResponseEntity
                .created(URI.create("/api/v1/tasks/" + response.id()))
                .body(response);
    }

    /** 2. GET /api/v1/tasks/{id} → 200, TaskResponse. */
    @GetMapping("/{id}")
    public TaskResponse get(@PathVariable("id") UUID id) {
        return taskService.getTask(id);
    }

    /** 3. GET /api/v1/tasks/{id}/history → 200, TaskHistoryResponse (хронологически). */
    @GetMapping("/{id}/history")
    public TaskHistoryResponse getHistory(@PathVariable("id") UUID id) {
        return taskService.getHistory(id);
    }

    /** 4. GET /api/v1/tasks/{id}/state → 200, TaskStateResponse (последняя запись истории). */
    @GetMapping("/{id}/state")
    public TaskStateResponse getState(@PathVariable("id") UUID id) {
        return taskService.getCurrentState(id);
    }

    /** 5. PUT /api/v1/tasks/{id}/state → 200, новое текущее состояние (append-only). */
    @PutMapping("/{id}/state")
    public TaskStateResponse changeState(@PathVariable("id") UUID id,
                                         @Valid @RequestBody TaskStateChangeRequest request) {
        return taskService.changeState(id, request);
    }
}
