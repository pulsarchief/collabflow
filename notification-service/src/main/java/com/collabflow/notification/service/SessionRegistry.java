package com.collabflow.notification.service;

import java.io.IOException;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

import lombok.extern.slf4j.Slf4j;

@Component
@Slf4j
public class SessionRegistry {

    private final Map<String, WebSocketSession> sessionsById = new ConcurrentHashMap<>();
    private final Map<String, String> userBySessionId = new ConcurrentHashMap<>();
    private final Map<String, Set<String>> sessionIdsByUser = new ConcurrentHashMap<>();
    private final Map<String, Set<String>> destinationsBySessionId = new ConcurrentHashMap<>();
    private final Map<String, String> workspaceByProjectId = new ConcurrentHashMap<>();

    public void register(WebSocketSession session) {
        if (session != null && session.getId() != null) {
            sessionsById.put(session.getId(), session);
        }
    }

    public void bindUser(String sessionId, String userId) {
        if (sessionId == null || userId == null) {
            return;
        }
        userBySessionId.put(sessionId, userId);
        sessionIdsByUser.computeIfAbsent(userId, ignored -> ConcurrentHashMap.newKeySet()).add(sessionId);
    }

    public void recordSubscription(String sessionId, String destination) {
        if (sessionId == null || destination == null) {
            return;
        }
        destinationsBySessionId.computeIfAbsent(sessionId, ignored -> ConcurrentHashMap.newKeySet())
                .add(destination);
    }

    public void recordProjectWorkspace(String projectId, String workspaceId) {
        if (projectId != null && workspaceId != null) {
            workspaceByProjectId.put(projectId, workspaceId);
        }
    }

    public void removeSession(String sessionId) {
        if (sessionId == null) {
            return;
        }
        sessionsById.remove(sessionId);
        destinationsBySessionId.remove(sessionId);
        String userId = userBySessionId.remove(sessionId);
        if (userId != null) {
            Set<String> sessions = sessionIdsByUser.get(userId);
            if (sessions != null) {
                sessions.remove(sessionId);
                if (sessions.isEmpty()) {
                    sessionIdsByUser.remove(userId);
                }
            }
        }
    }

    @EventListener
    public void onSessionDisconnect(SessionDisconnectEvent event) {
        removeSession(event.getSessionId());
    }

    public void closeSessionsForUser(String userId) {
        if (userId == null) {
            return;
        }
        Set<String> sessionIds = sessionIdsByUser.get(userId);
        if (sessionIds == null) {
            return;
        }
        for (String sessionId : new HashSet<>(sessionIds)) {
            closeSessionById(sessionId);
        }
    }

    public void closeSessionsForWorkspace(String workspaceId) {
        if (workspaceId == null) {
            return;
        }
        String workspaceDestination = "/topic/workspace." + workspaceId;
        Set<String> targets = new HashSet<>();
        destinationsBySessionId.forEach((sessionId, destinations) -> {
            for (String destination : destinations) {
                if (workspaceDestination.equals(destination)) {
                    targets.add(sessionId);
                    break;
                }
                if (destination.startsWith("/topic/project.")) {
                    String projectId = destination.substring("/topic/project.".length());
                    if (workspaceId.equals(workspaceByProjectId.get(projectId))) {
                        targets.add(sessionId);
                        break;
                    }
                }
            }
        });
        targets.forEach(this::closeSessionById);
    }

    private void closeSessionById(String sessionId) {
        WebSocketSession session = sessionsById.get(sessionId);
        if (session != null) {
            try {
                if (session.isOpen()) {
                    session.close();
                }
            } catch (IOException e) {
                log.warn("Failed to close WebSocket session {}", sessionId, e);
            }
        }
        removeSession(sessionId);
    }
}
