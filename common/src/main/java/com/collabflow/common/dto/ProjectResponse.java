package com.collabflow.common.dto;

import java.time.Instant;
import java.util.UUID;

import com.collabflow.common.enums.ProjectRole;
import com.collabflow.common.enums.ProjectVisibility;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProjectResponse {

    private UUID id;
    private String name;
    private String description;
    private UUID workspaceId;
    private ProjectVisibility visibility;
    private UUID ownerId;
    private Instant createdAt;
    private ProjectRole effectiveRole;
    private long eventSequence;
}
