package com.collabflow.common.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class TaskUpdateRequest {

    @Pattern(regexp = "^(BACKLOG|IN_PROGRESS|DONE)$",
            message = "status must be BACKLOG, IN_PROGRESS or DONE")
    private String status;

    @Pattern(regexp = "(?s).*\\S.*", message = "title must not be blank")
    @Size(max = 200, message = "title must be at most 200 characters")
    private String title;

    @Size(max = 2000, message = "description must be at most 2000 characters")
    private String description;
}
