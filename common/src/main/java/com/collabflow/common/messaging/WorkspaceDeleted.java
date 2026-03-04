package com.collabflow.common.messaging;

import java.util.UUID;

public record WorkspaceDeleted(
        String type,
        UUID workspaceId) {

    public WorkspaceDeleted(UUID workspaceId) {
        this(WorkspaceEvents.TYPE_DELETED, workspaceId);
    }
}
