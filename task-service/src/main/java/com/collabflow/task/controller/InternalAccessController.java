package com.collabflow.task.controller;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.collabflow.common.dto.InternalAccessResponse;
import com.collabflow.common.exception.ForbiddenException;
import com.collabflow.common.web.security.AuthContext;
import com.collabflow.task.service.ProjectAccessService;

import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/internal")
public class InternalAccessController {

    private final ProjectAccessService projectAccessService;

    @GetMapping("/projects/{projectId}/access/{userId}")
    public ResponseEntity<InternalAccessResponse> projectAccess(@PathVariable UUID projectId,
            @PathVariable UUID userId) {
        requireSelf(userId);
        var access = projectAccessService.resolveProjectById(projectId, userId, AuthContext.currentToken());
        return ResponseEntity.ok(InternalAccessResponse.builder()
                .projectId(projectId)
                .workspaceId(access.project().getWorkspaceId())
                .userId(userId)
                .workspaceStatus(access.workspace().workspaceStatus())
                .workspaceRole(access.workspace().workspaceRole())
                .effectiveRole(access.effectiveRole())
                .build());
    }

    @GetMapping("/workspaces/{workspaceId}/access/{userId}")
    public ResponseEntity<InternalAccessResponse> workspaceAccess(@PathVariable UUID workspaceId,
            @PathVariable UUID userId) {
        requireSelf(userId);
        var access = projectAccessService.resolveWorkspace(workspaceId, userId, AuthContext.currentToken());
        return ResponseEntity.ok(InternalAccessResponse.builder()
                .workspaceId(workspaceId)
                .userId(userId)
                .workspaceStatus(access.workspaceStatus())
                .workspaceRole(access.workspaceRole())
                .build());
    }

    private void requireSelf(UUID userId) {
        if (!AuthContext.currentUserId().equals(userId)) {
            throw new ForbiddenException("Not authorized for internal access lookup");
        }
    }
}
