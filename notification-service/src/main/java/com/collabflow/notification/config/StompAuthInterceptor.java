package com.collabflow.notification.config;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.collabflow.common.dto.InternalAccessResponse;
import com.collabflow.common.enums.ProjectRole;
import com.collabflow.common.enums.WorkspaceRole;
import com.collabflow.common.enums.WorkspaceStatus;
import com.collabflow.common.messaging.TaskEvents;
import com.collabflow.common.security.AuthenticatedUser;
import com.collabflow.common.security.JwtVerifier;
import com.collabflow.common.util.UuidParser;
import com.collabflow.notification.service.SessionRegistry;

import io.jsonwebtoken.JwtException;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;

@Component
@Slf4j
public class StompAuthInterceptor implements ChannelInterceptor {

    private static final String AUTH_HEADER = "Authorization";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final String SESSION_USER_ID = "userId";
    private static final String SESSION_TOKEN = "token";

    @Value("${jwt.secret}")
    private String secret;

    @Value("${app.task-service.url:http://localhost:8082}")
    private String taskServiceUrl;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Autowired
    private SessionRegistry sessionRegistry;

    private JwtVerifier verifier;
    private RestClient restClient;

    @PostConstruct
    void init() {
        this.verifier = JwtVerifier.create(secret);
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(500))
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofMillis(1000));
        this.restClient = RestClient.builder()
                .baseUrl(taskServiceUrl)
                .requestFactory(requestFactory)
                .build();
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() == null) {
            return message;
        }

        StompCommand command = accessor.getCommand();
        if (command == StompCommand.CONNECT || command == StompCommand.STOMP) {
            authenticate(accessor);
        } else if (command == StompCommand.SUBSCRIBE) {
            authorizeSubscription(accessor);
        } else if (command == StompCommand.DISCONNECT) {
            if (sessionRegistry != null) {
                sessionRegistry.removeSession(accessor.getSessionId());
            }
        }
        return message;
    }

    private void authenticate(StompHeaderAccessor accessor) {
        List<String> authHeaders = accessor.getNativeHeader(AUTH_HEADER);
        String authHeader = (authHeaders == null || authHeaders.isEmpty()) ? null : authHeaders.get(0);

        if (authHeader == null || !authHeader.startsWith(BEARER_PREFIX)) {
            throw new MessageDeliveryException("Missing or invalid Authorization header");
        }

        String token = authHeader.substring(BEARER_PREFIX.length());
        try {
            AuthenticatedUser user = verifier.verify(token);

            Map<String, Object> sessionAttributes = accessor.getSessionAttributes();
            if (sessionAttributes == null) {
                throw new MessageDeliveryException("No STOMP session attributes");
            }
            sessionAttributes.put(SESSION_USER_ID, user.userId().toString());
            sessionAttributes.put(SESSION_TOKEN, token);
            if (sessionRegistry != null) {
                sessionRegistry.bindUser(accessor.getSessionId(), user.userId().toString());
            }
        } catch (JwtException | IllegalArgumentException e) {
            log.warn("Rejected STOMP CONNECT with an invalid token", e);
            throw new MessageDeliveryException("Invalid or expired token");
        }
    }

    private void authorizeSubscription(StompHeaderAccessor accessor) {
        String destination = accessor.getDestination();
        Map<String, Object> sessionAttributes = accessor.getSessionAttributes();
        if (sessionAttributes == null
                || sessionAttributes.get(SESSION_USER_ID) == null
                || sessionAttributes.get(SESSION_TOKEN) == null) {
            throw new MessageDeliveryException("Not authenticated");
        }
        String userId = String.valueOf(sessionAttributes.get(SESSION_USER_ID));
        String token = String.valueOf(sessionAttributes.get(SESSION_TOKEN));
        String sessionId = accessor.getSessionId();

        if (destination != null && destination.startsWith(TaskEvents.PROJECT_TOPIC_PREFIX)) {
            String projectId = destination.substring(TaskEvents.PROJECT_TOPIC_PREFIX.length());
            if (!UuidParser.isValid(projectId)) {
                throw new MessageDeliveryException("Invalid project id in subscription");
            }
            authorizeProject(sessionId, destination, projectId, userId, token);
            return;
        }
        if (destination != null && destination.startsWith(TaskEvents.WORKSPACE_TOPIC_PREFIX)) {
            String workspaceId = destination.substring(TaskEvents.WORKSPACE_TOPIC_PREFIX.length());
            if (!UuidParser.isValid(workspaceId)) {
                throw new MessageDeliveryException("Invalid workspace id in subscription");
            }
            authorizeWorkspace(sessionId, destination, workspaceId, userId, token);
            return;
        }
        throw new MessageDeliveryException("Subscription destination not allowed");
    }

    private void authorizeProject(String sessionId, String destination, String projectId, String userId,
            String token) {
        String cached = cachedAcl("acl:proj:" + projectId + ":user:" + userId);
        if (cached != null) {
            if (parseProjectAcl(cached)) {
                record(sessionId, destination);
                return;
            }
            throw new MessageDeliveryException("Not authorized for project " + projectId);
        }
        InternalAccessResponse response;
        try {
            response = restClient.get()
                    .uri("/internal/projects/{projectId}/access/{userId}", projectId, userId)
                    .header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + token)
                    .retrieve()
                    .body(InternalAccessResponse.class);
        } catch (RestClientException e) {
            log.warn("Project ACL fallback failed for project {} user {}: {}", projectId, userId, e.toString());
            throw new MessageDeliveryException("Authorization check failed");
        }
        if (response == null || response.getWorkspaceStatus() != WorkspaceStatus.ACTIVE
                || response.getEffectiveRole() == null) {
            throw new MessageDeliveryException("Not authorized for project " + projectId);
        }
        if (response.getWorkspaceId() != null && sessionRegistry != null) {
            sessionRegistry.recordProjectWorkspace(projectId, response.getWorkspaceId().toString());
        }
        record(sessionId, destination);
    }

    private void authorizeWorkspace(String sessionId, String destination, String workspaceId, String userId,
            String token) {
        String cached = cachedAcl("acl:ws:" + workspaceId + ":user:" + userId);
        if (cached != null) {
            if (parseWorkspaceAcl(cached)) {
                record(sessionId, destination);
                return;
            }
            throw new MessageDeliveryException("Not authorized for workspace " + workspaceId);
        }
        InternalAccessResponse response;
        try {
            response = restClient.get()
                    .uri("/internal/workspaces/{workspaceId}/access/{userId}", workspaceId, userId)
                    .header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + token)
                    .retrieve()
                    .body(InternalAccessResponse.class);
        } catch (RestClientException e) {
            log.warn("Workspace ACL fallback failed for workspace {} user {}: {}", workspaceId, userId, e.toString());
            throw new MessageDeliveryException("Authorization check failed");
        }
        if (response == null || response.getWorkspaceStatus() != WorkspaceStatus.ACTIVE
                || response.getWorkspaceRole() == null
                || !response.getWorkspaceRole().isAtLeast(WorkspaceRole.WORKSPACE_MEMBER)) {
            throw new MessageDeliveryException("Not authorized for workspace " + workspaceId);
        }
        record(sessionId, destination);
    }

    private boolean parseProjectAcl(String cached) {
        String[] parts = cached.split(":");
        if (parts.length != 2) {
            return false;
        }
        try {
            return WorkspaceStatus.valueOf(parts[0]) == WorkspaceStatus.ACTIVE
                    && ProjectRole.valueOf(parts[1]) != null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private boolean parseWorkspaceAcl(String cached) {
        String[] parts = cached.split(":");
        if (parts.length != 2) {
            return false;
        }
        try {
            return WorkspaceStatus.valueOf(parts[0]) == WorkspaceStatus.ACTIVE
                    && WorkspaceRole.valueOf(parts[1]).isAtLeast(WorkspaceRole.WORKSPACE_MEMBER);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private String cachedAcl(String key) {
        if (redisTemplate == null) {
            return null;
        }
        try {
            return redisTemplate.opsForValue().get(key);
        } catch (Exception e) {
            log.warn("Redis ACL read failed for {}: {}", key, e.toString());
            return null;
        }
    }

    private void record(String sessionId, String destination) {
        if (sessionRegistry != null) {
            sessionRegistry.recordSubscription(sessionId, destination);
        }
    }
}
