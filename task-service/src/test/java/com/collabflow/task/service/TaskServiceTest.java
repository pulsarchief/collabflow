package com.collabflow.task.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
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

import com.collabflow.common.dto.TaskCreateRequest;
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
import com.collabflow.task.model.OutboxEvent;
import com.collabflow.task.model.Project;
import com.collabflow.task.model.Task;
import com.collabflow.task.model.WorkspaceMemberProjection;
import com.collabflow.task.model.WorkspaceMemberProjectionId;
import com.collabflow.task.repo.OutboxEventRepository;
import com.collabflow.task.repo.TaskRepository;
import com.collabflow.task.service.ProjectAccessService.ProjectAccess;
import com.collabflow.task.service.ProjectAccessService.WorkspaceAccess;
import com.fasterxml.jackson.databind.ObjectMapper;

class TaskServiceTest {

    private final TaskRepository taskRepository = mock(TaskRepository.class);
    private final ProjectAccessService projectAccessService = mock(ProjectAccessService.class);
    private final TaskRedisCacheService cacheService = mock(TaskRedisCacheService.class);
    private final ProjectEventSequenceAllocator sequenceAllocator = mock(ProjectEventSequenceAllocator.class);
    private final OutboxEventRepository outboxRepository = mock(OutboxEventRepository.class);
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
    private final TaskService taskService = new TaskService(
            taskRepository, projectAccessService, cacheService, sequenceAllocator, outboxRepository, objectMapper);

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
        when(taskRepository.saveAndFlush(any(Task.class))).thenAnswer(invocation -> {
            Task task = invocation.getArgument(0);
            if (task.getId() == null) {
                task.setId(UUID.randomUUID());
            } else {
                task.setVersion(task.getVersion() + 1);
            }
            return task;
        });
        when(outboxRepository.save(any(OutboxEvent.class))).thenAnswer(invocation -> invocation.getArgument(0));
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

    private OutboxEvent captorOutbox() {
        ArgumentCaptor<OutboxEvent> captor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxRepository).save(captor.capture());
        return captor.getValue();
    }

    @Test
    void createTaskByContributorAppendsOutboxEventInSameTransaction() {
        stubAccess(ProjectRole.PROJECT_CONTRIBUTOR);
        when(sequenceAllocator.allocate(workspaceId, projectId)).thenReturn(Optional.of(1L));
        when(taskRepository.findMaxPosition(projectId, workspaceId, TaskStatus.BACKLOG)).thenReturn(0L);
        stubSavedTask();

        TaskCreateRequest req = new TaskCreateRequest();
        req.setTitle("First task");
        req.setAssignedTo(assigneeId);

        TaskResponse response = taskService.createTask(workspaceId, projectId, ownerId, token, req);

        assertEquals(TaskStatus.BACKLOG, response.getStatus());
        assertEquals(assigneeId, response.getAssignedTo());
        assertEquals(1000L, response.getPosition());
        var order = inOrder(sequenceAllocator, taskRepository, outboxRepository);
        order.verify(sequenceAllocator).allocate(workspaceId, projectId);
        order.verify(taskRepository).saveAndFlush(any(Task.class));
        order.verify(outboxRepository).save(any(OutboxEvent.class));
        OutboxEvent outbox = captorOutbox();
        assertEquals(1L, outbox.getSequenceNumber());
        assertEquals("CREATED", outbox.getEventType());
        assertEquals(workspaceId, outbox.getWorkspaceId());
        assertTrue(outbox.getPayload().contains("\"sequenceNumber\":1"));
        assertTrue(outbox.getPayload().contains("\"title\":\"First task\""));
    }

    @Test
    void createTaskByViewerIsForbidden() {
        stubAccess(ProjectRole.PROJECT_VIEWER);

        TaskCreateRequest req = new TaskCreateRequest();
        req.setTitle("Nope");

        assertThrows(ForbiddenException.class,
                () -> taskService.createTask(workspaceId, projectId, strangerId, token, req));
        verify(taskRepository, never()).saveAndFlush(any());
        verify(outboxRepository, never()).save(any());
    }

    @Test
    void updateTaskByAssigneeMovesCardAndAppendsOutbox() {
        Task task = assignedTask();
        stubAccess(ProjectRole.PROJECT_CONTRIBUTOR);
        when(sequenceAllocator.allocate(workspaceId, projectId)).thenReturn(Optional.of(2L));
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
        OutboxEvent outbox = captorOutbox();
        assertEquals(2L, outbox.getSequenceNumber());
        assertEquals("UPDATED", outbox.getEventType());
        assertTrue(outbox.getPayload().contains("\"version\":6"));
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
        verify(taskRepository, never()).saveAndFlush(any());
        verify(outboxRepository, never()).save(any());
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
        verify(taskRepository, never()).saveAndFlush(any());
        verify(outboxRepository, never()).save(any());
    }

    @Test
    void deleteTaskByOwnerAppendsDeletedOutbox() {
        Task task = assignedTask();
        stubAccess(ProjectRole.PROJECT_OWNER);
        when(sequenceAllocator.allocate(workspaceId, projectId)).thenReturn(Optional.of(7L));
        when(taskRepository.findByIdAndProjectIdAndWorkspaceId(task.getId(), projectId, workspaceId))
                .thenReturn(Optional.of(task));
        stubSavedTask();

        taskService.deleteTask(workspaceId, projectId, task.getId(), ownerId, token);

        verify(taskRepository).delete(task);
        OutboxEvent outbox = captorOutbox();
        assertEquals(7L, outbox.getSequenceNumber());
        assertEquals("DELETED", outbox.getEventType());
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
        verify(outboxRepository, never()).save(any());
        assertNotNull(task.getId());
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
        verify(taskRepository, never()).findByProjectIdAndWorkspaceIdOrderByStatusAscPositionAsc(any(), any());
    }
}
