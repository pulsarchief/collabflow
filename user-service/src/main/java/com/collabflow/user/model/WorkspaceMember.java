package com.collabflow.user.model;

import java.time.Instant;

import com.collabflow.common.enums.WorkspaceRole;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "workspace_members")
@Getter
@Setter
public class WorkspaceMember {

    @EmbeddedId
    private WorkspaceMemberId id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private WorkspaceRole role;

    @Column(nullable = false)
    private Instant createdAt;

    public WorkspaceMember() {
    }

    public WorkspaceMember(WorkspaceMemberId id, WorkspaceRole role, Instant createdAt) {
        this.id = id;
        this.role = role;
        this.createdAt = createdAt;
    }
}
