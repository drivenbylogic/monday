package com.monday.app.project.controller;

import com.monday.app.project.entity.Task;
import com.monday.app.project.entity.TaskComment;
import com.monday.app.project.service.TaskCommentService;
import com.monday.app.project.service.TaskService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tasks")
public class TaskController {

    private final TaskService taskService;
    private final TaskCommentService taskCommentService;

    public TaskController(TaskService taskService, TaskCommentService taskCommentService) {
        this.taskService = taskService;
        this.taskCommentService = taskCommentService;
    }

    @PostMapping
    public ResponseEntity<Task> createTask(@Valid @RequestBody Task task) {
        Task created = taskService.create(task);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping
    public ResponseEntity<List<Task>> getTasks(
            @RequestParam(required = false) UUID projectId,
            @RequestParam(required = false) UUID milestoneId,
            @RequestParam(required = false) UUID eventId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false, defaultValue = "30") Integer size) {
        
        if (projectId != null) {
            return ResponseEntity.ok(taskService.getByProjectId(projectId));
        } else if (milestoneId != null) {
            return ResponseEntity.ok(taskService.getByMilestoneId(milestoneId));
        } else if (eventId != null) {
            return ResponseEntity.ok(taskService.getByEventId(eventId));
        } else if (status != null && !status.isBlank()) {
            return ResponseEntity.ok(taskService.getByStatus(status));
        } else if (page != null) {
            int pageSize = (size != null && size > 0) ? size : 30;
            List<Task> tasks = taskService.getPaged(page, pageSize);
            int total = taskService.countAll();
            return ResponseEntity.ok()
                    .header("X-Total-Count", String.valueOf(total))
                    .header("X-Page-Number", String.valueOf(page))
                    .header("X-Page-Size", String.valueOf(pageSize))
                    .body(tasks);
        }
        
        return ResponseEntity.ok(taskService.getAll());
    }

    @GetMapping("/{id}")
    public ResponseEntity<Task> getTaskById(@PathVariable UUID id) {
        return ResponseEntity.ok(taskService.getById(id));
    }

    @PutMapping("/{id}")
    public ResponseEntity<Task> updateTask(@PathVariable UUID id, @RequestBody Task task) {
        return ResponseEntity.ok(taskService.update(id, task));
    }

    @PatchMapping("/{id}")
    public ResponseEntity<Task> patchTask(@PathVariable UUID id, @RequestBody Task task) {
        return ResponseEntity.ok(taskService.update(id, task));
    }

    public record TaskFreezeRequest(Integer days) {}

    @PostMapping("/{id}/freeze")
    public ResponseEntity<Task> freezeTask(
            @PathVariable UUID id,
            @RequestBody(required = false) TaskFreezeRequest req) {
        int days = (req != null && req.days() != null) ? req.days() : 1;
        return ResponseEntity.ok(taskService.freeze(id, days));
    }

    @PostMapping("/{id}/unfreeze")
    public ResponseEntity<Task> unfreezeTask(@PathVariable UUID id) {
        return ResponseEntity.ok(taskService.unfreeze(id));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteTask(@PathVariable UUID id) {
        taskService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/occurrences")
    public ResponseEntity<Task> generateOccurrence(@PathVariable UUID id, @RequestParam Instant dueAt) {
        Task occurrence = taskService.generateOccurrence(id, dueAt);
        return ResponseEntity.status(HttpStatus.CREATED).body(occurrence);
    }

    @GetMapping("/{id}/occurrences")
    public ResponseEntity<List<Task>> getOccurrences(@PathVariable UUID id) {
        return ResponseEntity.ok(taskService.getOccurrences(id));
    }

    @GetMapping("/{id}/subtasks")
    public ResponseEntity<List<Task>> getSubtasks(@PathVariable UUID id) {
        return ResponseEntity.ok(taskService.getOccurrences(id));
    }

    public record TaskCommentRequest(String content) {}

    @GetMapping("/{id}/comments")
    public ResponseEntity<List<TaskComment>> getComments(@PathVariable UUID id) {
        return ResponseEntity.ok(taskCommentService.getComments(id));
    }

    @PostMapping("/{id}/comments")
    public ResponseEntity<TaskComment> createComment(
            @PathVariable UUID id,
            @RequestBody TaskCommentRequest req) {
        TaskComment created = taskCommentService.createComment(id, req != null ? req.content() : null);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{id}/comments/{commentId}")
    public ResponseEntity<TaskComment> updateComment(
            @PathVariable UUID id,
            @PathVariable UUID commentId,
            @RequestBody TaskCommentRequest req) {
        return ResponseEntity.ok(taskCommentService.updateComment(id, commentId, req != null ? req.content() : null));
    }

    @DeleteMapping("/{id}/comments/{commentId}")
    public ResponseEntity<Void> deleteComment(
            @PathVariable UUID id,
            @PathVariable UUID commentId) {
        taskCommentService.deleteComment(id, commentId);
        return ResponseEntity.noContent().build();
    }
}
