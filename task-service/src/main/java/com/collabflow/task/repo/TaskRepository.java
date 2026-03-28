package com.collabflow.task.repo;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import com.collabflow.common.enums.TaskPriority;
import com.collabflow.common.enums.TaskStatus;
import com.collabflow.task.model.Task;

public interface TaskRepository extends JpaRepository<Task, UUID> {

    List<Task> findByProjectIdAndWorkspaceIdOrderByStatusAscPositionAsc(UUID projectId, UUID workspaceId);

    Optional<Task> findByIdAndProjectIdAndWorkspaceId(UUID id, UUID projectId, UUID workspaceId);

    List<Task> findByProjectIdAndWorkspaceIdAndStatusOrderByPositionAsc(UUID projectId, UUID workspaceId,
            TaskStatus status);

    @Query("select coalesce(max(t.position), 0) from Task t where t.project.id = :projectId "
            + "and t.workspaceId = :workspaceId and t.status = :status")
    long findMaxPosition(UUID projectId, UUID workspaceId, TaskStatus status);

    @Modifying
    @Query("delete from Task t where t.project.id = :projectId")
    void deleteByProjectId(UUID projectId);

    @Modifying
    @Query("delete from Task t where t.workspaceId = :workspaceId")
    void deleteByWorkspaceId(UUID workspaceId);

    interface StatusCount {
        TaskStatus getStatus();

        long getCount();
    }

    interface PriorityCount {
        TaskPriority getPriority();

        long getCount();
    }

    interface AssigneeCount {
        UUID getUserId();

        long getCount();
    }

    @Query("select t.status as status, count(t) as count from Task t "
            + "where t.project.id = :projectId and t.workspaceId = :workspaceId group by t.status")
    List<StatusCount> countByStatus(UUID projectId, UUID workspaceId);

    @Query("select t.priority as priority, count(t) as count from Task t "
            + "where t.project.id = :projectId and t.workspaceId = :workspaceId group by t.priority")
    List<PriorityCount> countByPriority(UUID projectId, UUID workspaceId);

    @Query("select t.assignedTo as userId, count(t) as count from Task t "
            + "where t.project.id = :projectId and t.workspaceId = :workspaceId "
            + "and t.assignedTo is not null and t.status <> :doneStatus group by t.assignedTo")
    List<AssigneeCount> countOpenByAssignee(UUID projectId, UUID workspaceId, TaskStatus doneStatus);
}
