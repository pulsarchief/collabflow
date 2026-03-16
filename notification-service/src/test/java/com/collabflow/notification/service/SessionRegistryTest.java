package com.collabflow.notification.service;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.web.socket.WebSocketSession;

class SessionRegistryTest {

    private WebSocketSession session(String id) {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getId()).thenReturn(id);
        when(session.isOpen()).thenReturn(true);
        return session;
    }

    @Test
    void closingForUserClosesOnlyTheirSessions() throws Exception {
        SessionRegistry registry = new SessionRegistry();
        WebSocketSession mine = session("s1");
        WebSocketSession other = session("s2");
        registry.register(mine);
        registry.register(other);
        String userId = UUID.randomUUID().toString();
        registry.bindUser("s1", userId);
        registry.bindUser("s2", UUID.randomUUID().toString());

        registry.closeSessionsForUser(userId);

        verify(mine).close();
        verify(other, org.mockito.Mockito.never()).close();
    }

    @Test
    void closingForWorkspaceIncludesMappedProjectSubscribers() throws Exception {
        SessionRegistry registry = new SessionRegistry();
        WebSocketSession projectSession = session("s1");
        WebSocketSession otherSession = session("s2");
        registry.register(projectSession);
        registry.register(otherSession);
        String workspaceId = UUID.randomUUID().toString();
        String projectId = UUID.randomUUID().toString();
        registry.recordProjectWorkspace(projectId, workspaceId);
        registry.recordSubscription("s1", "/topic/project." + projectId);
        registry.recordSubscription("s2", "/topic/project." + UUID.randomUUID());

        registry.closeSessionsForWorkspace(workspaceId);

        verify(projectSession).close();
        verify(otherSession, org.mockito.Mockito.never()).close();
    }
}
