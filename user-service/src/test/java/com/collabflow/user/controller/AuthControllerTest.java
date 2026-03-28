package com.collabflow.user.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import com.collabflow.common.dto.AuthResponse;
import com.collabflow.common.dto.LoginRequest;
import com.collabflow.common.dto.RegisterRequest;
import com.collabflow.common.enums.PlatformRole;
import com.collabflow.common.exception.ConflictException;
import com.collabflow.common.exception.ForbiddenException;
import com.collabflow.user.model.User;
import com.collabflow.user.repo.UserRepository;
import com.collabflow.user.security.JwtUtil;
import com.collabflow.user.security.RateLimiter;

class AuthControllerTest {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final JwtUtil jwtUtil = mock(JwtUtil.class);
    private final RateLimiter rateLimiter = mock(RateLimiter.class);

    private final AuthController controller = new AuthController(
            userRepository, encoder, jwtUtil, rateLimiter);
    private final HttpServletRequest request = mock(HttpServletRequest.class);

    @BeforeEach
    void stubRemoteAddr() {
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
    }

    @Test
    void registerNormalisesEmailAndReturnsToken() {
        RegisterRequest req = new RegisterRequest();
        req.setName("  Alice  ");
        req.setEmail("Alice@Example.COM");
        req.setPassword("password123");

        when(userRepository.findByEmailIgnoreCase("alice@example.com")).thenReturn(Optional.empty());
        when(encoder.encode("password123")).thenReturn("hash");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            saved.setId(UUID.randomUUID());
            return saved;
        });
        when(jwtUtil.generateToken(any(), eq("alice@example.com"), any())).thenReturn("token-1");

        AuthResponse body = controller.register(req, request).getBody();

        assertEquals("alice@example.com", body.getEmail());
        assertEquals("token-1", body.getToken());
        assertEquals("Alice", body.getName());
    }

    @Test
    void registerRejectsDuplicateEmailWithoutSaving() {
        RegisterRequest req = new RegisterRequest();
        req.setName("Alice");
        req.setEmail("alice@example.com");
        req.setPassword("password123");

        when(userRepository.findByEmailIgnoreCase("alice@example.com"))
                .thenReturn(Optional.of(new User()));

        assertThrows(ConflictException.class, () -> controller.register(req, request));
        verify(userRepository, never()).save(any());
    }

    @Test
    void forwardedForIsUsedWhenRemoteIsTrustedProxy() {
        RegisterRequest req = new RegisterRequest();
        req.setName("Alice");
        req.setEmail("alice@example.com");
        req.setPassword("password123");

        when(request.getHeader("X-Forwarded-For")).thenReturn("9.9.9.9, 10.0.0.1");
        when(userRepository.findByEmailIgnoreCase("alice@example.com"))
                .thenReturn(Optional.of(new User()));

        assertThrows(ConflictException.class, () -> controller.register(req, request));
        verify(rateLimiter).recordFailure("register:9.9.9.9:alice@example.com");
    }

    @Test
    void forwardedForIsIgnoredWhenRemoteIsNotTrusted() {
        RegisterRequest req = new RegisterRequest();
        req.setName("Alice");
        req.setEmail("alice@example.com");
        req.setPassword("password123");

        when(request.getRemoteAddr()).thenReturn("10.0.0.5");
        when(request.getHeader("X-Forwarded-For")).thenReturn("9.9.9.9");
        when(userRepository.findByEmailIgnoreCase("alice@example.com"))
                .thenReturn(Optional.of(new User()));

        assertThrows(ConflictException.class, () -> controller.register(req, request));
        verify(rateLimiter).recordFailure("register:10.0.0.5:alice@example.com");
    }

    @Test
    void loginReturnsTokenForValidPassword() {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setEmail("alice@example.com");
        user.setName("Alice");
        user.setPasswordHash("hash");

        LoginRequest req = new LoginRequest();
        req.setEmail("alice@example.com");
        req.setPassword("password123");

        when(userRepository.findByEmailIgnoreCase("alice@example.com")).thenReturn(Optional.of(user));
        when(encoder.matches("password123", "hash")).thenReturn(true);
        when(jwtUtil.generateToken(user.getId().toString(), "alice@example.com", PlatformRole.USER))
                .thenReturn("token-2");

        AuthResponse body = controller.login(req, request).getBody();

        assertEquals("token-2", body.getToken());
        assertEquals(user.getId().toString(), body.getUserId());
    }

    @Test
    void loginRejectsLockedAccountAfterPasswordMatch() {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setEmail("alice@example.com");
        user.setPasswordHash("hash");
        user.setLocked(true);

        LoginRequest req = new LoginRequest();
        req.setEmail("alice@example.com");
        req.setPassword("password123");

        when(userRepository.findByEmailIgnoreCase("alice@example.com")).thenReturn(Optional.of(user));
        when(encoder.matches("password123", "hash")).thenReturn(true);

        assertThrows(ForbiddenException.class, () -> controller.login(req, request));
        verify(jwtUtil, never()).generateToken(any(), any(), any());
        verify(rateLimiter, never()).recordFailure(any());
    }

    @Test
    void loginStillRejectsUnknownEmailWhenDummyHashMatches() {
        LoginRequest req = new LoginRequest();
        req.setEmail("ghost@example.com");
        req.setPassword("password123");

        when(userRepository.findByEmailIgnoreCase("ghost@example.com")).thenReturn(Optional.empty());
        when(encoder.matches(eq("password123"), startsWith("$2a$10$"))).thenReturn(true);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> controller.login(req, request));
        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatusCode());
        verify(jwtUtil, never()).generateToken(any(), any(), any());
    }

    @Test
    void loginRejectsWrongPassword() {
        User user = new User();
        user.setPasswordHash("hash");

        LoginRequest req = new LoginRequest();
        req.setEmail("alice@example.com");
        req.setPassword("wrong-password");

        when(userRepository.findByEmailIgnoreCase("alice@example.com")).thenReturn(Optional.of(user));
        when(encoder.matches("wrong-password", "hash")).thenReturn(false);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> controller.login(req, request));
        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatusCode());
        verify(jwtUtil, never()).generateToken(any(), any(), any());
    }

    @Test
    void loginRejectsUnknownEmail() {
        LoginRequest req = new LoginRequest();
        req.setEmail("ghost@example.com");
        req.setPassword("password123");

        when(userRepository.findByEmailIgnoreCase("ghost@example.com")).thenReturn(Optional.empty());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> controller.login(req, request));
        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatusCode());
    }
}
