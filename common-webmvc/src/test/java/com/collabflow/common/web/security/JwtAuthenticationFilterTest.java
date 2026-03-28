package com.collabflow.common.web.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import com.collabflow.common.enums.PlatformRole;
import com.collabflow.common.security.JwtVerifier;

import jakarta.servlet.FilterChain;

class JwtAuthenticationFilterTest {

    private static final String SECRET = "test-secret-that-is-long-enough-for-hmac-256!!";

    private JwtAuthenticationFilter filter;
    private final AtomicBoolean chainReached = new AtomicBoolean();
    private final FilterChain chain = (request, response) -> chainReached.set(true);

    @BeforeEach
    void setUp() {
        filter = new JwtAuthenticationFilter();
        ReflectionTestUtils.setField(filter, "secret", SECRET);
        filter.init();
        chainReached.set(false);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void validTokenSetsAuthenticationAndContinuesChain() throws Exception {
        UUID userId = UUID.randomUUID();
        String token = JwtVerifier.create(SECRET).issue(userId, "alice@example.com", Duration.ofHours(1),
                PlatformRole.PLATFORM_ADMIN);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/tasks");
        request.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, chain);

        assertTrue(chainReached.get());
        assertEquals(userId, AuthContext.currentUserId());
        assertEquals("alice@example.com", AuthContext.currentEmail());
        assertEquals(PlatformRole.PLATFORM_ADMIN, AuthContext.currentPlatformRole());
        assertEquals(token, AuthContext.currentToken());
    }

    @Test
    void invalidTokenGetsJsonUnauthorizedBody() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/tasks");
        request.addHeader("Authorization", "Bearer garbage");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, chain);

        assertEquals(false, chainReached.get());
        assertEquals(401, response.getStatus());
        assertTrue(response.getContentType().contains("application/json"));
        assertTrue(response.getContentAsString().contains("\"status\":401"));
        assertTrue(response.getContentAsString().contains("Invalid or expired token"));
    }

    @Test
    void missingHeaderPassesThroughWithoutAuthentication() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/tasks");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, chain);

        assertTrue(chainReached.get());
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }
}
