package com.collabflow.user.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.collabflow.common.dto.InviteAcceptResponse;
import com.collabflow.common.dto.InviteCreateRequest;
import com.collabflow.common.dto.InviteCreateResponse;
import com.collabflow.common.dto.InviteResponse;
import com.collabflow.common.enums.WorkspaceRole;
import com.collabflow.common.enums.WorkspaceStatus;
import com.collabflow.common.exception.BadRequestException;
import com.collabflow.common.exception.ConflictException;
import com.collabflow.common.exception.ForbiddenException;
import com.collabflow.common.exception.ResourceNotFoundException;
import com.collabflow.common.messaging.WorkspaceMemberUpserted;
import com.collabflow.user.model.Workspace;
import com.collabflow.user.model.WorkspaceInvite;
import com.collabflow.user.model.WorkspaceMember;
import com.collabflow.user.model.WorkspaceMemberId;
import com.collabflow.user.repo.WorkspaceInviteRepository;
import com.collabflow.user.repo.WorkspaceMemberRepository;
import com.collabflow.user.repo.WorkspaceRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class InviteService {

    private static final int TOKEN_BYTES = 32;
    private static final int DEFAULT_MAX_USES = 1;
    private static final int DEFAULT_EXPIRES_IN_DAYS = 7;

    private final WorkspaceInviteRepository inviteRepository;
    private final WorkspaceMemberRepository memberRepository;
    private final WorkspaceRepository workspaceRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final SecureRandom secureRandom = new SecureRandom();

    @Transactional
    public InviteCreateResponse createInvite(UUID workspaceId, UUID actorId, InviteCreateRequest req) {
        requireWorkspace(workspaceId);
        WorkspaceMember actor = requireMembership(workspaceId, actorId);
        WorkspaceService.requireRoleAtLeast(actor, WorkspaceRole.WORKSPACE_ADMIN);

        WorkspaceRole role = req.getRole() == null ? WorkspaceRole.WORKSPACE_MEMBER : req.getRole();
        if (role == WorkspaceRole.WORKSPACE_OWNER) {
            throw new BadRequestException("Cannot invite a workspace owner");
        }
        int maxUses = req.getMaxUses() == null ? DEFAULT_MAX_USES : req.getMaxUses();
        int expiryDays = req.getExpiresInDays() == null ? DEFAULT_EXPIRES_IN_DAYS : req.getExpiresInDays();

        byte[] tokenBytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(tokenBytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);

        WorkspaceInvite invite = new WorkspaceInvite();
        invite.setWorkspaceId(workspaceId);
        invite.setTokenHash(sha256Hex(token));
        invite.setRole(role);
        invite.setInvitedBy(actorId);
        invite.setExpiresAt(Instant.now().plus(expiryDays, ChronoUnit.DAYS));
        invite.setMaxUses(maxUses);
        invite.setUsedCount(0);
        invite.setCreatedAt(Instant.now());
        WorkspaceInvite saved = inviteRepository.save(invite);

        return InviteCreateResponse.builder()
                .id(saved.getId())
                .token(token)
                .role(saved.getRole())
                .expiresAt(saved.getExpiresAt())
                .maxUses(saved.getMaxUses())
                .createdAt(saved.getCreatedAt())
                .build();
    }

    public List<InviteResponse> listInvites(UUID workspaceId, UUID actorId) {
        requireWorkspace(workspaceId);
        WorkspaceMember actor = requireMembership(workspaceId, actorId);
        WorkspaceService.requireRoleAtLeast(actor, WorkspaceRole.WORKSPACE_ADMIN);
        return inviteRepository.findByWorkspaceIdOrderByCreatedAtDesc(workspaceId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public void revokeInvite(UUID workspaceId, UUID actorId, UUID inviteId) {
        requireWorkspace(workspaceId);
        WorkspaceMember actor = requireMembership(workspaceId, actorId);
        WorkspaceService.requireRoleAtLeast(actor, WorkspaceRole.WORKSPACE_ADMIN);
        WorkspaceInvite invite = inviteRepository.findById(inviteId)
                .filter(i -> i.getWorkspaceId().equals(workspaceId))
                .orElseThrow(() -> new ResourceNotFoundException("Invite not found"));
        if (invite.getRevokedAt() == null) {
            invite.setRevokedAt(Instant.now());
            inviteRepository.save(invite);
        }
    }

    @Transactional
    public InviteAcceptResponse acceptInvite(String token, UUID userId) {
        WorkspaceInvite invite = inviteRepository.findByTokenHash(sha256Hex(token))
                .orElseThrow(() -> new ResourceNotFoundException("Invite not found or expired"));
        Instant now = Instant.now();
        if (invite.getRevokedAt() != null || !invite.getExpiresAt().isAfter(now)) {
            throw new ResourceNotFoundException("Invite not found or expired");
        }
        Workspace workspace = requireWorkspace(invite.getWorkspaceId());
        if (workspace.getStatus() == WorkspaceStatus.SUSPENDED) {
            throw new ForbiddenException("Workspace is suspended");
        }
        var existing = memberRepository.findById(new WorkspaceMemberId(workspace.getId(), userId));
        if (existing.isPresent()) {
            return InviteAcceptResponse.builder()
                    .workspaceId(workspace.getId())
                    .userId(userId)
                    .role(existing.get().getRole())
                    .status(workspace.getStatus())
                    .build();
        }
        int updated = inviteRepository.incrementUsedCountIfAvailable(invite.getId(), now);
        if (updated != 1) {
            throw new ConflictException("Invite is no longer available");
        }
        WorkspaceMember member = new WorkspaceMember(
                new WorkspaceMemberId(workspace.getId(), userId), invite.getRole(), now);
        WorkspaceMember saved = memberRepository.save(member);
        eventPublisher.publishEvent(new WorkspaceMemberUpserted(
                workspace.getId(), userId, saved.getRole(), workspace.getStatus()));
        return InviteAcceptResponse.builder()
                .workspaceId(workspace.getId())
                .userId(userId)
                .role(saved.getRole())
                .status(workspace.getStatus())
                .build();
    }

    static String sha256Hex(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private Workspace requireWorkspace(UUID workspaceId) {
        return workspaceRepository.findById(workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException("Workspace not found"));
    }

    private WorkspaceMember requireMembership(UUID workspaceId, UUID userId) {
        return memberRepository.findById(new WorkspaceMemberId(workspaceId, userId))
                .orElseThrow(() -> new ResourceNotFoundException("Workspace not found"));
    }

    private InviteResponse toResponse(WorkspaceInvite invite) {
        return InviteResponse.builder()
                .id(invite.getId())
                .role(invite.getRole())
                .invitedBy(invite.getInvitedBy())
                .expiresAt(invite.getExpiresAt())
                .maxUses(invite.getMaxUses())
                .usedCount(invite.getUsedCount())
                .revokedAt(invite.getRevokedAt())
                .createdAt(invite.getCreatedAt())
                .build();
    }
}
