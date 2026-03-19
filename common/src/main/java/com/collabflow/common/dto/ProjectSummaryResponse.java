package com.collabflow.common.dto;

import java.util.Map;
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
public class ProjectSummaryResponse {

    private Map<TaskStatus, Long> statusCounts;
    private Map<TaskPriority, Long> priorityCounts;
    private Map<UUID, Long> assigneeOpenCounts;
}
