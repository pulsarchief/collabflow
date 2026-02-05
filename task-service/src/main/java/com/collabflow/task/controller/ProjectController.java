package com.collabflow.task.controller;

import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.collabflow.common.dto.ProjectCreateRequest;
import com.collabflow.task.model.Project;
import com.collabflow.task.security.AuthContext;
import com.collabflow.task.service.TaskService;

import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/projects")
public class ProjectController {

    private final TaskService taskService;

    @PostMapping
    public ResponseEntity<?> createProject(
            @Valid @RequestBody ProjectCreateRequest req) {

        UUID ownerId = AuthContext.currentUserId();
        Project p = taskService.createProject(req, ownerId);
        return ResponseEntity.ok(p);
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getProject(@PathVariable("id") UUID id) {
        UUID ownerId = AuthContext.currentUserId();
        return ResponseEntity.ok(taskService.getProject(id, ownerId));
    }

    @GetMapping("/{id}/owns")
    public boolean owns(@PathVariable UUID id) {
        UUID userId = AuthContext.currentUserId();

        Project project = taskService.getProject(id);
        return project.getOwnerId() .equals(userId);

    }
}
