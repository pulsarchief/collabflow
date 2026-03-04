package com.collabflow.common.enums;

public enum ProjectRole {
    PROJECT_OWNER(3),
    PROJECT_CONTRIBUTOR(2),
    PROJECT_VIEWER(1);

    private final int rank;

    ProjectRole(int rank) {
        this.rank = rank;
    }

    public boolean isAtLeast(ProjectRole other) {
        return this.rank >= other.rank;
    }
}
