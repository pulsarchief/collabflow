package com.collabflow.common.messaging;

public final class WorkspaceEvents {

    public static final String CHANNEL = "workspace-events";

    public static final String TYPE_MEMBER_UPSERTED = "WORKSPACE_MEMBER_UPSERTED";
    public static final String TYPE_MEMBER_REMOVED = "WORKSPACE_MEMBER_REMOVED";
    public static final String TYPE_STATUS_CHANGED = "WORKSPACE_STATUS_CHANGED";
    public static final String TYPE_DELETED = "WORKSPACE_DELETED";

    private WorkspaceEvents() {
    }
}
