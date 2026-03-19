package com.collabflow.common.messaging;

import java.util.UUID;

import com.collabflow.common.enums.WorkspaceStatus;

public record WorkspaceStatusChanged(
        String type,
        UUID workspaceId,
        WorkspaceStatus status) {

    public WorkspaceStatusChanged(UUID workspaceId, WorkspaceStatus status) {
        this(WorkspaceEvents.TYPE_STATUS_CHANGED, workspaceId, status);
    }
}
