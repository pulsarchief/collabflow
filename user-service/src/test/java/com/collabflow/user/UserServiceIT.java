package com.collabflow.user;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.springframework.web.client.HttpStatusCodeException;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.collabflow.common.dto.AdminWorkspaceDetailResponse;
import com.collabflow.common.dto.AuthResponse;
import com.collabflow.common.dto.InviteCreateResponse;
import com.collabflow.common.dto.WorkspaceResponse;
import com.collabflow.common.enums.PlatformRole;
import com.collabflow.common.enums.WorkspaceStatus;
import com.collabflow.user.model.User;
import com.collabflow.user.repo.PlatformAuditLogRepository;
import com.collabflow.user.repo.UserRepository;
import com.collabflow.user.repo.WorkspaceRepository;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
class UserServiceIT {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("users_db")
            .withUsername("test")
            .withPassword("test");

    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
        registry.add("jwt.secret", () -> "test-secret-for-integration-tests-32bytes!!");
    }

    @LocalServerPort
    private int port;

    private TestRestTemplate rest;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WorkspaceRepository workspaceRepository;

    @Autowired
    private PlatformAuditLogRepository auditLogRepository;

    @BeforeEach
    void setUp() {
        rest = new TestRestTemplate(new org.springframework.boot.web.client.RestTemplateBuilder()
                .requestFactory(settings -> new JdkClientHttpRequestFactory()));
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    private String uniqueEmail(String prefix) {
        return prefix + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
    }

    private <T> ResponseEntity<T> call(HttpMethod method, String path, String token, Object body, Class<T> type) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            headers.setBearerAuth(token);
        }
        HttpEntity<Object> entity = new HttpEntity<>(body, headers);
        try {
            return rest.exchange(url(path), method, entity, type);
        } catch (HttpStatusCodeException e) {
            return ResponseEntity.status(e.getStatusCode()).headers(e.getResponseHeaders()).body(null);
        }
    }

    private AuthResponse register(String name) {
        String email = uniqueEmail(name.toLowerCase());
        ResponseEntity<AuthResponse> response = call(HttpMethod.POST, "/auth/register", null,
                Map.of("email", email, "name", name, "password", "password123"), AuthResponse.class);
        assertEquals(200, response.getStatusCode().value());
        return response.getBody();
    }

    private AuthResponse login(String email) {
        ResponseEntity<AuthResponse> response = call(HttpMethod.POST, "/auth/login", null,
                Map.of("email", email, "password", "password123"), AuthResponse.class);
        assertEquals(200, response.getStatusCode().value());
        return response.getBody();
    }

    private void promote(String email, PlatformRole role) {
        User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        user.setPlatformRole(role);
        userRepository.save(user);
    }

    @Test
    void sixthFailedLoginIsRateLimitedByRealRedis() {
        AuthResponse user = register("RateLimit");
        for (int i = 0; i < 5; i++) {
            var failed = call(HttpMethod.POST, "/auth/login", null,
                    Map.of("email", user.getEmail(), "password", "wrong-password"), String.class);
            assertEquals(401, failed.getStatusCode().value());
        }

        var sixth = call(HttpMethod.POST, "/auth/login", null,
                Map.of("email", user.getEmail(), "password", "password123"), String.class);

        assertEquals(429, sixth.getStatusCode().value());
        String retryAfter = sixth.getHeaders().getFirst("Retry-After");
        assertNotNull(retryAfter);
        assertTrue(Long.parseLong(retryAfter) > 0);
    }

    @Test
    void inviteIsSingleUseAndTokenNeverListed() {
        AuthResponse owner = register("Owner");
        AuthResponse bob = register("Bob");
        AuthResponse carol = register("Carol");
        WorkspaceResponse workspace = call(HttpMethod.POST, "/workspaces", owner.getToken(),
                Map.of("name", "InviteWS"), WorkspaceResponse.class).getBody();
        InviteCreateResponse invite = call(HttpMethod.POST, "/workspaces/" + workspace.getId() + "/invites",
                owner.getToken(), Map.of("role", "WORKSPACE_MEMBER", "maxUses", 1),
                InviteCreateResponse.class).getBody();
        assertNotNull(invite.getToken());

        var accepted = call(HttpMethod.POST, "/invites/" + invite.getToken() + "/accept", bob.getToken(),
                Map.of(), Map.class);
        assertEquals(200, accepted.getStatusCode().value());

        var secondAccept = call(HttpMethod.POST, "/invites/" + invite.getToken() + "/accept", carol.getToken(),
                Map.of(), Map.class);
        assertEquals(409, secondAccept.getStatusCode().value());

        var list = call(HttpMethod.GET, "/workspaces/" + workspace.getId() + "/invites", owner.getToken(),
                null, String.class);
        assertEquals(200, list.getStatusCode().value());
        assertFalse(list.getBody().contains(invite.getToken()));
    }

    @Test
    void supportIsReadOnlyAndEmailsAreRedacted() {
        AuthResponse owner = register("WsOwner");
        WorkspaceResponse workspace = call(HttpMethod.POST, "/workspaces", owner.getToken(),
                Map.of("name", "SupportWS"), WorkspaceResponse.class).getBody();
        AuthResponse support = register("Support");
        promote(support.getEmail(), PlatformRole.PLATFORM_SUPPORT);
        AuthResponse supportLogin = login(support.getEmail());
        assertEquals(PlatformRole.PLATFORM_SUPPORT, supportLogin.getPlatformRole());

        var list = call(HttpMethod.GET, "/admin/workspaces", supportLogin.getToken(), null, String.class);
        assertEquals(200, list.getStatusCode().value());
        assertTrue(list.getBody().contains(workspace.getId().toString()));

        var detail = call(HttpMethod.GET, "/admin/workspaces/" + workspace.getId(), supportLogin.getToken(),
                null, AdminWorkspaceDetailResponse.class);
        assertEquals(200, detail.getStatusCode().value());
        assertFalse(detail.getBody().getMembers().isEmpty());
        assertTrue(detail.getBody().getMembers().stream().allMatch(m -> m.getEmail() == null));

        var patch = call(HttpMethod.PATCH, "/admin/workspaces/" + workspace.getId() + "/status",
                supportLogin.getToken(), Map.of("status", "SUSPENDED", "reason", "try"), String.class);
        assertEquals(403, patch.getStatusCode().value());
    }

    @Test
    void adminSuspendWritesAuditLog() {
        AuthResponse owner = register("AuditOwner");
        WorkspaceResponse workspace = call(HttpMethod.POST, "/workspaces", owner.getToken(),
                Map.of("name", "AuditWS"), WorkspaceResponse.class).getBody();
        AuthResponse admin = register("Admin");
        promote(admin.getEmail(), PlatformRole.PLATFORM_ADMIN);
        AuthResponse adminLogin = login(admin.getEmail());

        var suspended = call(HttpMethod.PATCH, "/admin/workspaces/" + workspace.getId() + "/status",
                adminLogin.getToken(), Map.of("status", "SUSPENDED", "reason", "integration test"), Map.class);

        assertEquals(200, suspended.getStatusCode().value());
        assertEquals(WorkspaceStatus.SUSPENDED,
                workspaceRepository.findById(workspace.getId()).orElseThrow().getStatus());
        var logs = auditLogRepository
                .findByTargetTypeAndTargetIdOrderByCreatedAtDesc("WORKSPACE", workspace.getId(), Pageable.unpaged())
                .getContent();
        assertTrue(logs.stream().anyMatch(log -> log.getAction().equals("WORKSPACE_SUSPENDED")
                && log.getReason().equals("integration test")
                && log.getActorId().equals(UUID.fromString(adminLogin.getUserId()))));
    }
}
