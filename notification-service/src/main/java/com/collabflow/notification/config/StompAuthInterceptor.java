// notification-service/src/main/java/com/collabflow/notification/config/StompAuthInterceptor.java
package com.collabflow.notification.config;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.crypto.SecretKey;

import org.springframework.beans.factory.annotation.Value;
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

import com.collabflow.common.security.JwtSecretValidator;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;

/**
 * Authenticates STOMP CONNECT frames with the same JWT user-service issues, and
 * authorizes every SUBSCRIBE against the caller's project ownership. Without this,
 * any anonymous client could subscribe to /topic/project.{anyId} and receive
 * another user's task events.
 */
@Component
@Slf4j
public class StompAuthInterceptor implements ChannelInterceptor {

    private static final String AUTH_HEADER = "Authorization";
    private static final String SESSION_USER_ID = "userId";
    private static final String SESSION_TOKEN = "token";
    private static final String TOPIC_PREFIX = "/topic/project.";

    @Value("${jwt.secret}")
    private String secret;

    @Value("${app.task-service.url:http://localhost:8082}")
    private String taskServiceUrl;

    private SecretKey signingKey;
    private RestClient restClient;

    @PostConstruct
    void init() {
        JwtSecretValidator.validate(secret);
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.restClient = RestClient.builder().baseUrl(taskServiceUrl).build();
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
        }
        return message;
    }

    private void authenticate(StompHeaderAccessor accessor) {
        List<String> authHeaders = accessor.getNativeHeader(AUTH_HEADER);
        String authHeader = (authHeaders == null || authHeaders.isEmpty()) ? null : authHeaders.get(0);

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            throw new MessageDeliveryException("Missing or invalid Authorization header");
        }

        String token = authHeader.substring(7);
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(signingKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            String subject = claims.getSubject();
            if (!isUuid(subject)) {
                throw new MessageDeliveryException("Invalid token subject");
            }

            Map<String, Object> sessionAttributes = accessor.getSessionAttributes();
            if (sessionAttributes == null) {
                throw new MessageDeliveryException("No STOMP session attributes");
            }
            sessionAttributes.put(SESSION_USER_ID, subject);
            sessionAttributes.put(SESSION_TOKEN, token);
        } catch (JwtException | IllegalArgumentException e) {
            log.warn("Rejected STOMP CONNECT with an invalid token", e);
            throw new MessageDeliveryException("Invalid or expired token");
        }
    }

    private void authorizeSubscription(StompHeaderAccessor accessor) {
        String destination = accessor.getDestination();
        if (destination == null || !destination.startsWith(TOPIC_PREFIX)) {
            throw new MessageDeliveryException("Subscription destination not allowed");
        }

        String projectId = destination.substring(TOPIC_PREFIX.length());
        if (!isUuid(projectId)) {
            throw new MessageDeliveryException("Invalid project id in subscription");
        }

        Map<String, Object> sessionAttributes = accessor.getSessionAttributes();
        if (sessionAttributes == null
                || sessionAttributes.get(SESSION_USER_ID) == null
                || sessionAttributes.get(SESSION_TOKEN) == null) {
            throw new MessageDeliveryException("Not authenticated");
        }

        Boolean owns;
        try {
            owns = restClient.get()
                    .uri("/projects/{id}/owns", projectId)
                    .header(AUTH_HEADER, "Bearer " + sessionAttributes.get(SESSION_TOKEN))
                    .retrieve()
                    .body(Boolean.class);
        } catch (RestClientException e) {
            log.warn("Ownership check failed for project {}", projectId, e);
            throw new MessageDeliveryException("Ownership check failed");
        }

        if (!Boolean.TRUE.equals(owns)) {
            throw new MessageDeliveryException("Not authorized for project " + projectId);
        }
    }

    private static boolean isUuid(String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        try {
            UUID.fromString(value);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
