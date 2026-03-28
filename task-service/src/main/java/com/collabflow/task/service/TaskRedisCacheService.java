package com.collabflow.task.service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import com.collabflow.common.dto.ProjectSummaryResponse;
import com.collabflow.common.dto.TaskResponse;
import com.collabflow.common.enums.ProjectRole;
import com.collabflow.common.enums.WorkspaceRole;
import com.collabflow.common.enums.WorkspaceStatus;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@RequiredArgsConstructor
@Slf4j
public class TaskRedisCacheService {

    private static final Duration TASKS_TTL = Duration.ofSeconds(30);
    private static final Duration SUMMARY_TTL = Duration.ofSeconds(15);
    private static final Duration ACL_TTL = Duration.ofSeconds(300);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public static String tasksKey(UUID workspaceId, UUID projectId) {
        return "ws:" + workspaceId + ":projectTasks::" + projectId;
    }

    public static String summaryKey(UUID workspaceId, UUID projectId) {
        return "ws:" + workspaceId + ":projectSummary::" + projectId;
    }

    public static String aclProjectKey(UUID projectId, UUID userId) {
        return "acl:proj:" + projectId + ":user:" + userId;
    }

    public static String aclWorkspaceKey(UUID workspaceId, UUID userId) {
        return "acl:ws:" + workspaceId + ":user:" + userId;
    }

    public Optional<List<TaskResponse>> getTasks(UUID workspaceId, UUID projectId) {
        String key = tasksKey(workspaceId, projectId);
        String json = redisTemplate.opsForValue().get(key);
        if (json == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(objectMapper.readValue(json, new TypeReference<List<TaskResponse>>() {
            }));
        } catch (Exception e) {
            log.warn("Discarding corrupt task cache entry {}: {}", key, e.toString());
            redisTemplate.delete(key);
            return Optional.empty();
        }
    }

    public void putTasks(UUID workspaceId, UUID projectId, List<TaskResponse> tasks) {
        try {
            redisTemplate.opsForValue().set(tasksKey(workspaceId, projectId),
                    objectMapper.writeValueAsString(tasks), TASKS_TTL);
        } catch (Exception e) {
            log.warn("Failed to cache tasks for project {}: {}", projectId, e.toString());
        }
    }

    public Optional<ProjectSummaryResponse> getSummary(UUID workspaceId, UUID projectId) {
        String key = summaryKey(workspaceId, projectId);
        String json = redisTemplate.opsForValue().get(key);
        if (json == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(objectMapper.readValue(json, ProjectSummaryResponse.class));
        } catch (Exception e) {
            log.warn("Discarding corrupt summary cache entry {}: {}", key, e.toString());
            redisTemplate.delete(key);
            return Optional.empty();
        }
    }

    public void putSummary(UUID workspaceId, UUID projectId, ProjectSummaryResponse summary) {
        try {
            redisTemplate.opsForValue().set(summaryKey(workspaceId, projectId),
                    objectMapper.writeValueAsString(summary), SUMMARY_TTL);
        } catch (Exception e) {
            log.warn("Failed to cache summary for project {}: {}", projectId, e.toString());
        }
    }

    public void writeAclProject(UUID projectId, UUID userId, WorkspaceStatus status, ProjectRole role) {
        redisTemplate.opsForValue().set(aclProjectKey(projectId, userId),
                status.name() + ":" + role.name(), ACL_TTL);
    }

    public void writeAclWorkspace(UUID workspaceId, UUID userId, WorkspaceStatus status, WorkspaceRole role) {
        redisTemplate.opsForValue().set(aclWorkspaceKey(workspaceId, userId),
                status.name() + ":" + role.name(), ACL_TTL);
    }

    public void evictTaskCaches(UUID workspaceId, UUID projectId) {
        redisTemplate.delete(List.of(tasksKey(workspaceId, projectId), summaryKey(workspaceId, projectId)));
    }

    public void evictUserProjectAcl(UUID projectId, UUID userId) {
        redisTemplate.delete(aclProjectKey(projectId, userId));
    }

    public void evictUserAcls(UUID workspaceId, UUID userId) {
        redisTemplate.delete(aclWorkspaceKey(workspaceId, userId));
        deletePattern("acl:proj:*:user:" + userId);
    }

    public void evictProjectAcls(UUID projectId) {
        deletePattern("acl:proj:" + projectId + ":user:*");
    }

    public void evictAllProjectAcls() {
        deletePattern("acl:proj:*");
    }

    public void evictWorkspaceTaskCaches(UUID workspaceId) {
        deletePattern("ws:" + workspaceId + ":projectTasks::*");
        deletePattern("ws:" + workspaceId + ":projectSummary::*");
    }

    public void evictWorkspace(UUID workspaceId) {
        evictWorkspaceTaskCaches(workspaceId);
        deletePattern("acl:ws:" + workspaceId + ":user:*");
    }

    private void deletePattern(String pattern) {
        try (Cursor<String> cursor = redisTemplate.scan(ScanOptions.scanOptions().match(pattern).count(200).build())) {
            List<String> keys = new ArrayList<>();
            while (cursor.hasNext()) {
                keys.add(cursor.next());
                if (keys.size() >= 500) {
                    redisTemplate.delete(keys);
                    keys.clear();
                }
            }
            if (!keys.isEmpty()) {
                redisTemplate.delete(keys);
            }
        } catch (Exception e) {
            log.warn("Failed to evict Redis keys matching {}: {}", pattern, e.toString());
        }
    }
}
