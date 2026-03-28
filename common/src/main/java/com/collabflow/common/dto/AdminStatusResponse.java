package com.collabflow.common.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminStatusResponse {

    private long userCount;
    private long lockedUserCount;
    private long workspaceCount;
    private long activeWorkspaceCount;
    private long suspendedWorkspaceCount;
}
