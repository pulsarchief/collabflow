package com.collabflow.common.dto;

import java.time.Instant;
import java.util.UUID;

import com.collabflow.common.enums.WorkspaceRole;
import com.collabflow.common.enums.WorkspaceStatus;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkspaceResponse {

    private UUID id;
    private String name;
    private WorkspaceStatus status;
    private UUID createdBy;
    private Instant createdAt;
    private WorkspaceRole role;
    private Long memberCount;
}
