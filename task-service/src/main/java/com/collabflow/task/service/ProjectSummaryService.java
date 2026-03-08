package com.collabflow.task.service;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.collabflow.common.dto.ProjectSummaryResponse;
import com.collabflow.common.enums.ProjectRole;
import com.collabflow.common.enums.TaskPriority;
import com.collabflow.common.enums.TaskStatus;
import com.collabflow.task.repo.TaskRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProjectSummaryService {

    private final TaskRepository taskRepository;
    private final ProjectAccessService projectAccessService;
    private final TaskRedisCacheService cacheService;

    public ProjectSummaryResponse getSummary(UUID workspaceId, UUID projectId, UUID userId, String token) {
        var access = projectAccessService.resolveProject(workspaceId, projectId, userId, token);
        ProjectAccessService.requireProjectRole(access, ProjectRole.PROJECT_VIEWER);

        var cached = cacheService.getSummary(workspaceId, projectId);
        if (cached.isPresent()) {
            return cached.get();
        }
        Map<TaskStatus, Long> statusCounts = new EnumMap<>(TaskStatus.class);
        for (TaskStatus status : TaskStatus.values()) {
            statusCounts.put(status, 0L);
        }
        taskRepository.countByStatus(projectId, workspaceId)
                .forEach(count -> statusCounts.put(count.getStatus(), count.getCount()));

        Map<TaskPriority, Long> priorityCounts = new EnumMap<>(TaskPriority.class);
        for (TaskPriority priority : TaskPriority.values()) {
            priorityCounts.put(priority, 0L);
        }
        taskRepository.countByPriority(projectId, workspaceId)
                .forEach(count -> priorityCounts.put(count.getPriority(), count.getCount()));

        Map<UUID, Long> assigneeOpenCounts = new LinkedHashMap<>();
        taskRepository.countOpenByAssignee(projectId, workspaceId, TaskStatus.DONE)
                .forEach(count -> assigneeOpenCounts.put(count.getUserId(), count.getCount()));

        ProjectSummaryResponse summary = ProjectSummaryResponse.builder()
                .statusCounts(statusCounts)
                .priorityCounts(priorityCounts)
                .assigneeOpenCounts(assigneeOpenCounts)
                .build();
        cacheService.putSummary(workspaceId, projectId, summary);
        return summary;
    }
}
