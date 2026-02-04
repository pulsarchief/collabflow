// task-service/src/main/java/com/collabflow/task/controller/TaskController.java
package com.collabflow.task.controller;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.collabflow.common.dto.TaskCreateRequest;
import com.collabflow.common.dto.TaskUpdateRequest;
import com.collabflow.task.model.Task;
import com.collabflow.task.security.AuthContext;
import com.collabflow.task.service.TaskService;

import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
public class TaskController {

    private final TaskService taskService;

    @GetMapping("/projects/{projectId}/tasks")
    public ResponseEntity<List<Task>> getTasksForProject(@PathVariable("projectId") UUID projectId) {
        UUID userId = AuthContext.currentUserId();


        taskService.getProject(projectId, userId);
        return ResponseEntity.ok(taskService.getTasksForProject(projectId));
    }

    @PostMapping("/tasks")
    public ResponseEntity<Task> createTask(
            @Valid @RequestBody TaskCreateRequest req) {

        UUID userId = AuthContext.currentUserId();

        Task t = taskService.createTask(req, userId);
        return ResponseEntity.ok(t);
    }

    @PatchMapping("/tasks/{taskId}")
    public ResponseEntity<Task> updateTask(
            @PathVariable("taskId") UUID taskId,
            @RequestParam("projectId") UUID projectId,
            @Valid @RequestBody TaskUpdateRequest req) {

        UUID userId = AuthContext.currentUserId();

        Task t = taskService.updateTask(taskId, projectId, req, userId);
        return ResponseEntity.ok(t);
    }
}
