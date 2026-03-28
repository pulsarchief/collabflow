package com.collabflow.common.dto;

import com.collabflow.common.enums.WorkspaceRole;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class WorkspaceMemberRoleRequest {

    @NotNull(message = "role is required")
    private WorkspaceRole role;
}
