package com.collabflow.task.model;

import java.time.Instant;

import com.collabflow.common.enums.WorkspaceRole;
import com.collabflow.common.enums.WorkspaceStatus;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "workspace_members_projection")
@Getter
@Setter
public class WorkspaceMemberProjection {

    @EmbeddedId
    private WorkspaceMemberProjectionId id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private WorkspaceRole workspaceRole;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private WorkspaceStatus workspaceStatus;

    @Column(nullable = false)
    private Instant updatedAt;

    public WorkspaceMemberProjection() {
    }

    public WorkspaceMemberProjection(WorkspaceMemberProjectionId id, WorkspaceRole workspaceRole,
            WorkspaceStatus workspaceStatus, Instant updatedAt) {
        this.id = id;
        this.workspaceRole = workspaceRole;
        this.workspaceStatus = workspaceStatus;
        this.updatedAt = updatedAt;
    }
}
