package com.collabflow.gateway.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ServerWebExchange;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import reactor.core.publisher.Mono;

class JwtAuthGatewayFilterFactoryTest {

    private static final String SECRET = "test-secret-that-is-long-enough-for-hmac-256!!";

    private GatewayFilter filter;
    private final AtomicBoolean chainReached = new AtomicBoolean();

    @BeforeEach
    void setUp() {
        JwtAuthGatewayFilterFactory factory = new JwtAuthGatewayFilterFactory();
        ReflectionTestUtils.setField(factory, "secret", SECRET);
        factory.init();
        filter = factory.apply(new JwtAuthGatewayFilterFactory.Config());
        chainReached.set(false);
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

    private MockServerWebExchange exchangeFor(String path, String authHeader) {
        MockServerHttpRequest.BaseBuilder<?> builder = MockServerHttpRequest.get(path);
        if (authHeader != null) {
            builder.header("Authorization", authHeader);
        }
        return MockServerWebExchange.from(builder);
    }

    private ServerWebExchange run(MockServerWebExchange exchange) {
        GatewayFilterChain chain = ex -> {
            chainReached.set(true);
            return Mono.empty();
        };
        filter.filter(exchange, chain).block();
        return exchange;
    }

    @Test
    void validTokenReachesDownstream() {
        MockServerWebExchange exchange = exchangeFor("/projects", "Bearer " + tokenFor(UUID.randomUUID().toString()));

        run(exchange);

        assertNull(exchange.getResponse().getStatusCode());
        assertEquals(true, chainReached.get());
    }

    @Test
    void missingTokenIsUnauthorized() {
        MockServerWebExchange exchange = exchangeFor("/tasks", null);

        run(exchange);

        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
        assertEquals(false, chainReached.get());
        assertEquals(MediaType.APPLICATION_JSON,
                exchange.getResponse().getHeaders().getContentType());
        String body = exchange.getResponse().getBodyAsString().block();
        assertTrue(body.contains("\"status\":401"));
        assertTrue(body.contains("Invalid or expired token"));
    }

    @Test
    void garbageTokenIsUnauthorized() {
        MockServerWebExchange exchange = exchangeFor("/tasks", "Bearer not-a-token");

        run(exchange);

        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
    }

    @Test
    void authPathsBypassTokenCheck() {
        MockServerWebExchange exchange = exchangeFor("/auth/login", null);

        run(exchange);

        assertNull(exchange.getResponse().getStatusCode());
        assertEquals(true, chainReached.get());
    }

    @Test
    void nonUuidSubjectIsUnauthorized() {
        MockServerWebExchange exchange = exchangeFor("/projects", "Bearer " + tokenFor("not-a-uuid"));

        run(exchange);

        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
        assertEquals(false, chainReached.get());
    }
}
