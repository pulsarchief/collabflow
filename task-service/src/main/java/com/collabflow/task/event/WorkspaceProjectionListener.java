package com.collabflow.task.event;

import java.nio.charset.StandardCharsets;

import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.collabflow.common.messaging.WorkspaceDeleted;
import com.collabflow.common.messaging.WorkspaceEvents;
import com.collabflow.common.messaging.WorkspaceMemberRemoved;
import com.collabflow.common.messaging.WorkspaceMemberUpserted;
import com.collabflow.common.messaging.WorkspaceStatusChanged;
import com.collabflow.task.repo.ProjectMemberRepository;
import com.collabflow.task.repo.ProjectRepository;
import com.collabflow.task.repo.TaskRepository;
import com.collabflow.task.service.TaskRedisCacheService;
import com.collabflow.task.service.WorkspaceProjectionService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Component
@RequiredArgsConstructor
@Slf4j
public class WorkspaceProjectionListener implements MessageListener {

    private final WorkspaceProjectionService projectionService;
    private final ProjectMemberRepository projectMemberRepository;
    private final TaskRepository taskRepository;
    private final ProjectRepository projectRepository;
    private final TaskRedisCacheService cacheService;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional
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
                    projectionService.upsertFromEvent(event.workspaceId(), event.userId(),
                            event.workspaceRole(), event.workspaceStatus());
                    cacheService.evictUserAcls(event.workspaceId(), event.userId());
                    cacheService.evictWorkspaceTaskCaches(event.workspaceId());
                }
                case WorkspaceEvents.TYPE_MEMBER_REMOVED -> {
                    WorkspaceMemberRemoved event = objectMapper.treeToValue(root, WorkspaceMemberRemoved.class);
                    projectionService.deleteMembership(event.workspaceId(), event.userId());
                    projectMemberRepository.deleteByUserIdAndWorkspaceId(event.userId(), event.workspaceId());
                    cacheService.evictUserAcls(event.workspaceId(), event.userId());
                    cacheService.evictWorkspaceTaskCaches(event.workspaceId());
                }
                case WorkspaceEvents.TYPE_STATUS_CHANGED -> {
                    WorkspaceStatusChanged event = objectMapper.treeToValue(root, WorkspaceStatusChanged.class);
                    projectionService.updateStatusForWorkspace(event.workspaceId(), event.status());
                    cacheService.evictWorkspace(event.workspaceId());
                    cacheService.evictAllProjectAcls();
                }
                case WorkspaceEvents.TYPE_DELETED -> {
                    WorkspaceDeleted event = objectMapper.treeToValue(root, WorkspaceDeleted.class);
                    projectionService.deleteWorkspace(event.workspaceId());
                    projectMemberRepository.deleteByWorkspaceId(event.workspaceId());
                    taskRepository.deleteByWorkspaceId(event.workspaceId());
                    projectRepository.deleteByWorkspaceId(event.workspaceId());
                    cacheService.evictWorkspace(event.workspaceId());
                    cacheService.evictAllProjectAcls();
                }
                default -> log.warn("Unknown workspace event type {} ignored", type);
            }
        } catch (Exception e) {
            log.error("Error processing workspace event from Redis", e);
        }
    }
}
