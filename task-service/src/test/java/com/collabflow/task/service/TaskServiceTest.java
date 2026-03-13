package com.collabflow.task.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

import com.collabflow.common.dto.TaskCreateRequest;
import com.collabflow.common.dto.TaskEvent;
import com.collabflow.common.dto.TaskResponse;
import com.collabflow.common.dto.TaskUpdateRequest;
import com.collabflow.common.enums.ProjectRole;
import com.collabflow.common.enums.ProjectVisibility;
import com.collabflow.common.enums.TaskPriority;
import com.collabflow.common.enums.TaskStatus;
import com.collabflow.common.enums.WorkspaceRole;
import com.collabflow.common.enums.WorkspaceStatus;
import com.collabflow.common.exception.ConflictException;
import com.collabflow.common.exception.ForbiddenException;
import com.collabflow.task.model.Project;
import com.collabflow.task.model.Task;
import com.collabflow.task.model.WorkspaceMemberProjection;
import com.collabflow.task.model.WorkspaceMemberProjectionId;
import com.collabflow.task.repo.TaskRepository;
import com.collabflow.task.service.ProjectAccessService.ProjectAccess;
import com.collabflow.task.service.ProjectAccessService.WorkspaceAccess;

class TaskServiceTest {

    private final TaskRepository taskRepository = mock(TaskRepository.class);
    private final ProjectAccessService projectAccessService = mock(ProjectAccessService.class);
    private final TaskRedisCacheService cacheService = mock(TaskRedisCacheService.class);
    private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
    private final TaskService taskService = new TaskService(
            taskRepository, projectAccessService, cacheService, eventPublisher);

    private final UUID workspaceId = UUID.randomUUID();
    private final UUID projectId = UUID.randomUUID();
    private final UUID ownerId = UUID.randomUUID();
    private final UUID assigneeId = UUID.randomUUID();
    private final UUID strangerId = UUID.randomUUID();
    private final String token = "token";

    private Project project() {
        Project project = new Project();
        project.setId(projectId);
        project.setName("Project");
        project.setOwnerId(ownerId);
        project.setWorkspaceId(workspaceId);
        project.setVisibility(ProjectVisibility.PRIVATE);
        project.setCreatedAt(Instant.now());
        return project;
    }

    private ProjectAccess access(ProjectRole role) {
        var projection = new WorkspaceMemberProjection(
                new WorkspaceMemberProjectionId(workspaceId, ownerId),
                WorkspaceRole.WORKSPACE_MEMBER, WorkspaceStatus.ACTIVE, Instant.now());
        return new ProjectAccess(project(), role, new WorkspaceAccess(projection));
    }

    private void stubAccess(ProjectRole role) {
        when(projectAccessService.resolveProject(eq(workspaceId), eq(projectId), any(), eq(token)))
                .thenReturn(access(role));
    }

    private void stubSavedTask() {
        when(taskRepository.save(any(Task.class))).thenAnswer(invocation -> {
            Task task = invocation.getArgument(0);
            if (task.getId() == null) {
                task.setId(UUID.randomUUID());
            }
            return task;
        });
    }

    private Task assignedTask() {
        Task task = new Task();
        task.setId(UUID.randomUUID());
        task.setProject(project());
        task.setWorkspaceId(workspaceId);
        task.setTitle("Task");
        task.setStatus(TaskStatus.BACKLOG);
        task.setPriority(TaskPriority.MEDIUM);
        task.setPosition(1000L);
        task.setAssignedTo(assigneeId);
        task.setCreatedBy(ownerId);
        task.setCreatedAt(Instant.now());
        task.setUpdatedAt(Instant.now());
        task.setVersion(5L);
        return task;
    }

    @Test
    void createTaskByContributorPublishesCreatedEvent() {
        stubAccess(ProjectRole.PROJECT_CONTRIBUTOR);
        when(taskRepository.findMaxPosition(projectId, workspaceId, TaskStatus.BACKLOG)).thenReturn(0L);
        stubSavedTask();

        TaskCreateRequest req = new TaskCreateRequest();
        req.setTitle("First task");
        req.setAssignedTo(assigneeId);

        TaskResponse response = taskService.createTask(workspaceId, projectId, ownerId, token, req);

        assertEquals(TaskStatus.BACKLOG, response.getStatus());
        assertEquals(assigneeId, response.getAssignedTo());
        assertEquals(1000L, response.getPosition());
        ArgumentCaptor<TaskEvent> captor = ArgumentCaptor.forClass(TaskEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        assertEquals("CREATED", captor.getValue().getType());
        assertEquals(workspaceId.toString(), captor.getValue().getWorkspaceId());
        assertEquals(ownerId.toString(), captor.getValue().getUpdatedBy());
    }

    @Test
    void createTaskByViewerIsForbidden() {
        stubAccess(ProjectRole.PROJECT_VIEWER);

        TaskCreateRequest req = new TaskCreateRequest();
        req.setTitle("Nope");

        assertThrows(ForbiddenException.class,
                () -> taskService.createTask(workspaceId, projectId, strangerId, token, req));
        verify(taskRepository, never()).save(any());
    }

    @Test
    void updateTaskByAssigneeMovesCard() {
        Task task = assignedTask();
        stubAccess(ProjectRole.PROJECT_CONTRIBUTOR);
        when(taskRepository.findByIdAndProjectIdAndWorkspaceId(task.getId(), projectId, workspaceId))
                .thenReturn(Optional.of(task));
        when(taskRepository.findByProjectIdAndWorkspaceIdAndStatusOrderByPositionAsc(
                projectId, workspaceId, TaskStatus.IN_PROGRESS)).thenReturn(List.of());
        stubSavedTask();

        TaskUpdateRequest req = new TaskUpdateRequest();
        req.setStatus(TaskStatus.IN_PROGRESS);
        req.setVersion(5L);

        TaskResponse response = taskService.updateTask(workspaceId, projectId, task.getId(), assigneeId, token, req);

        assertEquals(TaskStatus.IN_PROGRESS, response.getStatus());
        ArgumentCaptor<TaskEvent> captor = ArgumentCaptor.forClass(TaskEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        assertEquals("UPDATED", captor.getValue().getType());
    }

    @Test
    void updateTaskWithStaleVersionConflicts() {
        Task task = assignedTask();
        stubAccess(ProjectRole.PROJECT_OWNER);
        when(taskRepository.findByIdAndProjectIdAndWorkspaceId(task.getId(), projectId, workspaceId))
                .thenReturn(Optional.of(task));

        TaskUpdateRequest req = new TaskUpdateRequest();
        req.setStatus(TaskStatus.DONE);
        req.setVersion(2L);

        assertThrows(ConflictException.class,
                () -> taskService.updateTask(workspaceId, projectId, task.getId(), ownerId, token, req));
        verify(taskRepository, never()).save(any());
    }

    @Test
    void priorityChangeByNonTrioContributorIsForbidden() {
        Task task = assignedTask();
        stubAccess(ProjectRole.PROJECT_CONTRIBUTOR);
        when(taskRepository.findByIdAndProjectIdAndWorkspaceId(task.getId(), projectId, workspaceId))
                .thenReturn(Optional.of(task));

        TaskUpdateRequest req = new TaskUpdateRequest();
        req.setPriority(TaskPriority.HIGH);

        assertThrows(ForbiddenException.class,
                () -> taskService.updateTask(workspaceId, projectId, task.getId(), strangerId, token, req));
        verify(taskRepository, never()).save(any());
    }

    @Test
    void deleteByStrangerIsForbidden() {
        Task task = assignedTask();
        stubAccess(ProjectRole.PROJECT_CONTRIBUTOR);
        when(taskRepository.findByIdAndProjectIdAndWorkspaceId(task.getId(), projectId, workspaceId))
                .thenReturn(Optional.of(task));

        assertThrows(ForbiddenException.class,
                () -> taskService.deleteTask(workspaceId, projectId, task.getId(), strangerId, token));
        verify(taskRepository, never()).delete(any());
    }

    @Test
    void listTasksFiltersCachedListInMemory() {
        stubAccess(ProjectRole.PROJECT_VIEWER);
        TaskResponse backlog = TaskResponse.builder().id(UUID.randomUUID()).status(TaskStatus.BACKLOG)
                .priority(TaskPriority.LOW).assignedTo(assigneeId).build();
        TaskResponse done = TaskResponse.builder().id(UUID.randomUUID()).status(TaskStatus.DONE)
                .priority(TaskPriority.HIGH).assignedTo(assigneeId).build();
        when(cacheService.getTasks(workspaceId, projectId)).thenReturn(Optional.of(List.of(backlog, done)));

        List<TaskResponse> filtered = taskService.listTasks(workspaceId, projectId, strangerId, token,
                TaskStatus.DONE, null, null);

        assertEquals(1, filtered.size());
        assertEquals(TaskStatus.DONE, filtered.get(0).getStatus());
        assertNotNull(filtered.get(0).getId());
        verify(taskRepository, never()).findByProjectIdAndWorkspaceIdOrderByStatusAscPositionAsc(any(), any());
    }
}
