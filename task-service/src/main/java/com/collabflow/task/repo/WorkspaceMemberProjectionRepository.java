package com.collabflow.task.repo;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import com.collabflow.common.enums.WorkspaceStatus;
import com.collabflow.task.model.WorkspaceMemberProjection;
import com.collabflow.task.model.WorkspaceMemberProjectionId;

public interface WorkspaceMemberProjectionRepository
        extends JpaRepository<WorkspaceMemberProjection, WorkspaceMemberProjectionId> {

    List<WorkspaceMemberProjection> findByIdWorkspaceId(UUID workspaceId);

    @Modifying
    @Query("update WorkspaceMemberProjection p set p.workspaceStatus = :status, p.updatedAt = :now "
            + "where p.id.workspaceId = :workspaceId")
    void updateStatusByWorkspaceId(UUID workspaceId, WorkspaceStatus status, Instant now);

    @Modifying
    @Query("delete from WorkspaceMemberProjection p where p.id.workspaceId = :workspaceId")
    void deleteByWorkspaceId(UUID workspaceId);
}
