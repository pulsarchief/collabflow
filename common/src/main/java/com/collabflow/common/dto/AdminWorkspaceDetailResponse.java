package com.collabflow.common.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.collabflow.common.enums.WorkspaceStatus;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminWorkspaceDetailResponse {

    private UUID id;
    private String name;
    private WorkspaceStatus status;
    private UUID createdBy;
    private Instant createdAt;
    private List<WorkspaceMemberResponse> members;
}
