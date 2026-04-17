package com.collabflow.task.service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.collabflow.common.dto.ProjectMemberResponse;
import com.collabflow.common.dto.ProjectResponse;
import com.collabflow.common.enums.ProjectRole;
import com.collabflow.common.enums.ProjectVisibility;
import com.collabflow.common.enums.WorkspaceRole;
import com.collabflow.common.exception.BadRequestException;
import com.collabflow.common.exception.ResourceNotFoundException;
import com.collabflow.task.model.Project;
import com.collabflow.task.model.ProjectMember;
import com.collabflow.task.repo.ProjectMemberRepository;
import com.collabflow.task.repo.ProjectRepository;
import com.collabflow.task.repo.TaskRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProjectService {

    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final TaskRepository taskRepository;
    private final ProjectAccessService projectAccessService;
    private final TaskRedisCacheService cacheService;

    @Transactional
    public ProjectResponse createProject(UUID workspaceId, UUID userId, String token, String name,
            String description, ProjectVisibility visibility) {
        projectAccessService.requireWorkspaceRole(workspaceId, userId, token, WorkspaceRole.WORKSPACE_MEMBER);
        Project project = new Project();
        project.setName(name);
        project.setDescription(description);
        project.setOwnerId(userId);
        project.setWorkspaceId(workspaceId);
        project.setVisibility(visibility == null ? ProjectVisibility.PRIVATE : visibility);
        project.setCreatedAt(Instant.now());
        Project saved = projectRepository.save(project);

        ProjectMember member = new ProjectMember();
        member.setProjectId(saved.getId());
        member.setUserId(userId);
        member.setRole(ProjectRole.PROJECT_OWNER);
        projectMemberRepository.save(member);

        return toResponse(saved, ProjectRole.PROJECT_OWNER);
    }

    public List<ProjectResponse> listProjects(UUID workspaceId, UUID userId, String token) {
        var workspaceAccess = projectAccessService.resolveWorkspace(workspaceId, userId, token);
        List<Project> projects = projectRepository.findByWorkspaceIdOrderByCreatedAtAsc(workspaceId);
        if (projects.isEmpty()) {
            return List.of();
        }
        Map<UUID, ProjectRole> explicitByProject = projectMemberRepository
                .findByUserIdAndProjectIdIn(userId, projects.stream().map(Project::getId).toList())
                .stream().collect(Collectors.toMap(ProjectMember::getProjectId, ProjectMember::getRole));
        return projects.stream()
                .map(project -> {
                    ProjectRole effective = projectAccessService.effectiveRole(project,
                            workspaceAccess.workspaceRole(),
                            Optional.ofNullable(explicitByProject.get(project.getId())));
                    return effective == null ? null : toResponse(project, effective);
                })
                .filter(java.util.Objects::nonNull)
                .toList();
    }

    public ProjectResponse getProject(UUID workspaceId, UUID projectId, UUID userId, String token) {
        var access = projectAccessService.resolveProject(workspaceId, projectId, userId, token);
        ProjectAccessService.requireProjectRole(access, ProjectRole.PROJECT_VIEWER);
        return toResponse(access.project(), access.effectiveRole());
    }

    @Transactional
    public ProjectResponse updateProject(UUID workspaceId, UUID projectId, UUID userId, String token,
            String name, String description, ProjectVisibility visibility) {
        var access = projectAccessService.resolveProject(workspaceId, projectId, userId, token);
        ProjectAccessService.requireProjectRole(access, ProjectRole.PROJECT_OWNER);
        Project project = access.project();
        if (name != null) {
            String trimmed = name.trim();
            if (trimmed.isBlank()) {
                throw new BadRequestException("name must not be blank");
            }
            project.setName(trimmed);
        }
        if (description != null) {
            project.setDescription(description);
        }
        if (visibility != null) {
            project.setVisibility(visibility);
        }
        Project saved = projectRepository.save(project);
        cacheService.evictProjectAcls(projectId);
        cacheService.evictTaskCaches(workspaceId, projectId);
        return toResponse(saved, access.effectiveRole());
    }

    @Transactional
    public void deleteProject(UUID workspaceId, UUID projectId, UUID userId, String token) {
        var access = projectAccessService.resolveProject(workspaceId, projectId, userId, token);
        ProjectAccessService.requireProjectRole(access, ProjectRole.PROJECT_OWNER);
        taskRepository.deleteByProjectId(projectId);
        projectMemberRepository.deleteByProjectId(projectId);
        projectRepository.delete(access.project());
        cacheService.evictProjectAcls(projectId);
        cacheService.evictTaskCaches(workspaceId, projectId);
    }

    public List<ProjectMemberResponse> listMembers(UUID workspaceId, UUID projectId, UUID userId, String token) {
        var access = projectAccessService.resolveProject(workspaceId, projectId, userId, token);
        ProjectAccessService.requireProjectRole(access, ProjectRole.PROJECT_VIEWER);
        return projectMemberRepository.findByProjectIdOrderByUserIdAsc(projectId).stream()
                .map(member -> ProjectMemberResponse.builder()
                        .userId(member.getUserId())
                        .role(member.getRole())
                        .build())
                .toList();
    }

    @Transactional
    public ProjectMemberResponse putMember(UUID workspaceId, UUID projectId, UUID actorId, String token,
            UUID targetUserId, ProjectRole role) {
        var access = projectAccessService.resolveProject(workspaceId, projectId, actorId, token);
        ProjectAccessService.requireProjectRole(access, ProjectRole.PROJECT_OWNER);
        projectAccessService.requireMemberProjection(workspaceId, targetUserId, token);

        var existing = projectMemberRepository.findByProjectIdAndUserId(projectId, targetUserId);
        if (existing.isPresent() && existing.get().getRole() == ProjectRole.PROJECT_OWNER
                && role != ProjectRole.PROJECT_OWNER) {
            requireNotSoleExplicitOwner(access.project(), projectId);
        }
        ProjectMember member = existing.orElseGet(ProjectMember::new);
        member.setProjectId(projectId);
        member.setUserId(targetUserId);
        member.setRole(role);
        ProjectMember saved = projectMemberRepository.save(member);
        cacheService.evictUserProjectAcl(projectId, targetUserId);
        return ProjectMemberResponse.builder()
                .userId(saved.getUserId())
                .role(saved.getRole())
                .build();
    }

    @Transactional
    public void removeMember(UUID workspaceId, UUID projectId, UUID actorId, String token, UUID targetUserId) {
        var access = projectAccessService.resolveProject(workspaceId, projectId, actorId, token);
        ProjectAccessService.requireProjectRole(access, ProjectRole.PROJECT_OWNER);
        ProjectMember existing = projectMemberRepository.findByProjectIdAndUserId(projectId, targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Project member not found"));
        if (existing.getRole() == ProjectRole.PROJECT_OWNER) {
            requireNotSoleExplicitOwner(access.project(), projectId);
        }
        projectMemberRepository.delete(existing);
        cacheService.evictUserProjectAcl(projectId, targetUserId);
    }

    private void requireNotSoleExplicitOwner(Project project, UUID projectId) {
        if (project.getVisibility() != ProjectVisibility.PRIVATE) {
            return;
        }
        long owners = projectMemberRepository.findByProjectIdOrderByUserIdAsc(projectId).stream()
                .filter(m -> m.getRole() == ProjectRole.PROJECT_OWNER)
                .count();
        if (owners <= 1) {
            throw new BadRequestException("Cannot remove or demote the last project owner");
        }
    }

    static ProjectResponse toResponse(Project project, ProjectRole effectiveRole) {
        return ProjectResponse.builder()
                .id(project.getId())
                .name(project.getName())
                .description(project.getDescription())
                .workspaceId(project.getWorkspaceId())
                .visibility(project.getVisibility())
                .ownerId(project.getOwnerId())
                .createdAt(project.getCreatedAt())
                .effectiveRole(effectiveRole)
                .eventSequence(project.getEventSequence())
                .build();
    }
}
