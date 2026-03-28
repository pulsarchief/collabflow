package com.collabflow.common.dto;

import com.collabflow.common.enums.WorkspaceRole;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;

@Data
public class InviteCreateRequest {

    private WorkspaceRole role;

    @Min(value = 1, message = "maxUses must be at least 1")
    @Max(value = 1000, message = "maxUses must be at most 1000")
    private Integer maxUses;

    @Min(value = 1, message = "expiresInDays must be at least 1")
    @Max(value = 30, message = "expiresInDays must be at most 30")
    private Integer expiresInDays;
}
