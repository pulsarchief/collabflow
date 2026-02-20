package com.collabflow.notification.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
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

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

class StompAuthInterceptorTest {

    private static final String SECRET = "test-secret-that-is-long-enough-for-hmac-256!!";

    private StompAuthInterceptor interceptor;
    private String token;
    private String userId;
    private final MessageChannel channel = mock(MessageChannel.class);

    @BeforeEach
    void setUp() {
        interceptor = new StompAuthInterceptor();
        ReflectionTestUtils.setField(interceptor, "secret", SECRET);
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

    private MockRestServiceServer bindTaskService(String projectId, String ownsBody) {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://localhost:8082");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ReflectionTestUtils.setField(interceptor, "restClient", builder.build());
        server.expect(requestTo("http://localhost:8082/projects/" + projectId + "/owns"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer " + token))
                .andRespond(withSuccess(ownsBody, org.springframework.http.MediaType.APPLICATION_JSON));
        return server;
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
    void subscribeAllowedWhenTaskServiceConfirmsOwnership() {
        String projectId = UUID.randomUUID().toString();
        MockRestServiceServer server = bindTaskService(projectId, "true");

        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        accessor.setDestination("/topic/project." + projectId);
        accessor.setSessionAttributes(sessionAttributes());

        interceptor.preSend(message(accessor), channel);
        server.verify();
    }

    @Test
    void subscribeDeniedWhenTaskServiceSaysNotOwner() {
        String projectId = UUID.randomUUID().toString();
        MockRestServiceServer server = bindTaskService(projectId, "false");

        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        accessor.setDestination("/topic/project." + projectId);
        accessor.setSessionAttributes(sessionAttributes());

        assertThrows(MessageDeliveryException.class,
                () -> interceptor.preSend(message(accessor), channel));
        server.verify();
    }
}
