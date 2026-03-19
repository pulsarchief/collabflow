package com.collabflow.notification.service;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.Message;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import com.fasterxml.jackson.databind.ObjectMapper;

class WorkspaceEventListenerTest {

    private final SimpMessagingTemplate messagingTemplate = mock(SimpMessagingTemplate.class);
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
    private final SessionRegistry sessionRegistry = mock(SessionRegistry.class);
    private final WorkspaceEventListener listener = new WorkspaceEventListener(
            messagingTemplate, objectMapper, sessionRegistry);

    private Message messageWithBody(String json) {
        Message message = mock(Message.class);
        when(message.getBody()).thenReturn(json.getBytes(StandardCharsets.UTF_8));
        return message;
    }

    @Test
    void memberRemovedForwardsAndClosesUserSessions() {
        String workspaceId = UUID.randomUUID().toString();
        String userId = UUID.randomUUID().toString();
        String json = "{\"type\":\"WORKSPACE_MEMBER_REMOVED\",\"workspaceId\":\"" + workspaceId + "\","
                + "\"userId\":\"" + userId + "\"}";

        listener.onMessage(messageWithBody(json), new byte[0]);

        verify(messagingTemplate).convertAndSend(eq("/topic/workspace." + workspaceId),
                org.mockito.ArgumentMatchers.any(Object.class));
        verify(sessionRegistry).closeSessionsForUser(userId);
    }

    @Test
    void suspendedClosesWorkspaceSessions() {
        String workspaceId = UUID.randomUUID().toString();
        String json = "{\"type\":\"WORKSPACE_STATUS_CHANGED\",\"workspaceId\":\"" + workspaceId + "\","
                + "\"status\":\"SUSPENDED\"}";

        listener.onMessage(messageWithBody(json), new byte[0]);

        verify(sessionRegistry).closeSessionsForWorkspace(workspaceId);
    }
}
