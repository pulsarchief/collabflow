package com.collabflow.notification.service;

import java.nio.charset.StandardCharsets;

import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

import com.collabflow.common.enums.WorkspaceStatus;
import com.collabflow.common.messaging.TaskEvents;
import com.collabflow.common.messaging.WorkspaceDeleted;
import com.collabflow.common.messaging.WorkspaceEvents;
import com.collabflow.common.messaging.WorkspaceMemberRemoved;
import com.collabflow.common.messaging.WorkspaceMemberUpserted;
import com.collabflow.common.messaging.WorkspaceStatusChanged;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Component
@RequiredArgsConstructor
@Slf4j
public class WorkspaceEventListener implements MessageListener {

    private final SimpMessagingTemplate messagingTemplate;
    private final ObjectMapper objectMapper;
    private final SessionRegistry sessionRegistry;

    @Override
    public void onMessage(Message message, byte[] pattern) {
        try {
            JsonNode root = objectMapper.readTree(new String(message.getBody(), StandardCharsets.UTF_8));
            String type = root.path("type").asText(null);
            if (type == null) {
                log.warn("Workspace event without type ignored");
                return;
            }
            switch (type) {
                case WorkspaceEvents.TYPE_MEMBER_UPSERTED -> {
                    WorkspaceMemberUpserted event = objectMapper.treeToValue(root, WorkspaceMemberUpserted.class);
                    forward(event.workspaceId().toString(), event);
                }
                case WorkspaceEvents.TYPE_MEMBER_REMOVED -> {
                    WorkspaceMemberRemoved event = objectMapper.treeToValue(root, WorkspaceMemberRemoved.class);
                    forward(event.workspaceId().toString(), event);
                    sessionRegistry.closeSessionsForUser(event.userId().toString());
                }
                case WorkspaceEvents.TYPE_STATUS_CHANGED -> {
                    WorkspaceStatusChanged event = objectMapper.treeToValue(root, WorkspaceStatusChanged.class);
                    forward(event.workspaceId().toString(), event);
                    if (event.status() == WorkspaceStatus.SUSPENDED) {
                        sessionRegistry.closeSessionsForWorkspace(event.workspaceId().toString());
                    }
                }
                case WorkspaceEvents.TYPE_DELETED -> {
                    WorkspaceDeleted event = objectMapper.treeToValue(root, WorkspaceDeleted.class);
                    forward(event.workspaceId().toString(), event);
                    sessionRegistry.closeSessionsForWorkspace(event.workspaceId().toString());
                }
                default -> log.warn("Unknown workspace event type {} ignored", type);
            }
        } catch (Exception e) {
            log.error("Error processing workspace event from Redis", e);
        }
    }

    private void forward(String workspaceId, Object event) {
        messagingTemplate.convertAndSend(TaskEvents.WORKSPACE_TOPIC_PREFIX + workspaceId, event);
    }
}
