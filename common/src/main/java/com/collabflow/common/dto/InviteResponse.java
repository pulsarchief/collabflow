package com.collabflow.common.dto;

import java.time.Instant;
import java.util.UUID;

import com.collabflow.common.enums.WorkspaceRole;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InviteResponse {

    private UUID id;
    private WorkspaceRole role;
    private UUID invitedBy;
    private Instant expiresAt;
    private Integer maxUses;
    private Integer usedCount;
    private Instant revokedAt;
    private Instant createdAt;
}
