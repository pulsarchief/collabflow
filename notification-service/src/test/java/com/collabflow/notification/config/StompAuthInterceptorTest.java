package com.collabflow.notification.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpMethod;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.MessageHeaders;
import org.springframework.messaging.support.GenericMessage;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.collabflow.notification.service.SessionRegistry;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

class StompAuthInterceptorTest {

    private static final String SECRET = "test-secret-that-is-long-enough-for-hmac-256!!";

    private StompAuthInterceptor interceptor;
    private String token;
    private String userId;
    private final MessageChannel channel = mock(MessageChannel.class);
    private final SessionRegistry sessionRegistry = mock(SessionRegistry.class);
    private final StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> valueOperations = mock(ValueOperations.class);

    @BeforeEach
    void setUp() {
        interceptor = new StompAuthInterceptor();
        ReflectionTestUtils.setField(interceptor, "secret", SECRET);
        ReflectionTestUtils.setField(interceptor, "sessionRegistry", sessionRegistry);
        ReflectionTestUtils.setField(interceptor, "redisTemplate", redisTemplate);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        interceptor.init();

        userId = UUID.randomUUID().toString();
        token = tokenFor(userId);
    }

    private String tokenFor(String subject) {
        SecretKey key = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
        return Jwts.builder()
                .subject(subject)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(key)
                .compact();
    }

    private MessageHeaders headers(StompHeaderAccessor accessor) {
        return accessor.getMessageHeaders();
    }

    private Message<byte[]> message(StompHeaderAccessor accessor) {
        return new GenericMessage<>(new byte[0], headers(accessor));
    }

    private Map<String, Object> sessionAttributes() {
        Map<String, Object> attributes = new HashMap<>();
        attributes.put("userId", userId);
        attributes.put("token", token);
        return attributes;
    }

    private MockRestServiceServer bindTaskService(String projectId, String accessBody) {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://localhost:8082");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ReflectionTestUtils.setField(interceptor, "restClient", builder.build());
        server.expect(requestTo("http://localhost:8082/internal/projects/" + projectId + "/access/" + userId))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer " + token))
                .andRespond(withSuccess(accessBody, org.springframework.http.MediaType.APPLICATION_JSON));
        return server;
    }

    private String accessJson(String projectId, String effectiveRole) {
        String workspaceId = UUID.randomUUID().toString();
        return "{\"projectId\":\"" + projectId + "\",\"workspaceId\":\"" + workspaceId + "\","
                + "\"userId\":\"" + userId + "\",\"workspaceStatus\":\"ACTIVE\","
                + "\"workspaceRole\":\"WORKSPACE_MEMBER\",\"effectiveRole\":" + effectiveRole + "}";
    }

    @Test
    void connectWithValidTokenStoresSession() {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.CONNECT);
        Map<String, Object> session = new HashMap<>();
        accessor.setSessionAttributes(session);
        accessor.setNativeHeader("Authorization", "Bearer " + token);

        interceptor.preSend(message(accessor), channel);

        assertEquals(userId, session.get("userId"));
        assertEquals(token, session.get("token"));
        verify(sessionRegistry).bindUser(any(), org.mockito.ArgumentMatchers.eq(userId));
    }

    @Test
    void connectWithoutHeaderIsRejected() {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.CONNECT);
        accessor.setSessionAttributes(new HashMap<>());

        assertThrows(MessageDeliveryException.class,
                () -> interceptor.preSend(message(accessor), channel));
    }

    @Test
    void connectWithGarbageTokenIsRejected() {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.CONNECT);
        accessor.setSessionAttributes(new HashMap<>());
        accessor.setNativeHeader("Authorization", "Bearer garbage");

        assertThrows(MessageDeliveryException.class,
                () -> interceptor.preSend(message(accessor), channel));
    }

    @Test
    void subscribeToForeignDestinationIsRejected() {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        accessor.setDestination("/queue/project." + UUID.randomUUID());
        accessor.setSessionAttributes(sessionAttributes());

        assertThrows(MessageDeliveryException.class,
                () -> interceptor.preSend(message(accessor), channel));
    }

    @Test
    void subscribeWithMalformedProjectIdIsRejected() {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        accessor.setDestination("/topic/project.not-a-uuid");
        accessor.setSessionAttributes(sessionAttributes());

        assertThrows(MessageDeliveryException.class,
                () -> interceptor.preSend(message(accessor), channel));
    }

    @Test
    void subscribeAllowedWhenTaskServiceConfirmsAccess() {
        String projectId = UUID.randomUUID().toString();
        MockRestServiceServer server = bindTaskService(projectId, accessJson(projectId, "\"PROJECT_OWNER\""));

        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        accessor.setDestination("/topic/project." + projectId);
        accessor.setSessionAttributes(sessionAttributes());

        interceptor.preSend(message(accessor), channel);
        server.verify();
    }

    @Test
    void subscribeAllowedFromRedisAclCacheWithoutHttpCall() {
        String projectId = UUID.randomUUID().toString();
        when(valueOperations.get("acl:proj:" + projectId + ":user:" + userId))
                .thenReturn("ACTIVE:PROJECT_VIEWER");

        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        accessor.setDestination("/topic/project." + projectId);
        accessor.setSessionAttributes(sessionAttributes());

        interceptor.preSend(message(accessor), channel);

        verify(sessionRegistry).recordSubscription(any(), org.mockito.ArgumentMatchers.eq("/topic/project." + projectId));
    }

    @Test
    void workspaceSubscribeDeniedForGuestFromCache() {
        String workspaceId = UUID.randomUUID().toString();
        when(valueOperations.get("acl:ws:" + workspaceId + ":user:" + userId))
                .thenReturn("ACTIVE:WORKSPACE_GUEST");

        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        accessor.setDestination("/topic/workspace." + workspaceId);
        accessor.setSessionAttributes(sessionAttributes());

        assertThrows(MessageDeliveryException.class,
                () -> interceptor.preSend(message(accessor), channel));
    }

    @Test
    void subscribeDeniedWhenTaskServiceDeniesAccess() {
        String projectId = UUID.randomUUID().toString();
        MockRestServiceServer server = bindTaskService(projectId, accessJson(projectId, "null"));

        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        accessor.setDestination("/topic/project." + projectId);
        accessor.setSessionAttributes(sessionAttributes());

        assertThrows(MessageDeliveryException.class,
                () -> interceptor.preSend(message(accessor), channel));
        server.verify();
    }
}
