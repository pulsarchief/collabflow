package com.collabflow.user.controller;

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
import org.springframework.web.bind.annotation.RestController;

import com.collabflow.common.dto.WorkspaceCreateRequest;
import com.collabflow.common.dto.WorkspaceResponse;
import com.collabflow.common.dto.WorkspaceUpdateRequest;
import com.collabflow.common.web.security.AuthContext;
import com.collabflow.user.service.WorkspaceService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/workspaces")
public class WorkspaceController {

    private final WorkspaceService workspaceService;

    @PostMapping
    public ResponseEntity<WorkspaceResponse> create(@Valid @RequestBody WorkspaceCreateRequest req) {
        UUID userId = AuthContext.currentUserId();
        return ResponseEntity.ok(workspaceService.createWorkspace(userId, req.getName()));
    }

    @GetMapping
    public ResponseEntity<List<WorkspaceResponse>> list() {
        UUID userId = AuthContext.currentUserId();
        return ResponseEntity.ok(workspaceService.listWorkspaces(userId));
    }

    @GetMapping("/{workspaceId}")
    public ResponseEntity<WorkspaceResponse> get(@PathVariable UUID workspaceId) {
        UUID userId = AuthContext.currentUserId();
        return ResponseEntity.ok(workspaceService.getWorkspace(workspaceId, userId));
    }

    @PatchMapping("/{workspaceId}")
    public ResponseEntity<WorkspaceResponse> update(@PathVariable UUID workspaceId,
            @Valid @RequestBody WorkspaceUpdateRequest req) {
        UUID userId = AuthContext.currentUserId();
        return ResponseEntity.ok(workspaceService.renameWorkspace(workspaceId, userId, req.getName()));
    }

    @DeleteMapping("/{workspaceId}")
    public ResponseEntity<Void> delete(@PathVariable UUID workspaceId) {
        UUID userId = AuthContext.currentUserId();
        workspaceService.deleteWorkspace(workspaceId, userId);
        return ResponseEntity.noContent().build();
    }
}
