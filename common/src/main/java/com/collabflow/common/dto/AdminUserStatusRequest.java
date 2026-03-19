package com.collabflow.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class AdminUserStatusRequest {

    @NotNull(message = "locked is required")
    private Boolean locked;

    @NotBlank(message = "reason is required")
    private String reason;
}
