package com.collabflow.common.messaging;

import java.util.UUID;

public record WorkspaceMemberRemoved(
        String type,
        UUID workspaceId,
        UUID userId) {

    public WorkspaceMemberRemoved(UUID workspaceId, UUID userId) {
        this(WorkspaceEvents.TYPE_MEMBER_REMOVED, workspaceId, userId);
    }
}
