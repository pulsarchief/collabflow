package com.collabflow.task.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.collabflow.common.dto.TaskCreateRequest;
import com.collabflow.common.dto.TaskEvent;
import com.collabflow.common.dto.TaskResponse;
import com.collabflow.common.dto.TaskUpdateRequest;
import com.collabflow.common.enums.ProjectRole;
import com.collabflow.common.enums.TaskPriority;
import com.collabflow.common.enums.TaskStatus;
import com.collabflow.common.exception.ConflictException;
import com.collabflow.common.exception.ForbiddenException;
import com.collabflow.common.exception.ResourceNotFoundException;
import com.collabflow.common.messaging.TaskEvents;
import com.collabflow.task.model.OutboxEvent;
import com.collabflow.task.model.Task;
import com.collabflow.task.repo.OutboxEventRepository;
import com.collabflow.task.repo.TaskRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TaskService {

    private final TaskRepository taskRepository;
    private final ProjectAccessService projectAccessService;
    private final TaskRedisCacheService cacheService;
    private final ProjectEventSequenceAllocator sequenceAllocator;
    private final OutboxEventRepository outboxRepository;
    private final ObjectMapper objectMapper;

    public List<TaskResponse> listTasks(UUID workspaceId, UUID projectId, UUID userId, String token,
            TaskStatus statusFilter, UUID assignedToFilter, TaskPriority priorityFilter) {
        var access = projectAccessService.resolveProject(workspaceId, projectId, userId, token);
        ProjectAccessService.requireProjectRole(access, ProjectRole.PROJECT_VIEWER);

        List<TaskResponse> tasks = cacheService.getTasks(workspaceId, projectId)
                .orElseGet(() -> {
                    List<TaskResponse> loaded = taskRepository
                            .findByProjectIdAndWorkspaceIdOrderByStatusAscPositionAsc(projectId, workspaceId)
                            .stream().map(this::toResponse).toList();
                    cacheService.putTasks(workspaceId, projectId, loaded);
                    return loaded;
                });
        return tasks.stream()
                .filter(t -> statusFilter == null || t.getStatus() == statusFilter)
                .filter(t -> assignedToFilter == null || assignedToFilter.equals(t.getAssignedTo()))
                .filter(t -> priorityFilter == null || t.getPriority() == priorityFilter)
                .toList();
    }

    public TaskResponse getTask(UUID workspaceId, UUID projectId, UUID taskId, UUID userId, String token) {
        var access = projectAccessService.resolveProject(workspaceId, projectId, userId, token);
        ProjectAccessService.requireProjectRole(access, ProjectRole.PROJECT_VIEWER);
        Task task = requireTask(workspaceId, projectId, taskId);
        return toResponse(task);
    }

    @Transactional
    public TaskResponse createTask(UUID workspaceId, UUID projectId, UUID userId, String token,
            TaskCreateRequest req) {
        var access = projectAccessService.resolveProject(workspaceId, projectId, userId, token);
        ProjectAccessService.requireProjectRole(access, ProjectRole.PROJECT_CONTRIBUTOR);
        if (req.getAssignedTo() != null) {
            projectAccessService.validateAssignee(access, req.getAssignedTo(), token);
        }
        long sequence = allocateSequence(workspaceId, projectId);
        Instant now = Instant.now();
        Task task = new Task();
        task.setProject(access.project());
        task.setWorkspaceId(workspaceId);
        task.setTitle(req.getTitle());
        task.setDescription(req.getDescription());
        task.setStatus(TaskStatus.BACKLOG);
        task.setPriority(req.getPriority() == null ? TaskPriority.MEDIUM : req.getPriority());
        task.setAssignedTo(req.getAssignedTo());
        task.setCreatedBy(userId);
        task.setCreatedAt(now);
        task.setUpdatedAt(now);
        if (req.getPosition() != null) {
            List<Task> column = taskRepository.findByProjectIdAndWorkspaceIdAndStatusOrderByPositionAsc(
                    projectId, workspaceId, TaskStatus.BACKLOG);
            task.setPosition(KanbanPositionService.resolvePosition(column, req.getPosition(), task));
        } else {
            task.setPosition(taskRepository.findMaxPosition(projectId, workspaceId, TaskStatus.BACKLOG)
                    + KanbanPositionService.STEP);
        }
        Task saved = taskRepository.saveAndFlush(task);
        appendOutbox(sequence, TaskEvents.TYPE_CREATED, saved, userId);
        cacheService.evictTaskCaches(workspaceId, projectId);
        return toResponse(saved);
    }

    @Transactional
    public TaskResponse updateTask(UUID workspaceId, UUID projectId, UUID taskId, UUID userId, String token,
            TaskUpdateRequest req) {
        var access = projectAccessService.resolveProject(workspaceId, projectId, userId, token);
        ProjectAccessService.requireProjectRole(access, ProjectRole.PROJECT_CONTRIBUTOR);
        Task task = requireTask(workspaceId, projectId, taskId);

        if (req.getVersion() != null && req.getVersion() != task.getVersion()) {
            throw new ConflictException("Task was modified by another user");
        }
        boolean trio = access.effectiveRole() == ProjectRole.PROJECT_OWNER
                || userId.equals(task.getCreatedBy())
                || userId.equals(task.getAssignedTo());
        if (req.getPriority() != null && req.getPriority() != task.getPriority() && !trio) {
            throw new ForbiddenException("Not authorized to change task priority");
        }
        if (req.getAssignedTo() != null && !req.getAssignedTo().equals(task.getAssignedTo())) {
            if (!trio) {
                throw new ForbiddenException("Not authorized to reassign task");
            }
            projectAccessService.validateAssignee(access, req.getAssignedTo(), token);
        }
        long sequence = allocateSequence(workspaceId, projectId);
        if (req.getAssignedTo() != null) {
            task.setAssignedTo(req.getAssignedTo());
        }
        if (req.getTitle() != null) {
            task.setTitle(req.getTitle());
        }
        if (req.getDescription() != null) {
            task.setDescription(req.getDescription());
        }
        if (req.getPriority() != null) {
            task.setPriority(req.getPriority());
        }

        TaskStatus newStatus = req.getStatus() == null ? task.getStatus() : req.getStatus();
        if (req.getPosition() != null || newStatus != task.getStatus()) {
            List<Task> column = taskRepository
                    .findByProjectIdAndWorkspaceIdAndStatusOrderByPositionAsc(projectId, workspaceId, newStatus)
                    .stream().filter(t -> !t.getId().equals(task.getId())).toList();
            task.setPosition(KanbanPositionService.resolvePosition(column, req.getPosition(), task));
            task.setStatus(newStatus);
        }
        task.setUpdatedAt(Instant.now());
        Task saved = taskRepository.saveAndFlush(task);
        appendOutbox(sequence, TaskEvents.TYPE_UPDATED, saved, userId);
        cacheService.evictTaskCaches(workspaceId, projectId);
        return toResponse(saved);
    }

    @Transactional
    public void deleteTask(UUID workspaceId, UUID projectId, UUID taskId, UUID userId, String token) {
        var access = projectAccessService.resolveProject(workspaceId, projectId, userId, token);
        Task task = requireTask(workspaceId, projectId, taskId);
        boolean trio = access.effectiveRole() == ProjectRole.PROJECT_OWNER
                || userId.equals(task.getCreatedBy())
                || userId.equals(task.getAssignedTo());
        if (!trio) {
            throw new ForbiddenException("Not authorized to delete this task");
        }
        long sequence = allocateSequence(workspaceId, projectId);
        TaskEvent event = buildEvent(TaskEvents.TYPE_DELETED, task, userId, sequence);
        taskRepository.delete(task);
        appendOutboxEvent(sequence, event);
        cacheService.evictTaskCaches(workspaceId, projectId);
    }

    private Task requireTask(UUID workspaceId, UUID projectId, UUID taskId) {
        return taskRepository.findByIdAndProjectIdAndWorkspaceId(taskId, projectId, workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found"));
    }

    private long allocateSequence(UUID workspaceId, UUID projectId) {
        return sequenceAllocator.allocate(workspaceId, projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));
    }

    private void appendOutbox(long sequence, String type, Task task, UUID userId) {
        appendOutboxEvent(sequence, buildEvent(type, task, userId, sequence));
    }

    private void appendOutboxEvent(long sequence, TaskEvent event) {
        String payload;
        try {
            payload = objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize task event", e);
        }
        OutboxEvent outbox = new OutboxEvent();
        outbox.setWorkspaceId(UUID.fromString(event.getWorkspaceId()));
        outbox.setProjectId(UUID.fromString(event.getProjectId()));
        outbox.setSequenceNumber(sequence);
        outbox.setEventType(event.getType());
        outbox.setPayload(payload);
        outbox.setCreatedAt(Instant.now());
        outboxRepository.save(outbox);
    }

    private TaskEvent buildEvent(String type, Task task, UUID userId, long sequenceNumber) {
        return TaskEvent.builder()
                .eventId(UUID.randomUUID().toString())
                .type(type)
                .taskId(task.getId().toString())
                .projectId(task.getProject().getId().toString())
                .workspaceId(task.getWorkspaceId() == null ? null : task.getWorkspaceId().toString())
                .sequenceNumber(sequenceNumber)
                .occurredAt(task.getUpdatedAt())
                .title(task.getTitle())
                .description(task.getDescription())
                .assignedTo(task.getAssignedTo() == null ? null : task.getAssignedTo().toString())
                .status(task.getStatus() == null ? null : task.getStatus().name())
                .priority(task.getPriority() == null ? null : task.getPriority().name())
                .position(task.getPosition())
                .version(task.getVersion())
                .updatedBy(userId.toString())
                .build();
    }

    private TaskResponse toResponse(Task task) {
        return TaskResponse.builder()
                .id(task.getId())
                .projectId(task.getProject().getId())
                .workspaceId(task.getWorkspaceId())
                .assignedTo(task.getAssignedTo())
                .title(task.getTitle())
                .description(task.getDescription())
                .status(task.getStatus())
                .priority(task.getPriority())
                .position(task.getPosition())
                .createdBy(task.getCreatedBy())
                .createdAt(task.getCreatedAt())
                .updatedAt(task.getUpdatedAt())
                .version(task.getVersion())
                .build();
    }
}
