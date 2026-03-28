package com.collabflow.user.model;

import java.time.Instant;
import java.util.UUID;

import com.collabflow.common.enums.WorkspaceRole;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "workspace_invites")
@Getter
@Setter
public class WorkspaceInvite {

    @Id
    @GeneratedValue
    private UUID id;

    @Column(nullable = false)
    private UUID workspaceId;

    @Column(nullable = false, unique = true, length = 64)
    private String tokenHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private WorkspaceRole role;

    @Column(nullable = false)
    private UUID invitedBy;

    @Column(nullable = false)
    private Instant expiresAt;

    @Column(nullable = false)
    private int maxUses = 1;

    @Column(nullable = false)
    private int usedCount = 0;

    private Instant revokedAt;

    @Column(nullable = false)
    private Instant createdAt;
}
