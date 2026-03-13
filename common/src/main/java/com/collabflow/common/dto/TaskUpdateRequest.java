package com.collabflow.common.dto;

import java.util.UUID;

import com.collabflow.common.enums.TaskPriority;
import com.collabflow.common.enums.TaskStatus;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class TaskUpdateRequest {

    private TaskStatus status;

    @Pattern(regexp = "(?s).*\\S.*", message = "title must not be blank")
    @Size(max = 200, message = "title must be at most 200 characters")
    private String title;

    @Size(max = 2000, message = "description must be at most 2000 characters")
    private String description;

    private TaskPriority priority;

    private Long position;

    private UUID assignedTo;

    private Long version;
}
