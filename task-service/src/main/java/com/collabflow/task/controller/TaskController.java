package com.collabflow.task.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.collabflow.common.dto.TaskCreateRequest;
import com.collabflow.common.dto.TaskResponse;
import com.collabflow.common.dto.TaskUpdateRequest;
import com.collabflow.common.web.security.AuthContext;
import com.collabflow.task.service.TaskService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
public class TaskController {

    private final TaskService taskService;

    @GetMapping("/projects/{projectId}/tasks")
    public ResponseEntity<List<TaskResponse>> getTasksForProject(@PathVariable("projectId") UUID projectId) {
        UUID userId = AuthContext.currentUserId();
        taskService.getProject(projectId, userId);
        return ResponseEntity.ok(taskService.getTasksForProject(projectId));
    }

    @PostMapping("/tasks")
    public ResponseEntity<TaskResponse> createTask(@Valid @RequestBody TaskCreateRequest req) {
        UUID userId = AuthContext.currentUserId();
        return ResponseEntity.ok(taskService.createTask(req, userId));
    }

    @PatchMapping("/tasks/{taskId}")
    public ResponseEntity<TaskResponse> updateTask(
            @PathVariable("taskId") UUID taskId,
            @RequestParam("projectId") UUID projectId,
            @Valid @RequestBody TaskUpdateRequest req) {
        UUID userId = AuthContext.currentUserId();
        return ResponseEntity.ok(taskService.updateTask(taskId, projectId, req, userId));
    }
}
