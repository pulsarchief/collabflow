package com.collabflow.task.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.collabflow.common.dto.ProjectCreateRequest;
import com.collabflow.common.dto.TaskCreateRequest;
import com.collabflow.common.dto.TaskEvent;
import com.collabflow.common.dto.TaskResponse;
import com.collabflow.common.dto.TaskUpdateRequest;
import com.collabflow.common.exception.BadRequestException;
import com.collabflow.common.exception.ResourceNotFoundException;
import com.collabflow.task.model.Project;
import com.collabflow.task.model.Task;
import com.collabflow.task.repo.ProjectRepository;
import com.collabflow.task.repo.TaskRepository;

class TaskServiceTest {

    private final ProjectRepository projectRepository = mock(ProjectRepository.class);
    private final TaskRepository taskRepository = mock(TaskRepository.class);
    private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);

    private final TaskService taskService = new TaskService(projectRepository, taskRepository, eventPublisher);

    private final UUID ownerId = UUID.randomUUID();
    private final UUID assigneeId = UUID.randomUUID();
    private final UUID strangerId = UUID.randomUUID();
    private final UUID projectId = UUID.randomUUID();

    private Project projectOwnedBy(UUID owner) {
        Project project = new Project();
        project.setId(projectId);
        project.setName("Project");
        project.setOwnerId(owner);
        return project;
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

    @Test
    void getProjectHidesForeignProjectAsNotFound() {
        when(projectRepository.findById(projectId)).thenReturn(Optional.of(projectOwnedBy(ownerId)));

        assertThrows(ResourceNotFoundException.class, () -> taskService.getProject(projectId, strangerId));
        assertEquals(projectOwnedBy(ownerId).getOwnerId(),
                taskService.getProject(projectId, ownerId).getOwnerId());
    }

    @Test
    void createTaskByOwnerPublishesCreatedEvent() {
        when(projectRepository.findById(projectId)).thenReturn(Optional.of(projectOwnedBy(ownerId)));
        stubSavedTask();

        TaskCreateRequest req = new TaskCreateRequest();
        req.setProjectId(projectId);
        req.setTitle("First task");
        req.setAssignedTo(assigneeId.toString());

        TaskResponse response = taskService.createTask(req, ownerId);

        assertEquals("BACKLOG", response.getStatus());
        assertEquals(assigneeId, response.getAssignedTo());
        ArgumentCaptor<TaskEvent> captor = ArgumentCaptor.forClass(TaskEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        assertEquals("CREATED", captor.getValue().getType());
        assertEquals(ownerId.toString(), captor.getValue().getUpdatedBy());
        assertNotNull(captor.getValue().getEventId());
        assertEquals(response.getUpdatedAt(), captor.getValue().getOccurredAt());
        assertEquals("First task", captor.getValue().getTitle());
        assertEquals(assigneeId.toString(), captor.getValue().getAssignedTo());
    }

    @Test
    void createTaskByNonOwnerIsRejected() {
        when(projectRepository.findById(projectId)).thenReturn(Optional.of(projectOwnedBy(ownerId)));

        TaskCreateRequest req = new TaskCreateRequest();
        req.setProjectId(projectId);
        req.setTitle("Nope");

        assertThrows(ResourceNotFoundException.class, () -> taskService.createTask(req, strangerId));
        verify(taskRepository, never()).save(any());
    }

    private Task assignedTask() {
        Task task = new Task();
        task.setId(UUID.randomUUID());
        task.setProject(projectOwnedBy(ownerId));
        task.setTitle("Task");
        task.setStatus("BACKLOG");
        task.setAssignedTo(assigneeId);
        return task;
    }

    @Test
    void updateTaskByAssigneePublishesUpdatedEvent() {
        Task task = assignedTask();
        when(taskRepository.findById(task.getId())).thenReturn(Optional.of(task));
        when(projectRepository.findById(projectId)).thenReturn(Optional.of(task.getProject()));
        stubSavedTask();

        TaskUpdateRequest req = new TaskUpdateRequest();
        req.setStatus("IN_PROGRESS");

        TaskResponse response = taskService.updateTask(task.getId(), projectId, req, assigneeId);

        assertEquals("IN_PROGRESS", response.getStatus());
        ArgumentCaptor<TaskEvent> captor = ArgumentCaptor.forClass(TaskEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        assertEquals("UPDATED", captor.getValue().getType());
        assertNotNull(captor.getValue().getEventId());
        assertEquals("Task", captor.getValue().getTitle());
        assertEquals("IN_PROGRESS", captor.getValue().getStatus());
    }

    @Test
    void updateTaskByStrangerIsForbidden() {
        Task task = assignedTask();
        when(taskRepository.findById(task.getId())).thenReturn(Optional.of(task));
        when(projectRepository.findById(projectId)).thenReturn(Optional.of(task.getProject()));

        TaskUpdateRequest req = new TaskUpdateRequest();
        req.setStatus("DONE");

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> taskService.updateTask(task.getId(), projectId, req, strangerId));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
    }

    @Test
    void updateTaskWithMismatchedProjectIdIsBadRequest() {
        Task task = assignedTask();
        when(taskRepository.findById(task.getId())).thenReturn(Optional.of(task));

        TaskUpdateRequest req = new TaskUpdateRequest();
        req.setStatus("DONE");

        assertThrows(BadRequestException.class,
                () -> taskService.updateTask(task.getId(), UUID.randomUUID(), req, ownerId));
    }

    @Test
    void tasksForProjectAreMappedToFlatDtos() {
        Project project = projectOwnedBy(ownerId);
        when(projectRepository.findById(projectId)).thenReturn(Optional.of(project));
        when(taskRepository.findByProject(project)).thenReturn(List.of(assignedTask()));

        List<TaskResponse> responses = taskService.getTasksForProject(projectId);

        assertEquals(1, responses.size());
        assertEquals(projectId, responses.get(0).getProjectId());
        assertEquals(assigneeId, responses.get(0).getAssignedTo());
    }

    @Test
    void createProjectStampsOwner() {
        when(projectRepository.save(any(Project.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ProjectCreateRequest req = new ProjectCreateRequest();
        req.setName("New project");

        Project created = taskService.createProject(req, ownerId);

        assertEquals(ownerId, created.getOwnerId());
        assertEquals("New project", created.getName());
    }
}
