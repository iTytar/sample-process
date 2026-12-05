package net.tyt.process.model.controller;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import net.tyt.process.model.dto.Task;
import net.tyt.process.model.dto.TaskPage;
import net.tyt.process.model.dto.TaskProcessLink;
import net.tyt.process.model.dto.TaskState;
import net.tyt.process.model.exception.InvalidPaginationException;
import net.tyt.process.model.service.TaskService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST API задач (design.md §7.1, порт 8081 — DEC-006).
 * Тонкий контроллер: без бизнес-логики (design.md §8).
 * Тела запросов и ответов — ровно 2 DTO (ADR-008).
 */
@RestController
@RequestMapping("/api/v1/tasks")
public class TaskController {

    private final TaskService taskService;

    public TaskController(TaskService taskService) {
        this.taskService = taskService;
    }

    /** 1. POST /api/v1/tasks → 201, Location: /api/v1/tasks/{id}, тело — Task (§7.1). */
    @PostMapping
    public ResponseEntity<Task> create(@Valid @RequestBody Task request) {
        Task response = taskService.createTask(request);
        return ResponseEntity
                .created(URI.create("/api/v1/tasks/" + response.id()))
                .body(response);
    }

    /**
     * 6. GET /api/v1/tasks?page=..&size=.. → 200, {@link TaskPage}
     * (список задач с текущим состоянием, design.md §4, ADR-001).
     *
     * <p>Валидация/нормализация (design.md §4.1, §6.3): {@code page} ≥ 0
     * (default 0), {@code size} 1..100 (default 20; &gt; 100 обрезается до 100).
     * {@code page < 0} / {@code size <= 0} → {@link InvalidPaginationException}
     * (→ 400); нечисловое значение → штатная {@code 400} через существующий
     * {@code MethodArgumentTypeMismatchException}-обработчик.
     */
    @GetMapping
    public TaskPage list(@RequestParam(defaultValue = "0") int page,
                         @RequestParam(defaultValue = "20") int size) {
        if (page < 0) {
            throw new InvalidPaginationException("page");
        }
        if (size <= 0 || size > 100) {
            if (size > 100) {
                size = 100;
            } else {
                throw new InvalidPaginationException("size");
            }
        }
        return taskService.listTasks(page, size);
    }

    /** 2. GET /api/v1/tasks/{id} → 200, Task. */
    @GetMapping("/{id}")
    public Task get(@PathVariable("id") UUID id) {
        return taskService.getTask(id);
    }

    /** 3. GET /api/v1/tasks/{id}/history → 200, JSON-массив TaskState[] по seq ASC. */
    @GetMapping("/{id}/history")
    public List<TaskState> getHistory(@PathVariable("id") UUID id) {
        return taskService.getHistory(id);
    }

    /** 4. GET /api/v1/tasks/{id}/state → 200, TaskState (запись с max(seq)). */
    @GetMapping("/{id}/state")
    public TaskState getState(@PathVariable("id") UUID id) {
        return taskService.getCurrentState(id);
    }

    /** 5. PUT /api/v1/tasks/{id}/state → 200, новая запись (append-only, seq = max+1). */
    @PutMapping("/{id}/state")
    public TaskState changeState(@PathVariable("id") UUID id,
                                 @Valid @RequestBody TaskState request) {
        return taskService.changeState(id, request);
    }

    /**
     * 7. POST /api/v1/tasks/{id}/process → 200, {@link Task} (ADR-007, ревизия 2):
     * обратная связь запуска — пишет {@code processKey}/{@code processInstanceId}
     * на задаче + запись «НЕ ОПРЕДЕЛЕНО» (AC-09); повторный вызов при уже
     * установленном {@code processInstanceId} → 409 (защита от повторного
     * запуска, AC-08). Вызывается UI сразу после {@code 202} от {@code start}.
     */
    @PostMapping("/{id}/process")
    public Task associateProcess(@PathVariable("id") UUID id,
                                 @Valid @RequestBody TaskProcessLink request) {
        return taskService.associateProcess(id, request);
    }
}
