package com.collabflow.common.dto;

import java.util.UUID;

import com.collabflow.common.enums.ProjectRole;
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
public class InternalAccessResponse {

    private UUID projectId;
    private UUID workspaceId;
    private UUID userId;
    private WorkspaceStatus workspaceStatus;
    private WorkspaceRole workspaceRole;
    private ProjectRole effectiveRole;
}
