package com.collabflow.common.dto;

import com.collabflow.common.enums.ProjectRole;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class ProjectMemberRequest {

    @NotNull(message = "role is required")
    private ProjectRole role;
}
