package com.collabflow.notification.service;

import java.nio.charset.StandardCharsets;

import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

import com.collabflow.common.dto.TaskEvent;
import com.collabflow.common.messaging.TaskEvents;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Component
@RequiredArgsConstructor
@Slf4j
public class TaskUpdateListener implements MessageListener {

    private final SimpMessagingTemplate messagingTemplate;
    private final ObjectMapper objectMapper;
    private final SessionRegistry sessionRegistry;

    @Override
    public void onMessage(Message message, byte[] pattern) {
        try {
            TaskEvent event = objectMapper.readValue(
                    new String(message.getBody(), StandardCharsets.UTF_8), TaskEvent.class);
            messagingTemplate.convertAndSend(TaskEvents.PROJECT_TOPIC_PREFIX + event.getProjectId(), event);
            if (event.getWorkspaceId() != null) {
                sessionRegistry.recordProjectWorkspace(event.getProjectId(), event.getWorkspaceId());
                messagingTemplate.convertAndSend(TaskEvents.WORKSPACE_TOPIC_PREFIX + event.getWorkspaceId(), event);
            }
        } catch (Exception e) {
            log.error("Error processing task update message from Redis", e);
        }
    }
}
