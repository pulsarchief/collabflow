package com.collabflow.common.messaging;

import java.util.UUID;

import com.collabflow.common.enums.WorkspaceRole;
import com.collabflow.common.enums.WorkspaceStatus;

public record WorkspaceMemberUpserted(
        String type,
        UUID workspaceId,
        UUID userId,
        WorkspaceRole workspaceRole,
        WorkspaceStatus workspaceStatus) {

    public WorkspaceMemberUpserted(UUID workspaceId, UUID userId, WorkspaceRole workspaceRole,
            WorkspaceStatus workspaceStatus) {
        this(WorkspaceEvents.TYPE_MEMBER_UPSERTED, workspaceId, userId, workspaceRole, workspaceStatus);
    }
}
