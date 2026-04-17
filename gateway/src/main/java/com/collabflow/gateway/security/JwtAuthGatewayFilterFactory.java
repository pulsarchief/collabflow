package com.collabflow.gateway.security;

import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.factory.AbstractGatewayFilterFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import com.collabflow.common.dto.ErrorResponse;
import com.collabflow.common.enums.PlatformRole;
import com.collabflow.common.security.AuthenticatedUser;
import com.collabflow.common.security.JwtVerifier;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.annotation.PostConstruct;
import reactor.core.publisher.Mono;

@Component
public class JwtAuthGatewayFilterFactory extends AbstractGatewayFilterFactory<JwtAuthGatewayFilterFactory.Config> {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthGatewayFilterFactory.class);
    private static final String BEARER_PREFIX = "Bearer ";

    @Value("${jwt.secret}")
    private String secret;

    private JwtVerifier verifier;

    private final ObjectMapper objectMapper = new ObjectMapper();

    public JwtAuthGatewayFilterFactory() {
        super(Config.class);
    }

    public static class Config {
    }

    @PostConstruct
    void init() {
        this.verifier = JwtVerifier.create(secret);
    }

    @Override
    public GatewayFilter apply(Config config) {
        return (exchange, chain) -> {
            String path = exchange.getRequest().getPath().value();
            // StripPrefix may not have run yet when this filter executes, so
            // evaluate the guards against the backend-facing path.
            String effectivePath = normalizedPath(path);
            HttpMethod method = exchange.getRequest().getMethod();

            if (isPublicAuthEndpoint(method, effectivePath)) {
                return chain.filter(exchange);
            }

            String authHeader = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
            if (authHeader == null || !authHeader.startsWith(BEARER_PREFIX)) {
                return writeError(exchange, HttpStatus.UNAUTHORIZED, "401 UNAUTHORIZED", "Invalid or expired token");
            }

            String token = authHeader.substring(BEARER_PREFIX.length());
            AuthenticatedUser user;
            try {
                user = verifier.verify(token);
            } catch (Exception e) {
                log.warn("Rejected request with an invalid JWT on {}", path, e);
                return writeError(exchange, HttpStatus.UNAUTHORIZED, "401 UNAUTHORIZED", "Invalid or expired token");
            }

            PlatformRole role = user.platformRole() == null ? PlatformRole.USER : user.platformRole();
            if (isForbidden(method, effectivePath, role)) {
                return writeError(exchange, HttpStatus.FORBIDDEN, "403 FORBIDDEN", "Forbidden");
            }

            var mutatedRequest = exchange.getRequest().mutate()
                    .headers(headers -> {
                        headers.remove("X-User-Id");
                        headers.remove("X-Platform-Role");
                    })
                    .build();
            ServerWebExchange mutatedExchange = exchange.mutate().request(mutatedRequest).build();
            return chain.filter(mutatedExchange);
        };
    }

    private static String normalizedPath(String path) {
        if (path.equals("/api")) {
            return "/";
        }
        return path.startsWith("/api/") ? path.substring(4) : path;
    }

    private boolean isPublicAuthEndpoint(HttpMethod method, String path) {
        return method == HttpMethod.POST && (path.equals("/auth/register") || path.equals("/auth/login"));
    }

    private boolean isForbidden(HttpMethod method, String path, PlatformRole role) {
        boolean readOnly = method == HttpMethod.GET || method == HttpMethod.HEAD;
        if (path.equals("/admin") || path.startsWith("/admin/")) {
            if (role == PlatformRole.USER) {
                return true;
            }
            return role == PlatformRole.PLATFORM_SUPPORT && !readOnly;
        }
        if (path.equals("/workspaces") || path.startsWith("/workspaces/")
                || path.equals("/invites") || path.startsWith("/invites/")) {
            return role == PlatformRole.PLATFORM_SUPPORT && !readOnly;
        }
        return false;
    }

    private Mono<Void> writeError(ServerWebExchange exchange, HttpStatus status, String error, String message) {
        exchange.getResponse().setStatusCode(status);
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);

        ErrorResponse body = ErrorResponse.builder()
                .timestamp(Instant.now().toString())
                .status(status.value())
                .error(error)
                .message(message)
                .path(exchange.getRequest().getPath().value())
                .build();
        try {
            byte[] bytes = objectMapper.writeValueAsBytes(body);
            return exchange.getResponse().writeWith(
                    Mono.just(exchange.getResponse().bufferFactory().wrap(bytes)));
        } catch (JsonProcessingException e) {
            return exchange.getResponse().setComplete();
        }
    }
}
