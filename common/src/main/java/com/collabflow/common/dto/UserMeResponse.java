package com.collabflow.common.dto;

import java.util.List;
import java.util.UUID;

import com.collabflow.common.enums.PlatformRole;
import com.collabflow.common.enums.WorkspaceRole;
import com.collabflow.common.enums.WorkspaceStatus;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserMeResponse {

    private UUID userId;
    private String email;
    private String name;
    private PlatformRole platformRole;
    private List<WorkspaceSummary> workspaces;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class WorkspaceSummary {
        private UUID id;
        private String name;
        private WorkspaceStatus status;
        private WorkspaceRole role;
    }
}
