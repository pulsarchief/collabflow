package com.collabflow.gateway.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ServerWebExchange;

import com.collabflow.common.enums.PlatformRole;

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

    private final AtomicReference<ServerWebExchange> chainedExchange = new AtomicReference<>();

    private String tokenFor(String subject) {
        return tokenFor(subject, PlatformRole.USER);
    }

    private String tokenFor(String subject, PlatformRole role) {
        SecretKey key = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
        return Jwts.builder()
                .subject(subject)
                .claim("platformRole", role.name())
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(key)
                .compact();
    }

    private MockServerWebExchange exchangeFor(String path, String authHeader) {
        return exchangeFor(HttpMethod.GET, path, authHeader);
    }

    private MockServerWebExchange exchangeFor(HttpMethod method, String path, String authHeader) {
        MockServerHttpRequest.BaseBuilder<?> builder = MockServerHttpRequest.method(method, path);
        if (authHeader != null) {
            builder.header("Authorization", authHeader);
        }
        return MockServerWebExchange.from(builder);
    }

    private ServerWebExchange run(MockServerWebExchange exchange) {
        chainedExchange.set(null);
        GatewayFilterChain chain = ex -> {
            chainReached.set(true);
            chainedExchange.set(ex);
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
        MockServerWebExchange exchange = exchangeFor(HttpMethod.POST, "/auth/login", null);

        run(exchange);

        assertNull(exchange.getResponse().getStatusCode());
        assertEquals(true, chainReached.get());
    }

    @Test
    void nonPostAuthPathIsNotBypassed() {
        MockServerWebExchange exchange = exchangeFor(HttpMethod.GET, "/auth/login", null);

        run(exchange);

        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
        assertEquals(false, chainReached.get());
    }

    @Test
    void userIsForbiddenFromAdminPaths() {
        MockServerWebExchange exchange = exchangeFor("/admin/workspaces",
                "Bearer " + tokenFor(UUID.randomUUID().toString(), PlatformRole.USER));

        run(exchange);

        assertEquals(HttpStatus.FORBIDDEN, exchange.getResponse().getStatusCode());
        assertEquals(false, chainReached.get());
    }

    @Test
    void supportCanReadAdminButNotMutate() {
        String token = "Bearer " + tokenFor(UUID.randomUUID().toString(), PlatformRole.PLATFORM_SUPPORT);

        MockServerWebExchange readExchange = exchangeFor(HttpMethod.GET, "/admin/workspaces", token);
        run(readExchange);
        assertEquals(true, chainReached.get());

        chainReached.set(false);
        MockServerWebExchange writeExchange = exchangeFor(HttpMethod.PATCH, "/admin/workspaces/x/status", token);
        run(writeExchange);
        assertEquals(HttpStatus.FORBIDDEN, writeExchange.getResponse().getStatusCode());
        assertEquals(false, chainReached.get());
    }

    @Test
    void supportCannotMutateCustomerWorkspacesButAdminCan() {
        String supportToken = "Bearer "
                + tokenFor(UUID.randomUUID().toString(), PlatformRole.PLATFORM_SUPPORT);
        MockServerWebExchange supportExchange = exchangeFor(HttpMethod.POST, "/workspaces", supportToken);
        run(supportExchange);
        assertEquals(HttpStatus.FORBIDDEN, supportExchange.getResponse().getStatusCode());

        chainReached.set(false);
        String adminToken = "Bearer " + tokenFor(UUID.randomUUID().toString(), PlatformRole.PLATFORM_ADMIN);
        MockServerWebExchange adminExchange = exchangeFor(HttpMethod.POST, "/workspaces", adminToken);
        run(adminExchange);
        assertEquals(true, chainReached.get());
    }

    @Test
    void apiPrefixedAuthPathsBypassTokenCheck() {
        MockServerWebExchange exchange = exchangeFor(HttpMethod.POST, "/api/auth/login", null);

        run(exchange);

        assertNull(exchange.getResponse().getStatusCode());
        assertEquals(true, chainReached.get());
    }

    @Test
    void userIsForbiddenFromApiPrefixedAdminPaths() {
        MockServerWebExchange exchange = exchangeFor("/api/admin/workspaces",
                "Bearer " + tokenFor(UUID.randomUUID().toString(), PlatformRole.USER));

        run(exchange);

        assertEquals(HttpStatus.FORBIDDEN, exchange.getResponse().getStatusCode());
        assertEquals(false, chainReached.get());
    }

    @Test
    void supportCannotMutateApiPrefixedCustomerWorkspaces() {
        String token = "Bearer " + tokenFor(UUID.randomUUID().toString(), PlatformRole.PLATFORM_SUPPORT);
        MockServerWebExchange exchange = exchangeFor(HttpMethod.POST, "/api/workspaces", token);

        run(exchange);

        assertEquals(HttpStatus.FORBIDDEN, exchange.getResponse().getStatusCode());
        assertEquals(false, chainReached.get());
    }

    @Test
    void spoofableIdentityHeadersAreStripped() {
        MockServerHttpRequest.BaseBuilder<?> builder = MockServerHttpRequest.get("/projects")
                .header("Authorization", "Bearer " + tokenFor(UUID.randomUUID().toString()))
                .header("X-User-Id", "spoofed-user")
                .header("X-Platform-Role", "PLATFORM_ADMIN");
        MockServerWebExchange exchange = MockServerWebExchange.from(builder);

        run(exchange);

        assertEquals(true, chainReached.get());
        assertNull(chainedExchange.get().getRequest().getHeaders().getFirst("X-User-Id"));
        assertNull(chainedExchange.get().getRequest().getHeaders().getFirst("X-Platform-Role"));
    }

    @Test
    void nonUuidSubjectIsUnauthorized() {
        MockServerWebExchange exchange = exchangeFor("/projects", "Bearer " + tokenFor("not-a-uuid"));

        run(exchange);

        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
        assertEquals(false, chainReached.get());
    }
}
