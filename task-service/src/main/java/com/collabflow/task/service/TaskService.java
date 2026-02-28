package com.collabflow.task.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.collabflow.common.dto.ProjectCreateRequest;
import com.collabflow.common.dto.TaskCreateRequest;
import com.collabflow.common.dto.TaskEvent;
import com.collabflow.common.dto.TaskResponse;
import com.collabflow.common.dto.TaskUpdateRequest;
import com.collabflow.common.exception.BadRequestException;
import com.collabflow.common.exception.ResourceNotFoundException;
import com.collabflow.common.messaging.TaskEvents;
import com.collabflow.common.util.UuidParser;
import com.collabflow.task.model.Project;
import com.collabflow.task.model.Task;
import com.collabflow.task.repo.ProjectRepository;
import com.collabflow.task.repo.TaskRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TaskService {

    private static final String CACHE_TASKS = "projectTasks";
    private static final String STATUS_BACKLOG = "BACKLOG";

    private final ProjectRepository projectRepository;
    private final TaskRepository taskRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public Project createProject(ProjectCreateRequest req, UUID ownerId) {
        Project project = new Project();
        project.setName(req.getName());
        project.setDescription(req.getDescription());
        project.setOwnerId(ownerId);
        return projectRepository.save(project);
    }

    public Project getProject(UUID id) {
        return projectRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));
    }

    public Project getProject(UUID projectId, UUID userId) {
        Project project = getProject(projectId);
        if (!project.getOwnerId().equals(userId)) {
            throw new ResourceNotFoundException("Project not found");
        }
        return project;
    }

    @Cacheable(cacheNames = CACHE_TASKS, key = "#projectId")
    public List<TaskResponse> getTasksForProject(UUID projectId) {
        Project project = getProject(projectId);
        return taskRepository.findByProject(project).stream().map(this::toResponse).toList();
    }

    @Transactional
    @CacheEvict(cacheNames = CACHE_TASKS, key = "#result.projectId")
    public TaskResponse createTask(TaskCreateRequest req, UUID updatedByUserId) {
        Project project = getProject(req.getProjectId(), updatedByUserId);

        Task task = new Task();
        task.setProject(project);
        task.setTitle(req.getTitle());
        task.setDescription(req.getDescription());
        task.setStatus(STATUS_BACKLOG);
        task.setUpdatedAt(Instant.now());

        if (req.getAssignedTo() != null && !req.getAssignedTo().isBlank()) {
            task.setAssignedTo(UuidParser.parse(req.getAssignedTo(), "assignedTo"));
        }

        Task saved = taskRepository.save(task);
        publishTaskEvent(TaskEvents.TYPE_CREATED, saved, updatedByUserId);
        return toResponse(saved);
    }

    @Transactional
    @CacheEvict(cacheNames = CACHE_TASKS, key = "#result.projectId")
    public TaskResponse updateTask(UUID taskId, UUID projectId, TaskUpdateRequest req, UUID updatedByUserId) {
        Task task = taskRepository.findById(taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found"));

        UUID taskProjectId = task.getProject().getId();
        if (!taskProjectId.equals(projectId)) {
            throw new BadRequestException("projectId does not match the task's project");
        }

        Project project = getProject(taskProjectId);
        boolean isOwner = project.getOwnerId().equals(updatedByUserId);
        boolean isAssignee = task.getAssignedTo() != null && task.getAssignedTo().equals(updatedByUserId);
        if (!isOwner && !isAssignee) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not authorized to update this task");
        }

        if (req.getTitle() != null) {
            task.setTitle(req.getTitle());
        }
        if (req.getDescription() != null) {
            task.setDescription(req.getDescription());
        }
        if (req.getStatus() != null) {
            task.setStatus(req.getStatus());
        }
        task.setUpdatedAt(Instant.now());

        Task saved = taskRepository.save(task);
        publishTaskEvent(TaskEvents.TYPE_UPDATED, saved, updatedByUserId);
        return toResponse(saved);
    }

    private void publishTaskEvent(String type, Task task, UUID updatedByUserId) {
        eventPublisher.publishEvent(TaskEvent.builder()
                .eventId(UUID.randomUUID().toString())
                .type(type)
                .taskId(task.getId().toString())
                .projectId(task.getProject().getId().toString())
                .occurredAt(task.getUpdatedAt())
                .title(task.getTitle())
                .description(task.getDescription())
                .assignedTo(task.getAssignedTo() != null ? task.getAssignedTo().toString() : null)
                .status(task.getStatus())
                .updatedBy(updatedByUserId.toString())
                .build());
    }

    private TaskResponse toResponse(Task task) {
        return TaskResponse.builder()
                .id(task.getId())
                .projectId(task.getProject().getId())
                .assignedTo(task.getAssignedTo())
                .title(task.getTitle())
                .description(task.getDescription())
                .status(task.getStatus())
                .updatedAt(task.getUpdatedAt())
                .build();
    }
}
