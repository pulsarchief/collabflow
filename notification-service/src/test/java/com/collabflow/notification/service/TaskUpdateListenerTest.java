package com.collabflow.notification.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.connection.Message;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import com.collabflow.common.dto.TaskEvent;
import com.fasterxml.jackson.databind.ObjectMapper;

class TaskUpdateListenerTest {

    private final SimpMessagingTemplate messagingTemplate = mock(SimpMessagingTemplate.class);
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
    private final SessionRegistry sessionRegistry = mock(SessionRegistry.class);

    private final TaskUpdateListener listener = new TaskUpdateListener(
            messagingTemplate, objectMapper, sessionRegistry);

    private String destination;

    @BeforeEach
    void setUp() {
        destination = "/topic/project." + UUID.randomUUID();
    }

    private Message messageWithBody(String json) {
        Message message = mock(Message.class);
        when(message.getBody()).thenReturn(json.getBytes(StandardCharsets.UTF_8));
        return message;
    }

    private TaskEvent sentEvent() {
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(messagingTemplate).convertAndSend(eq(destination), captor.capture());
        return (TaskEvent) captor.getValue();
    }

    @Test
    void forwardsSnapshotEventToProjectTopic() {
        String projectId = destination.substring("/topic/project.".length());
        String json = "{\"eventId\":\"evt-1\",\"type\":\"UPDATED\",\"taskId\":\"t-1\","
                + "\"projectId\":\"" + projectId + "\",\"occurredAt\":\"2026-12-12T10:00:00Z\","
                + "\"title\":\"Task\",\"description\":\"Details\",\"assignedTo\":\"u-1\","
                + "\"status\":\"IN_PROGRESS\",\"updatedBy\":\"u-2\"}";

        listener.onMessage(messageWithBody(json), new byte[0]);

        TaskEvent event = sentEvent();
        assertEquals("evt-1", event.getEventId());
        assertEquals("Task", event.getTitle());
        assertEquals("IN_PROGRESS", event.getStatus());
    }

    @Test
    void forwardsToWorkspaceTopicWhenWorkspaceIdPresent() {
        String projectId = destination.substring("/topic/project.".length());
        String workspaceId = UUID.randomUUID().toString();
        String json = "{\"type\":\"CREATED\",\"taskId\":\"t-1\",\"projectId\":\"" + projectId + "\","
                + "\"workspaceId\":\"" + workspaceId + "\",\"status\":\"BACKLOG\",\"updatedBy\":\"u-1\"}";

        listener.onMessage(messageWithBody(json), new byte[0]);

        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(messagingTemplate).convertAndSend(eq("/topic/workspace." + workspaceId), captor.capture());
        verify(sessionRegistry).recordProjectWorkspace(projectId, workspaceId);
    }

    @Test
    void forwardsLegacyEventWithoutNewFields() {
        String projectId = destination.substring("/topic/project.".length());
        String json = "{\"type\":\"CREATED\",\"taskId\":\"t-1\","
                + "\"projectId\":\"" + projectId + "\",\"status\":\"BACKLOG\",\"updatedBy\":\"u-1\"}";

        listener.onMessage(messageWithBody(json), new byte[0]);

        TaskEvent event = sentEvent();
        assertEquals("CREATED", event.getType());
        assertNull(event.getEventId());
        assertNull(event.getOccurredAt());
    }
}
