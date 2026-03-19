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
public class InviteCreateResponse {

    private UUID id;
    private String token;
    private WorkspaceRole role;
    private Instant expiresAt;
    private Integer maxUses;
    private Instant createdAt;
}
