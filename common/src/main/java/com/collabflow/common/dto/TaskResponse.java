package com.collabflow.common.dto;

import java.time.Instant;
import java.util.UUID;

import com.collabflow.common.enums.TaskPriority;
import com.collabflow.common.enums.TaskStatus;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TaskResponse {

    private UUID id;
    private UUID projectId;
    private UUID workspaceId;
    private UUID assignedTo;
    private String title;
    private String description;
    private TaskStatus status;
    private TaskPriority priority;
    private Long position;
    private UUID createdBy;
    private Instant createdAt;
    private Instant updatedAt;
    private long version;
}
