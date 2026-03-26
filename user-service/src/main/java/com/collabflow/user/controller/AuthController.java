package com.collabflow.user.controller;

import java.time.Duration;
import java.util.List;
import java.util.Locale;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/auth")
public class AuthController {

    private static final int LOGIN_MAX_FAILURES = 5;
    private static final Duration LOGIN_WINDOW = Duration.ofMinutes(15);
    private static final int REGISTER_MAX_FAILURES = 3;
    private static final Duration REGISTER_WINDOW = Duration.ofHours(1);
    private static final String DUMMY_PASSWORD_HASH =
            "$2a$10$HwNFtdw6OLA9obnxWAKqnex98N5h5yIRZuDjBNDk/ze1KhmlG3gIy";

    private final UserRepository userRepository;
    private final PasswordEncoder encoder;
    private final JwtUtil jwtUtil;
    private final RateLimiter rateLimiter;

    @Value("${app.trusted-proxies:127.0.0.1}")
    private List<String> trustedProxies = List.of("127.0.0.1");

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest req,
            HttpServletRequest request) {
        String email = normalize(req.getEmail());
        String key = rateLimitKey(request, email, "register");
        rateLimiter.ensureAllowed(key, REGISTER_MAX_FAILURES, REGISTER_WINDOW);

        if (userRepository.findByEmailIgnoreCase(email).isPresent()) {
            rateLimiter.recordFailure(key);
            // Generic message: don't confirm whether the address is registered.
            throw new ConflictException("Registration could not be completed.");
        }

        User user = new User();
        user.setEmail(email);
        user.setName(req.getName().trim());
        user.setPasswordHash(encoder.encode(req.getPassword()));
        user.setPlatformRole(PlatformRole.USER);
        user.setLocked(false);

        try {
            userRepository.save(user);
        } catch (DataIntegrityViolationException e) {
            // The unique constraint is the real guard against concurrent registrations.
            rateLimiter.recordFailure(key);
            throw new ConflictException("Registration could not be completed.");
        }

        return ResponseEntity.ok(authResponse(user));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest req,
            HttpServletRequest request) {
        String email = normalize(req.getEmail());
        String key = rateLimitKey(request, email, "login");
        rateLimiter.ensureAllowed(key, LOGIN_MAX_FAILURES, LOGIN_WINDOW);

        User user = userRepository.findByEmailIgnoreCase(email).orElse(null);
        String passwordHash = user != null ? user.getPasswordHash() : DUMMY_PASSWORD_HASH;
        boolean passwordMatches = encoder.matches(req.getPassword(), passwordHash);
        if (user == null || !passwordMatches) {
            rateLimiter.recordFailure(key);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials.");
        }
        if (user.isLocked()) {
            throw new ForbiddenException("Account is locked");
        }

        return ResponseEntity.ok(authResponse(user));
    }

    private AuthResponse authResponse(User user) {
        PlatformRole role = user.getPlatformRole() == null ? PlatformRole.USER : user.getPlatformRole();
        AuthResponse res = new AuthResponse();
        res.setEmail(user.getEmail());
        res.setName(user.getName());
        res.setUserId(user.getId().toString());
        res.setPlatformRole(role);
        res.setToken(jwtUtil.generateToken(user.getId().toString(), user.getEmail(), role));
        return res;
    }

    private String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private String rateLimitKey(HttpServletRequest request, String email, String operation) {
        String remoteAddr = request.getRemoteAddr();
        String ip = remoteAddr;
        if (trustedProxies.contains(remoteAddr)) {
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                ip = forwarded.split(",")[0].trim();
            }
        }
        return operation + ":" + ip + ":" + email;
    }
}
