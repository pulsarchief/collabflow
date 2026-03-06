package com.collabflow.user.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.collabflow.common.dto.InviteAcceptResponse;
import com.collabflow.common.dto.InviteCreateRequest;
import com.collabflow.common.dto.InviteCreateResponse;
import com.collabflow.common.dto.InviteResponse;
import com.collabflow.common.web.security.AuthContext;
import com.collabflow.user.service.InviteService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
public class InviteController {

    private final InviteService inviteService;

    @PostMapping("/workspaces/{workspaceId}/invites")
    public ResponseEntity<InviteCreateResponse> create(@PathVariable UUID workspaceId,
            @Valid @RequestBody InviteCreateRequest req) {
        UUID actorId = AuthContext.currentUserId();
        return ResponseEntity.ok(inviteService.createInvite(workspaceId, actorId, req));
    }

    @GetMapping("/workspaces/{workspaceId}/invites")
    public ResponseEntity<List<InviteResponse>> list(@PathVariable UUID workspaceId) {
        UUID actorId = AuthContext.currentUserId();
        return ResponseEntity.ok(inviteService.listInvites(workspaceId, actorId));
    }

    @DeleteMapping("/workspaces/{workspaceId}/invites/{inviteId}")
    public ResponseEntity<Void> revoke(@PathVariable UUID workspaceId, @PathVariable UUID inviteId) {
        UUID actorId = AuthContext.currentUserId();
        inviteService.revokeInvite(workspaceId, actorId, inviteId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/invites/{token}/accept")
    public ResponseEntity<InviteAcceptResponse> accept(@PathVariable String token) {
        UUID userId = AuthContext.currentUserId();
        return ResponseEntity.ok(inviteService.acceptInvite(token, userId));
    }
}
