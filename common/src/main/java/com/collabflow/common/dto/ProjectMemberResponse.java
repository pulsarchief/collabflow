package com.collabflow.common.dto;

import java.util.UUID;

import com.collabflow.common.enums.ProjectRole;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProjectMemberResponse {

    private UUID userId;
    private ProjectRole role;
}
