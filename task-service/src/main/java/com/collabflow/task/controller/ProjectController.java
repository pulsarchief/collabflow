package com.collabflow.task.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.collabflow.common.dto.ProjectCreateRequest;
import com.collabflow.common.dto.ProjectMemberRequest;
import com.collabflow.common.dto.ProjectMemberResponse;
import com.collabflow.common.dto.ProjectResponse;
import com.collabflow.common.dto.ProjectUpdateRequest;
import com.collabflow.common.web.security.AuthContext;
import com.collabflow.task.service.ProjectService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/workspaces/{workspaceId}/projects")
public class ProjectController {

    private final ProjectService projectService;

    @PostMapping
    public ResponseEntity<ProjectResponse> create(@PathVariable UUID workspaceId,
            @Valid @RequestBody ProjectCreateRequest req) {
        UUID userId = AuthContext.currentUserId();
        return ResponseEntity.ok(projectService.createProject(workspaceId, userId, AuthContext.currentToken(),
                req.getName(), req.getDescription(), req.getVisibility()));
    }

    @GetMapping
    public ResponseEntity<List<ProjectResponse>> list(@PathVariable UUID workspaceId) {
        UUID userId = AuthContext.currentUserId();
        return ResponseEntity.ok(projectService.listProjects(workspaceId, userId, AuthContext.currentToken()));
    }

    @GetMapping("/{projectId}")
    public ResponseEntity<ProjectResponse> get(@PathVariable UUID workspaceId, @PathVariable UUID projectId) {
        UUID userId = AuthContext.currentUserId();
        return ResponseEntity.ok(projectService.getProject(workspaceId, projectId, userId,
                AuthContext.currentToken()));
    }

    @PatchMapping("/{projectId}")
    public ResponseEntity<ProjectResponse> update(@PathVariable UUID workspaceId, @PathVariable UUID projectId,
            @Valid @RequestBody ProjectUpdateRequest req) {
        UUID userId = AuthContext.currentUserId();
        return ResponseEntity.ok(projectService.updateProject(workspaceId, projectId, userId,
                AuthContext.currentToken(), req.getName(), req.getDescription(), req.getVisibility()));
    }

    @DeleteMapping("/{projectId}")
    public ResponseEntity<Void> delete(@PathVariable UUID workspaceId, @PathVariable UUID projectId) {
        UUID userId = AuthContext.currentUserId();
        projectService.deleteProject(workspaceId, projectId, userId, AuthContext.currentToken());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{projectId}/members")
    public ResponseEntity<List<ProjectMemberResponse>> members(@PathVariable UUID workspaceId,
            @PathVariable UUID projectId) {
        UUID userId = AuthContext.currentUserId();
        return ResponseEntity.ok(projectService.listMembers(workspaceId, projectId, userId,
                AuthContext.currentToken()));
    }

    @PutMapping("/{projectId}/members/{userId}")
    public ResponseEntity<ProjectMemberResponse> putMember(@PathVariable UUID workspaceId,
            @PathVariable UUID projectId, @PathVariable UUID userId,
            @Valid @RequestBody ProjectMemberRequest req) {
        UUID actorId = AuthContext.currentUserId();
        return ResponseEntity.ok(projectService.putMember(workspaceId, projectId, actorId,
                AuthContext.currentToken(), userId, req.getRole()));
    }

    @DeleteMapping("/{projectId}/members/{userId}")
    public ResponseEntity<Void> removeMember(@PathVariable UUID workspaceId, @PathVariable UUID projectId,
            @PathVariable UUID userId) {
        UUID actorId = AuthContext.currentUserId();
        projectService.removeMember(workspaceId, projectId, actorId, AuthContext.currentToken(), userId);
        return ResponseEntity.noContent().build();
    }
}
