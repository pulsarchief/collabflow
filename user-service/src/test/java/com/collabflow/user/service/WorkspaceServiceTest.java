package com.collabflow.user.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;

import com.collabflow.common.dto.WorkspaceResponse;
import com.collabflow.common.enums.WorkspaceRole;
import com.collabflow.common.enums.WorkspaceStatus;
import com.collabflow.common.exception.BadRequestException;
import com.collabflow.user.model.Workspace;
import com.collabflow.user.model.WorkspaceMember;
import com.collabflow.user.model.WorkspaceMemberId;
import com.collabflow.user.repo.UserRepository;
import com.collabflow.user.repo.WorkspaceMemberRepository;
import com.collabflow.user.repo.WorkspaceRepository;

class WorkspaceServiceTest {

    private final WorkspaceRepository workspaceRepository = mock(WorkspaceRepository.class);
    private final WorkspaceMemberRepository memberRepository = mock(WorkspaceMemberRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
    private final WorkspaceService service = new WorkspaceService(
            workspaceRepository, memberRepository, userRepository, eventPublisher);

    private Workspace workspace(UUID id) {
        Workspace ws = new Workspace();
        ws.setId(id);
        ws.setName("Acme");
        ws.setStatus(WorkspaceStatus.ACTIVE);
        return ws;
    }

    private WorkspaceMember member(UUID wsId, UUID userId, WorkspaceRole role) {
        return new WorkspaceMember(new WorkspaceMemberId(wsId, userId), role, java.time.Instant.now());
    }

    @Test
    void guestGetsMinimalWorkspaceMetadata() {
        UUID wsId = UUID.randomUUID();
        UUID guestId = UUID.randomUUID();
        when(workspaceRepository.findById(wsId)).thenReturn(Optional.of(workspace(wsId)));
        when(memberRepository.findById(new WorkspaceMemberId(wsId, guestId)))
                .thenReturn(Optional.of(member(wsId, guestId, WorkspaceRole.WORKSPACE_GUEST)));

        WorkspaceResponse response = service.getWorkspace(wsId, guestId);

        assertEquals("Acme", response.getName());
        assertEquals(WorkspaceRole.WORKSPACE_GUEST, response.getRole());
        assertNull(response.getMemberCount());
        assertNull(response.getCreatedBy());
    }

    @Test
    void ownerTransferDemotesBeforePromoting() {
        UUID wsId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        WorkspaceMember owner = member(wsId, ownerId, WorkspaceRole.WORKSPACE_OWNER);
        WorkspaceMember target = member(wsId, targetId, WorkspaceRole.WORKSPACE_ADMIN);
        when(workspaceRepository.findById(wsId)).thenReturn(Optional.of(workspace(wsId)));
        when(memberRepository.findById(new WorkspaceMemberId(wsId, ownerId))).thenReturn(Optional.of(owner));
        when(memberRepository.findById(new WorkspaceMemberId(wsId, targetId))).thenReturn(Optional.of(target));
        when(memberRepository.findByIdWorkspaceIdAndRole(wsId, WorkspaceRole.WORKSPACE_OWNER))
                .thenReturn(Optional.of(owner));
        when(memberRepository.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(userRepository.findAllById(any())).thenReturn(List.of());

        service.changeMemberRole(wsId, ownerId, targetId, WorkspaceRole.WORKSPACE_OWNER);

        InOrder order = inOrder(memberRepository);
        order.verify(memberRepository).saveAndFlush(owner);
        order.verify(memberRepository).saveAndFlush(target);
        assertEquals(WorkspaceRole.WORKSPACE_ADMIN, owner.getRole());
        assertEquals(WorkspaceRole.WORKSPACE_OWNER, target.getRole());
    }

    @Test
    void demotingSoleOwnerIsRejected() {
        UUID wsId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        WorkspaceMember owner = member(wsId, ownerId, WorkspaceRole.WORKSPACE_OWNER);
        when(workspaceRepository.findById(wsId)).thenReturn(Optional.of(workspace(wsId)));
        when(memberRepository.findById(new WorkspaceMemberId(wsId, ownerId))).thenReturn(Optional.of(owner));

        assertThrows(BadRequestException.class,
                () -> service.changeMemberRole(wsId, ownerId, ownerId, WorkspaceRole.WORKSPACE_MEMBER));
        verify(memberRepository, never()).save(any());
    }
}
