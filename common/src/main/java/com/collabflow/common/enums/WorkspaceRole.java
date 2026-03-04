package com.collabflow.common.enums;

public enum WorkspaceRole {
    WORKSPACE_OWNER(4),
    WORKSPACE_ADMIN(3),
    WORKSPACE_MEMBER(2),
    WORKSPACE_GUEST(1);

    private final int rank;

    WorkspaceRole(int rank) {
        this.rank = rank;
    }

    public boolean isAtLeast(WorkspaceRole other) {
        return this.rank >= other.rank;
    }
}
