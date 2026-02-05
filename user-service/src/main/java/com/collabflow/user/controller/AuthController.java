package com.collabflow.user.controller;

import java.time.Duration;
import java.util.Locale;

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
import com.collabflow.common.exception.ConflictException;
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

    private final UserRepository repo;
    private final PasswordEncoder encoder;
    private final JwtUtil jwtUtil;
    private final RateLimiter rateLimiter;

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest req,
            HttpServletRequest request) {
        String email = normalize(req.getEmail());
        String key = rateLimitKey(request, email);
        rateLimiter.ensureAllowed(key, REGISTER_MAX_FAILURES, REGISTER_WINDOW);

        if (repo.findByEmailIgnoreCase(email).isPresent()) {
            rateLimiter.recordFailure(key);
            // Generic message: don't confirm whether the address is registered.
            throw new ConflictException("Registration could not be completed.");
        }

        User user = new User();
        user.setEmail(email);
        user.setName(req.getName().trim());
        user.setPasswordHash(encoder.encode(req.getPassword()));

        try {
            repo.save(user);
        } catch (DataIntegrityViolationException e) {
            // Two concurrent registrations can both pass the check above; the unique
            // constraint is the real guard. Map the race to a clean 409, not a 500.
            rateLimiter.recordFailure(key);
            throw new ConflictException("Registration could not be completed.");
        }

        return ResponseEntity.ok(authResponse(user));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest req,
            HttpServletRequest request) {
        String email = normalize(req.getEmail());
        String key = rateLimitKey(request, email);
        rateLimiter.ensureAllowed(key, LOGIN_MAX_FAILURES, LOGIN_WINDOW);

        User user = repo.findByEmailIgnoreCase(email).orElse(null);
        if (user == null || !encoder.matches(req.getPassword(), user.getPasswordHash())) {
            rateLimiter.recordFailure(key);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials.");
        }

        return ResponseEntity.ok(authResponse(user));
    }

    private AuthResponse authResponse(User user) {
        AuthResponse res = new AuthResponse();
        res.setEmail(user.getEmail());
        res.setName(user.getName());
        res.setUserId(user.getId().toString());
        res.setToken(jwtUtil.generateToken(user.getId().toString(), user.getEmail()));
        return res;
    }

    private String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private String rateLimitKey(HttpServletRequest request, String email) {
        String forwarded = request.getHeader("X-Forwarded-For");
        String ip = (forwarded != null && !forwarded.isBlank())
                ? forwarded.split(",")[0].trim()
                : request.getRemoteAddr();
        return ip + ":" + email;
    }
}
