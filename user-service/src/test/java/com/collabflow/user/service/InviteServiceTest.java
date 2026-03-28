package com.collabflow.user.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

import com.collabflow.common.dto.InviteAcceptResponse;
import com.collabflow.common.dto.InviteCreateRequest;
import com.collabflow.common.dto.InviteCreateResponse;
import com.collabflow.common.enums.WorkspaceRole;
import com.collabflow.common.enums.WorkspaceStatus;
import com.collabflow.common.exception.ConflictException;
import com.collabflow.common.exception.ForbiddenException;
import com.collabflow.user.model.Workspace;
import com.collabflow.user.model.WorkspaceInvite;
import com.collabflow.user.model.WorkspaceMember;
import com.collabflow.user.model.WorkspaceMemberId;
import com.collabflow.user.repo.WorkspaceInviteRepository;
import com.collabflow.user.repo.WorkspaceMemberRepository;
import com.collabflow.user.repo.WorkspaceRepository;

class InviteServiceTest {

    private final WorkspaceInviteRepository inviteRepository = mock(WorkspaceInviteRepository.class);
    private final WorkspaceMemberRepository memberRepository = mock(WorkspaceMemberRepository.class);
    private final WorkspaceRepository workspaceRepository = mock(WorkspaceRepository.class);
    private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
    private final InviteService service = new InviteService(
            inviteRepository, memberRepository, workspaceRepository, eventPublisher);

    private Workspace workspace(UUID id, WorkspaceStatus status) {
        Workspace ws = new Workspace();
        ws.setId(id);
        ws.setName("Acme");
        ws.setStatus(status);
        return ws;
    }

    private WorkspaceInvite invite(UUID wsId, String rawToken) {
        WorkspaceInvite invite = new WorkspaceInvite();
        invite.setId(UUID.randomUUID());
        invite.setWorkspaceId(wsId);
        invite.setTokenHash(InviteService.sha256Hex(rawToken));
        invite.setRole(WorkspaceRole.WORKSPACE_MEMBER);
        invite.setExpiresAt(Instant.now().plus(1, ChronoUnit.DAYS));
        invite.setMaxUses(1);
        invite.setUsedCount(0);
        invite.setCreatedAt(Instant.now());
        return invite;
    }

    @Test
    void createStoresOnlyHashedTokenWithDefaults() {
        UUID wsId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        when(workspaceRepository.findById(wsId)).thenReturn(Optional.of(workspace(wsId, WorkspaceStatus.ACTIVE)));
        when(memberRepository.findById(new WorkspaceMemberId(wsId, actorId)))
                .thenReturn(Optional.of(new WorkspaceMember(
                        new WorkspaceMemberId(wsId, actorId), WorkspaceRole.WORKSPACE_ADMIN, Instant.now())));
        when(inviteRepository.save(any())).thenAnswer(invocation -> {
            WorkspaceInvite invite = invocation.getArgument(0);
            invite.setId(UUID.randomUUID());
            return invite;
        });

        InviteCreateResponse response = service.createInvite(wsId, actorId, new InviteCreateRequest());

        ArgumentCaptor<WorkspaceInvite> captor = ArgumentCaptor.forClass(WorkspaceInvite.class);
        verify(inviteRepository).save(captor.capture());
        WorkspaceInvite saved = captor.getValue();
        assertNotEquals(response.getToken(), saved.getTokenHash());
        assertEquals(64, saved.getTokenHash().length());
        assertEquals(InviteService.sha256Hex(response.getToken()), saved.getTokenHash());
        assertEquals(WorkspaceRole.WORKSPACE_MEMBER, saved.getRole());
        assertEquals(1, saved.getMaxUses());
        assertTrue(saved.getExpiresAt().isAfter(Instant.now().plus(6, ChronoUnit.DAYS)));
    }

    @Test
    void acceptIntoSuspendedWorkspaceIsForbidden() {
        UUID wsId = UUID.randomUUID();
        String rawToken = "raw-token";
        when(inviteRepository.findByTokenHash(any())).thenReturn(Optional.of(invite(wsId, rawToken)));
        when(workspaceRepository.findById(wsId)).thenReturn(Optional.of(workspace(wsId, WorkspaceStatus.SUSPENDED)));

        assertThrows(ForbiddenException.class, () -> service.acceptInvite(rawToken, UUID.randomUUID()));
        verify(inviteRepository, never()).incrementUsedCountIfAvailable(any(), any());
    }

    @Test
    void alreadyMemberAcceptIsIdempotentAndDoesNotConsume() {
        UUID wsId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        String rawToken = "raw-token";
        when(inviteRepository.findByTokenHash(any())).thenReturn(Optional.of(invite(wsId, rawToken)));
        when(workspaceRepository.findById(wsId)).thenReturn(Optional.of(workspace(wsId, WorkspaceStatus.ACTIVE)));
        when(memberRepository.findById(new WorkspaceMemberId(wsId, userId)))
                .thenReturn(Optional.of(new WorkspaceMember(
                        new WorkspaceMemberId(wsId, userId), WorkspaceRole.WORKSPACE_MEMBER, Instant.now())));

        InviteAcceptResponse response = service.acceptInvite(rawToken, userId);

        assertEquals(WorkspaceRole.WORKSPACE_MEMBER, response.getRole());
        verify(inviteRepository, never()).incrementUsedCountIfAvailable(any(), any());
    }

    @Test
    void exhaustedInviteAcceptConflicts() {
        UUID wsId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        String rawToken = "raw-token";
        when(inviteRepository.findByTokenHash(any())).thenReturn(Optional.of(invite(wsId, rawToken)));
        when(workspaceRepository.findById(wsId)).thenReturn(Optional.of(workspace(wsId, WorkspaceStatus.ACTIVE)));
        when(memberRepository.findById(new WorkspaceMemberId(wsId, userId))).thenReturn(Optional.empty());
        when(inviteRepository.incrementUsedCountIfAvailable(any(), any())).thenReturn(0);

        assertThrows(ConflictException.class, () -> service.acceptInvite(rawToken, userId));
    }
}
