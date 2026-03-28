package com.collabflow.common.dto;

import com.collabflow.common.enums.PlatformRole;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class AdminPlatformRoleRequest {

    @NotNull(message = "platformRole is required")
    private PlatformRole platformRole;

    @NotBlank(message = "reason is required")
    private String reason;
}
