package com.collabflow.common.dto;

import java.time.Instant;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TaskEvent {
    private String eventId;
    private String type;
    private String taskId;
    private String projectId;
    private Instant occurredAt;
    private String title;
    private String description;
    private String assignedTo;
    private String status;
    private String updatedBy;
}
