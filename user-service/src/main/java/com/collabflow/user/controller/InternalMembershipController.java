package com.collabflow.user.controller;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.collabflow.common.dto.InternalMembershipResponse;
import com.collabflow.common.enums.PlatformRole;
import com.collabflow.common.exception.ForbiddenException;
import com.collabflow.common.security.AuthenticatedUser;
import com.collabflow.common.web.security.AuthContext;
import com.collabflow.user.model.WorkspaceMemberId;
import com.collabflow.user.repo.WorkspaceMemberRepository;
import com.collabflow.user.service.WorkspaceService;

import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/internal/workspaces")
public class InternalMembershipController {

    private final WorkspaceService workspaceService;
    private final WorkspaceMemberRepository memberRepository;

    @GetMapping("/{workspaceId}/members/{userId}")
    public ResponseEntity<InternalMembershipResponse> membership(@PathVariable UUID workspaceId,
            @PathVariable UUID userId) {
        AuthenticatedUser caller = AuthContext.currentUser();
        boolean authorized = caller.userId().equals(userId)
                || caller.platformRole() == PlatformRole.PLATFORM_ADMIN
                || memberRepository.existsById(new WorkspaceMemberId(workspaceId, caller.userId()));
        if (!authorized) {
            throw new ForbiddenException("Not authorized for internal membership lookup");
        }
        return ResponseEntity.ok(workspaceService.getInternalMembership(workspaceId, userId));
    }
}
