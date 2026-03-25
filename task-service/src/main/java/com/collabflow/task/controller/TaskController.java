package com.collabflow.task.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.collabflow.common.dto.EventsResponse;
import com.collabflow.common.dto.ProjectSummaryResponse;
import com.collabflow.common.dto.TaskCreateRequest;
import com.collabflow.common.dto.TaskResponse;
import com.collabflow.common.dto.TaskUpdateRequest;
import com.collabflow.common.enums.TaskPriority;
import com.collabflow.common.enums.TaskStatus;
import com.collabflow.common.web.security.AuthContext;
import com.collabflow.task.service.ProjectEventReplayService;
import com.collabflow.task.service.ProjectSummaryService;
import com.collabflow.task.service.TaskService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/workspaces/{workspaceId}/projects/{projectId}")
public class TaskController {

    private final TaskService taskService;
    private final ProjectSummaryService summaryService;
    private final ProjectEventReplayService eventReplayService;

    @GetMapping("/tasks")
    public ResponseEntity<List<TaskResponse>> list(@PathVariable UUID workspaceId, @PathVariable UUID projectId,
            @RequestParam(required = false) TaskStatus status,
            @RequestParam(required = false) UUID assignedTo,
            @RequestParam(required = false) TaskPriority priority) {
        UUID userId = AuthContext.currentUserId();
        return ResponseEntity.ok(taskService.listTasks(workspaceId, projectId, userId, AuthContext.currentToken(),
                status, assignedTo, priority));
    }

    @GetMapping("/tasks/{taskId}")
    public ResponseEntity<TaskResponse> get(@PathVariable UUID workspaceId, @PathVariable UUID projectId,
            @PathVariable UUID taskId) {
        UUID userId = AuthContext.currentUserId();
        return ResponseEntity.ok(taskService.getTask(workspaceId, projectId, taskId, userId,
                AuthContext.currentToken()));
    }

    @PostMapping("/tasks")
    public ResponseEntity<TaskResponse> create(@PathVariable UUID workspaceId, @PathVariable UUID projectId,
            @Valid @RequestBody TaskCreateRequest req) {
        UUID userId = AuthContext.currentUserId();
        return ResponseEntity.ok(taskService.createTask(workspaceId, projectId, userId, AuthContext.currentToken(),
                req));
    }

    @PatchMapping("/tasks/{taskId}")
    public ResponseEntity<TaskResponse> update(@PathVariable UUID workspaceId, @PathVariable UUID projectId,
            @PathVariable UUID taskId, @Valid @RequestBody TaskUpdateRequest req) {
        UUID userId = AuthContext.currentUserId();
        return ResponseEntity.ok(taskService.updateTask(workspaceId, projectId, taskId, userId,
                AuthContext.currentToken(), req));
    }

    @DeleteMapping("/tasks/{taskId}")
    public ResponseEntity<Void> delete(@PathVariable UUID workspaceId, @PathVariable UUID projectId,
            @PathVariable UUID taskId) {
        UUID userId = AuthContext.currentUserId();
        taskService.deleteTask(workspaceId, projectId, taskId, userId, AuthContext.currentToken());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/events")
    public ResponseEntity<EventsResponse> events(@PathVariable UUID workspaceId, @PathVariable UUID projectId,
            @RequestParam(defaultValue = "0") long afterSeq) {
        UUID userId = AuthContext.currentUserId();
        return ResponseEntity.ok(eventReplayService.getEvents(workspaceId, projectId, userId,
                AuthContext.currentToken(), afterSeq));
    }

    @GetMapping("/summary")
    public ResponseEntity<ProjectSummaryResponse> summary(@PathVariable UUID workspaceId,
            @PathVariable UUID projectId) {
        UUID userId = AuthContext.currentUserId();
        return ResponseEntity.ok(summaryService.getSummary(workspaceId, projectId, userId,
                AuthContext.currentToken()));
    }
}
