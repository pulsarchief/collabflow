package com.collabflow.common.dto;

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
public class InternalMembershipResponse {

    private UUID workspaceId;
    private UUID userId;
    private WorkspaceRole workspaceRole;
    private WorkspaceStatus workspaceStatus;
}
