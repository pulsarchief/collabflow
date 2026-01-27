package com.collabflow.common.dto;

import java.util.UUID;

import lombok.Data;

@Data
public class TaskCreateRequest {
    private UUID projectId;
    private String title;
    private String description;
    private String assignedTo;
}
