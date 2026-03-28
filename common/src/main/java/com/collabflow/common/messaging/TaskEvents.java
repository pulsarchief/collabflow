package com.collabflow.common.messaging;

public final class TaskEvents {

    public static final String CHANNEL = "task-updates";
    public static final String PROJECT_TOPIC_PREFIX = "/topic/project.";
    public static final String WORKSPACE_TOPIC_PREFIX = "/topic/workspace.";
    public static final String TYPE_CREATED = "CREATED";
    public static final String TYPE_UPDATED = "UPDATED";
    public static final String TYPE_DELETED = "DELETED";

    private TaskEvents() {
    }
}
