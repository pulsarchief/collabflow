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
public class WorkspaceMemberResponse {

    private UUID userId;
    private String email;
    private String name;
    private WorkspaceRole role;
    private Instant createdAt;
}
