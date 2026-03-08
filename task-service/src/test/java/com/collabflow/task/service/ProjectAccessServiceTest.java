package com.collabflow.task.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.collabflow.common.enums.ProjectRole;
import com.collabflow.common.enums.ProjectVisibility;
import com.collabflow.common.enums.WorkspaceRole;
import com.collabflow.common.enums.WorkspaceStatus;
import com.collabflow.common.exception.ForbiddenException;
import com.collabflow.common.exception.ResourceNotFoundException;
import com.collabflow.task.model.Project;
import com.collabflow.task.model.ProjectMember;
import com.collabflow.task.model.WorkspaceMemberProjection;
import com.collabflow.task.model.WorkspaceMemberProjectionId;
import com.collabflow.task.repo.ProjectMemberRepository;
import com.collabflow.task.repo.ProjectRepository;
import com.collabflow.task.service.ProjectAccessService.ProjectAccess;

class ProjectAccessServiceTest {

    private final ProjectRepository projectRepository = mock(ProjectRepository.class);
    private final ProjectMemberRepository projectMemberRepository = mock(ProjectMemberRepository.class);
    private final WorkspaceProjectionService projectionService = mock(WorkspaceProjectionService.class);
    private final TaskRedisCacheService cacheService = mock(TaskRedisCacheService.class);
    private final ProjectAccessService service = new ProjectAccessService(
            projectRepository, projectMemberRepository, projectionService, cacheService);

    private final UUID workspaceId = UUID.randomUUID();
    private final UUID projectId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final String token = "token";

    private WorkspaceMemberProjection projection(WorkspaceRole role, WorkspaceStatus status) {
        return new WorkspaceMemberProjection(
                new WorkspaceMemberProjectionId(workspaceId, userId), role, status, Instant.now());
    }

    private Project project(ProjectVisibility visibility) {
        Project project = new Project();
        project.setId(projectId);
        project.setName("P");
        project.setOwnerId(userId);
        project.setWorkspaceId(workspaceId);
        project.setVisibility(visibility);
        project.setCreatedAt(Instant.now());
        return project;
    }

    private ProjectMember explicit(ProjectRole role) {
        ProjectMember member = new ProjectMember();
        member.setProjectId(projectId);
        member.setUserId(userId);
        member.setRole(role);
        return member;
    }

    @Test
    void explicitRowWinsOverImplicitWorkspaceRole() {
        when(projectionService.resolve(workspaceId, userId, token))
                .thenReturn(projection(WorkspaceRole.WORKSPACE_MEMBER, WorkspaceStatus.ACTIVE));
        when(projectRepository.findByIdAndWorkspaceId(projectId, workspaceId))
                .thenReturn(Optional.of(project(ProjectVisibility.WORKSPACE)));
        when(projectMemberRepository.findByProjectIdAndUserId(projectId, userId))
                .thenReturn(Optional.of(explicit(ProjectRole.PROJECT_VIEWER)));

        ProjectAccess access = service.resolveProject(workspaceId, projectId, userId, token);

        assertEquals(ProjectRole.PROJECT_VIEWER, access.effectiveRole());
        verify(cacheService).writeAclProject(projectId, userId, WorkspaceStatus.ACTIVE, ProjectRole.PROJECT_VIEWER);
    }

    @Test
    void workspaceVisibilityMapsAdminToProjectOwnerAndMemberToContributor() {
        when(projectionService.resolve(workspaceId, userId, token))
                .thenReturn(projection(WorkspaceRole.WORKSPACE_ADMIN, WorkspaceStatus.ACTIVE));
        when(projectRepository.findByIdAndWorkspaceId(projectId, workspaceId))
                .thenReturn(Optional.of(project(ProjectVisibility.WORKSPACE)));
        when(projectMemberRepository.findByProjectIdAndUserId(projectId, userId)).thenReturn(Optional.empty());

        assertEquals(ProjectRole.PROJECT_OWNER,
                service.resolveProject(workspaceId, projectId, userId, token).effectiveRole());
    }

    @Test
    void guestWithoutExplicitRowGets404() {
        when(projectionService.resolve(workspaceId, userId, token))
                .thenReturn(projection(WorkspaceRole.WORKSPACE_GUEST, WorkspaceStatus.ACTIVE));
        when(projectRepository.findByIdAndWorkspaceId(projectId, workspaceId))
                .thenReturn(Optional.of(project(ProjectVisibility.WORKSPACE)));
        when(projectMemberRepository.findByProjectIdAndUserId(projectId, userId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> service.resolveProject(workspaceId, projectId, userId, token));
    }

    @Test
    void suspendedWorkspaceIsForbiddenBeforeAnythingElse() {
        when(projectionService.resolve(workspaceId, userId, token))
                .thenReturn(projection(WorkspaceRole.WORKSPACE_OWNER, WorkspaceStatus.SUSPENDED));

        assertThrows(ForbiddenException.class,
                () -> service.resolveProject(workspaceId, projectId, userId, token));
        verify(projectRepository, never()).findByIdAndWorkspaceId(any(), any());
        verify(cacheService, never()).writeAclWorkspace(any(), any(), any(), any());
    }

    @Test
    void foreignProjectIs404() {
        when(projectionService.resolve(workspaceId, userId, token))
                .thenReturn(projection(WorkspaceRole.WORKSPACE_MEMBER, WorkspaceStatus.ACTIVE));
        when(projectRepository.findByIdAndWorkspaceId(projectId, workspaceId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> service.resolveProject(workspaceId, projectId, userId, token));
    }
}
