package com.collabflow.user.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import com.collabflow.common.dto.AdminWorkspaceDetailResponse;
import com.collabflow.common.enums.PlatformRole;
import com.collabflow.common.enums.WorkspaceRole;
import com.collabflow.common.enums.WorkspaceStatus;
import com.collabflow.common.security.AuthenticatedUser;
import com.collabflow.user.model.PlatformAuditLog;
import com.collabflow.user.model.User;
import com.collabflow.user.model.Workspace;
import com.collabflow.user.model.WorkspaceMember;
import com.collabflow.user.model.WorkspaceMemberId;
import com.collabflow.user.repo.PlatformAuditLogRepository;
import com.collabflow.user.repo.UserRepository;
import com.collabflow.user.repo.WorkspaceMemberRepository;
import com.collabflow.user.repo.WorkspaceRepository;

class AdminServiceTest {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final WorkspaceRepository workspaceRepository = mock(WorkspaceRepository.class);
    private final WorkspaceMemberRepository memberRepository = mock(WorkspaceMemberRepository.class);
    private final PlatformAuditLogRepository auditLogRepository = mock(PlatformAuditLogRepository.class);
    private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
    private final AdminService service = new AdminService(
            userRepository, workspaceRepository, memberRepository, auditLogRepository, eventPublisher);

    private UUID actorId;

    @BeforeEach
    void setUp() {
        actorId = UUID.randomUUID();
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private void authenticate(PlatformRole role) {
        var user = new AuthenticatedUser(actorId, "actor@example.com", role);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, "token", List.of()));
    }

    private Workspace workspace(UUID id, WorkspaceStatus status) {
        Workspace ws = new Workspace();
        ws.setId(id);
        ws.setName("Acme");
        ws.setStatus(status);
        ws.setCreatedAt(Instant.now());
        return ws;
    }

    @Test
    void suspendWritesAuditAndPublishesEvent() {
        authenticate(PlatformRole.PLATFORM_ADMIN);
        UUID wsId = UUID.randomUUID();
        Workspace ws = workspace(wsId, WorkspaceStatus.ACTIVE);
        when(workspaceRepository.findById(wsId)).thenReturn(Optional.of(ws));
        when(workspaceRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(memberRepository.countByIdWorkspaceId(wsId)).thenReturn(1L);

        service.patchWorkspaceStatus(wsId, WorkspaceStatus.SUSPENDED, "abuse investigation");

        ArgumentCaptor<PlatformAuditLog> captor = ArgumentCaptor.forClass(PlatformAuditLog.class);
        verify(auditLogRepository).save(captor.capture());
        assertEquals("WORKSPACE_SUSPENDED", captor.getValue().getAction());
        assertEquals("abuse investigation", captor.getValue().getReason());
        assertEquals(actorId, captor.getValue().getActorId());
        verify(eventPublisher).publishEvent(any(com.collabflow.common.messaging.WorkspaceStatusChanged.class));
    }

    @Test
    void unchangedStatusIsNoOpWithoutAuditOrEvent() {
        authenticate(PlatformRole.PLATFORM_ADMIN);
        UUID wsId = UUID.randomUUID();
        when(workspaceRepository.findById(wsId)).thenReturn(Optional.of(workspace(wsId, WorkspaceStatus.ACTIVE)));
        when(memberRepository.countByIdWorkspaceId(wsId)).thenReturn(1L);

        service.patchWorkspaceStatus(wsId, WorkspaceStatus.ACTIVE, "repeat request");

        verify(auditLogRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any(Object.class));
        verify(workspaceRepository, never()).save(any());
    }

    @Test
    void supportDetailRedactsEmails() {
        authenticate(PlatformRole.PLATFORM_SUPPORT);
        UUID wsId = UUID.randomUUID();
        UUID memberId = UUID.randomUUID();
        User memberUser = new User();
        memberUser.setId(memberId);
        memberUser.setEmail("member@example.com");
        memberUser.setName("Member");
        when(workspaceRepository.findById(wsId)).thenReturn(Optional.of(workspace(wsId, WorkspaceStatus.ACTIVE)));
        when(memberRepository.findByIdWorkspaceIdOrderByCreatedAtAsc(wsId))
                .thenReturn(List.of(new WorkspaceMember(
                        new WorkspaceMemberId(wsId, memberId), WorkspaceRole.WORKSPACE_MEMBER, Instant.now())));
        when(userRepository.findAllById(any())).thenReturn(List.of(memberUser));

        AdminWorkspaceDetailResponse detail = service.workspaceDetail(wsId);

        assertNull(detail.getMembers().get(0).getEmail());
        assertEquals("Member", detail.getMembers().get(0).getName());
    }
}
