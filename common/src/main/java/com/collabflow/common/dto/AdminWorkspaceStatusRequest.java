package com.collabflow.common.dto;

import com.collabflow.common.enums.WorkspaceStatus;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class AdminWorkspaceStatusRequest {

    @NotNull(message = "status is required")
    private WorkspaceStatus status;

    @NotBlank(message = "reason is required")
    private String reason;
}
