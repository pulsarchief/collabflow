package com.collabflow.user.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.collabflow.common.dto.WorkspaceMemberResponse;
import com.collabflow.common.dto.WorkspaceMemberRoleRequest;
import com.collabflow.common.web.security.AuthContext;
import com.collabflow.user.service.WorkspaceService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/workspaces/{workspaceId}/members")
public class WorkspaceMemberController {

    private final WorkspaceService workspaceService;

    @GetMapping
    public ResponseEntity<List<WorkspaceMemberResponse>> list(@PathVariable UUID workspaceId) {
        UUID userId = AuthContext.currentUserId();
        return ResponseEntity.ok(workspaceService.listMembers(workspaceId, userId));
    }

    @PatchMapping("/{userId}")
    public ResponseEntity<WorkspaceMemberResponse> changeRole(@PathVariable UUID workspaceId,
            @PathVariable UUID userId, @Valid @RequestBody WorkspaceMemberRoleRequest req) {
        UUID actorId = AuthContext.currentUserId();
        return ResponseEntity.ok(workspaceService.changeMemberRole(workspaceId, actorId, userId, req.getRole()));
    }

    @DeleteMapping("/{userId}")
    public ResponseEntity<Void> remove(@PathVariable UUID workspaceId, @PathVariable UUID userId) {
        UUID actorId = AuthContext.currentUserId();
        workspaceService.removeMember(workspaceId, actorId, userId);
        return ResponseEntity.noContent().build();
    }
}
