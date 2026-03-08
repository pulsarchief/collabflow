package com.collabflow.task.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.collabflow.common.dto.ProjectSummaryResponse;
import com.collabflow.common.enums.ProjectRole;
import com.collabflow.common.enums.TaskPriority;
import com.collabflow.common.enums.TaskStatus;
import com.collabflow.common.enums.WorkspaceRole;
import com.collabflow.common.enums.WorkspaceStatus;
import com.collabflow.task.model.Project;
import com.collabflow.task.model.WorkspaceMemberProjection;
import com.collabflow.task.model.WorkspaceMemberProjectionId;
import com.collabflow.task.repo.TaskRepository;
import com.collabflow.task.service.ProjectAccessService.ProjectAccess;
import com.collabflow.task.service.ProjectAccessService.WorkspaceAccess;

class ProjectSummaryServiceTest {

    private final TaskRepository taskRepository = mock(TaskRepository.class);
    private final ProjectAccessService projectAccessService = mock(ProjectAccessService.class);
    private final TaskRedisCacheService cacheService = mock(TaskRedisCacheService.class);
    private final ProjectSummaryService service = new ProjectSummaryService(
            taskRepository, projectAccessService, cacheService);

    private final UUID workspaceId = UUID.randomUUID();
    private final UUID projectId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final String token = "token";

    private ProjectAccess access() {
        Project project = new Project();
        project.setId(projectId);
        project.setWorkspaceId(workspaceId);
        project.setCreatedAt(Instant.now());
        var projection = new WorkspaceMemberProjection(
                new WorkspaceMemberProjectionId(workspaceId, userId),
                WorkspaceRole.WORKSPACE_MEMBER, WorkspaceStatus.ACTIVE, Instant.now());
        return new ProjectAccess(project, ProjectRole.PROJECT_VIEWER, new WorkspaceAccess(projection));
    }

    @Test
    void summaryZeroFillsStatusAndPriorityCounts() {
        when(projectAccessService.resolveProject(workspaceId, projectId, userId, token)).thenReturn(access());
        when(cacheService.getSummary(workspaceId, projectId)).thenReturn(Optional.empty());

        var statusCount = mock(TaskRepository.StatusCount.class);
        when(statusCount.getStatus()).thenReturn(TaskStatus.IN_PROGRESS);
        when(statusCount.getCount()).thenReturn(2L);
        when(taskRepository.countByStatus(projectId, workspaceId)).thenReturn(List.of(statusCount));

        var priorityCount = mock(TaskRepository.PriorityCount.class);
        when(priorityCount.getPriority()).thenReturn(TaskPriority.HIGH);
        when(priorityCount.getCount()).thenReturn(2L);
        when(taskRepository.countByPriority(projectId, workspaceId)).thenReturn(List.of(priorityCount));

        var assigneeCount = mock(TaskRepository.AssigneeCount.class);
        when(assigneeCount.getUserId()).thenReturn(userId);
        when(assigneeCount.getCount()).thenReturn(2L);
        when(taskRepository.countOpenByAssignee(projectId, workspaceId, TaskStatus.DONE))
                .thenReturn(List.of(assigneeCount));

        ProjectSummaryResponse summary = service.getSummary(workspaceId, projectId, userId, token);

        assertEquals(0L, summary.getStatusCounts().get(TaskStatus.BACKLOG));
        assertEquals(2L, summary.getStatusCounts().get(TaskStatus.IN_PROGRESS));
        assertEquals(0L, summary.getPriorityCounts().get(TaskPriority.LOW));
        assertEquals(2L, summary.getPriorityCounts().get(TaskPriority.HIGH));
        assertEquals(2L, summary.getAssigneeOpenCounts().get(userId));
        verify(cacheService).putSummary(eq(workspaceId), eq(projectId), any());
    }

    @Test
    void cachedSummarySkipsDatabase() {
        when(projectAccessService.resolveProject(workspaceId, projectId, userId, token)).thenReturn(access());
        ProjectSummaryResponse cached = ProjectSummaryResponse.builder().build();
        when(cacheService.getSummary(workspaceId, projectId)).thenReturn(Optional.of(cached));

        ProjectSummaryResponse summary = service.getSummary(workspaceId, projectId, userId, token);

        assertEquals(cached, summary);
        verify(taskRepository, never()).countByStatus(any(), any());
    }
}
