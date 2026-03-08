package com.collabflow.task.service;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.collabflow.common.enums.ProjectRole;
import com.collabflow.common.enums.ProjectVisibility;
import com.collabflow.common.enums.WorkspaceRole;
import com.collabflow.common.enums.WorkspaceStatus;
import com.collabflow.common.exception.BadRequestException;
import com.collabflow.common.exception.ForbiddenException;
import com.collabflow.common.exception.ResourceNotFoundException;
import com.collabflow.task.model.Project;
import com.collabflow.task.model.WorkspaceMemberProjection;
import com.collabflow.task.repo.ProjectMemberRepository;
import com.collabflow.task.repo.ProjectRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProjectAccessService {

    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final WorkspaceProjectionService projectionService;
    private final TaskRedisCacheService cacheService;

    public record WorkspaceAccess(WorkspaceMemberProjection projection) {

        public WorkspaceRole workspaceRole() {
            return projection.getWorkspaceRole();
        }

        public WorkspaceStatus workspaceStatus() {
            return projection.getWorkspaceStatus();
        }

        public UUID workspaceId() {
            return projection.getId().getWorkspaceId();
        }

        public UUID userId() {
            return projection.getId().getUserId();
        }
    }

    public record ProjectAccess(Project project, ProjectRole effectiveRole, WorkspaceAccess workspace) {
    }

    public WorkspaceAccess resolveWorkspace(UUID workspaceId, UUID userId, String token) {
        WorkspaceMemberProjection projection = projectionService.resolve(workspaceId, userId, token);
        if (projection.getWorkspaceStatus() == WorkspaceStatus.SUSPENDED) {
            throw new ForbiddenException("Workspace is suspended");
        }
        cacheService.writeAclWorkspace(workspaceId, userId,
                projection.getWorkspaceStatus(), projection.getWorkspaceRole());
        return new WorkspaceAccess(projection);
    }

    public WorkspaceAccess requireWorkspaceRole(UUID workspaceId, UUID userId, String token,
            WorkspaceRole minimum) {
        WorkspaceAccess access = resolveWorkspace(workspaceId, userId, token);
        if (!access.workspaceRole().isAtLeast(minimum)) {
            throw new ForbiddenException("Insufficient workspace role");
        }
        return access;
    }

    public ProjectAccess resolveProject(UUID workspaceId, UUID projectId, UUID userId, String token) {
        WorkspaceAccess workspaceAccess = resolveWorkspace(workspaceId, userId, token);
        Project project = projectRepository.findByIdAndWorkspaceId(projectId, workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));
        ProjectRole effective = effectiveRole(project, workspaceAccess.workspaceRole(),
                explicitRole(projectId, userId));
        if (effective == null) {
            throw new ResourceNotFoundException("Project not found");
        }
        cacheService.writeAclProject(projectId, userId, workspaceAccess.workspaceStatus(), effective);
        return new ProjectAccess(project, effective, workspaceAccess);
    }

    public ProjectAccess resolveProjectById(UUID projectId, UUID userId, String token) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));
        if (project.getWorkspaceId() == null) {
            throw new ResourceNotFoundException("Project not found");
        }
        return resolveProject(project.getWorkspaceId(), projectId, userId, token);
    }

    public static void requireProjectRole(ProjectAccess access, ProjectRole minimum) {
        if (!access.effectiveRole().isAtLeast(minimum)) {
            throw new ForbiddenException("Insufficient project role");
        }
    }

    public ProjectRole effectiveRole(Project project, WorkspaceRole workspaceRole,
            Optional<ProjectRole> explicitRole) {
        if (explicitRole.isPresent()) {
            return explicitRole.get();
        }
        if (project.getVisibility() != ProjectVisibility.WORKSPACE) {
            return null;
        }
        return switch (workspaceRole) {
            case WORKSPACE_OWNER, WORKSPACE_ADMIN -> ProjectRole.PROJECT_OWNER;
            case WORKSPACE_MEMBER -> ProjectRole.PROJECT_CONTRIBUTOR;
            case WORKSPACE_GUEST -> null;
        };
    }

    public Optional<ProjectRole> explicitRole(UUID projectId, UUID userId) {
        return projectMemberRepository.findByProjectIdAndUserId(projectId, userId)
                .map(member -> member.getRole());
    }

    public WorkspaceMemberProjection requireMemberProjection(UUID workspaceId, UUID userId, String token) {
        try {
            return projectionService.resolve(workspaceId, userId, token);
        } catch (ResourceNotFoundException e) {
            throw new BadRequestException("User is not an active workspace member");
        }
    }

    public void validateAssignee(ProjectAccess current, UUID assigneeId, String token) {
        UUID workspaceId = current.project().getWorkspaceId();
        WorkspaceMemberProjection target = requireMemberProjection(workspaceId, assigneeId, token);
        if (target.getWorkspaceStatus() == WorkspaceStatus.SUSPENDED) {
            throw new BadRequestException("Workspace is suspended");
        }
        ProjectRole effective = effectiveRole(current.project(), target.getWorkspaceRole(),
                explicitRole(current.project().getId(), assigneeId));
        if (effective == null) {
            throw new BadRequestException("Assigned user cannot access this project");
        }
    }
}
