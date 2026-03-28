package com.collabflow.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.HttpStatusCodeException;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.collabflow.common.dto.EventsResponse;
import com.collabflow.common.dto.ProjectResponse;
import com.collabflow.common.dto.TaskResponse;
import com.collabflow.common.enums.PlatformRole;
import com.collabflow.common.enums.WorkspaceRole;
import com.collabflow.common.enums.WorkspaceStatus;
import com.collabflow.common.messaging.TaskEvents;
import com.collabflow.common.security.JwtVerifier;
import com.collabflow.task.model.WorkspaceMemberProjection;
import com.collabflow.task.model.WorkspaceMemberProjectionId;
import com.collabflow.task.repo.OutboxEventRepository;
import com.collabflow.task.repo.WorkspaceMemberProjectionRepository;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
class TaskServiceIT {

    private static final String SECRET = "test-secret-for-integration-tests-32bytes!!";

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("tasks_db")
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
        registry.add("jwt.secret", () -> SECRET);
    }

    @LocalServerPort
    private int port;

    private TestRestTemplate rest;
    private final JwtVerifier verifier = JwtVerifier.create(SECRET);

    @Autowired
    private WorkspaceMemberProjectionRepository projectionRepository;

    @Autowired
    private OutboxEventRepository outboxRepository;

    @Autowired
    private RedisConnectionFactory redisConnectionFactory;

    private record Ctx(UUID workspaceId, UUID userId, String token, ProjectResponse project) {
    }

    @BeforeEach
    void setUp() {
        rest = new TestRestTemplate(new RestTemplateBuilder()
                .requestFactory(settings -> new JdkClientHttpRequestFactory()));
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    private String tokenFor(UUID userId) {
        return verifier.issue(userId, "it@example.com", Duration.ofHours(1), PlatformRole.USER);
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

    private Ctx newWorkspaceProject() {
        UUID workspaceId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        projectionRepository.save(new WorkspaceMemberProjection(
                new WorkspaceMemberProjectionId(workspaceId, userId),
                WorkspaceRole.WORKSPACE_MEMBER, WorkspaceStatus.ACTIVE, Instant.now()));
        String token = tokenFor(userId);
        ProjectResponse project = call(HttpMethod.POST, "/workspaces/" + workspaceId + "/projects", token,
                Map.of("name", "P", "visibility", "PRIVATE"), ProjectResponse.class).getBody();
        return new Ctx(workspaceId, userId, token, project);
    }

    private String tasksPath(Ctx ctx) {
        return "/workspaces/" + ctx.workspaceId() + "/projects/" + ctx.project().getId() + "/tasks";
    }

    private TaskResponse createTask2(Ctx ctx, String title) {
        return call(HttpMethod.POST, tasksPath(ctx), ctx.token(), Map.of("title", title), TaskResponse.class).getBody();
    }

    @Test
    void crossTenantAccessIs404() {
        Ctx a = newWorkspaceProject();
        TaskResponse task = createTask2(a, "Secret task");
        Ctx b = newWorkspaceProject();

        var viaForeignWorkspace = call(HttpMethod.GET,
                "/workspaces/" + b.workspaceId() + "/projects/" + a.project().getId(), b.token(), null, String.class);
        var viaOwnerWorkspaceByForeignUser = call(HttpMethod.GET,
                "/workspaces/" + a.workspaceId() + "/projects/" + a.project().getId(), b.token(), null, String.class);
        var ownAccess = call(HttpMethod.GET,
                "/workspaces/" + a.workspaceId() + "/projects/" + a.project().getId() + "/tasks/" + task.getId(),
                a.token(), null, TaskResponse.class);

        assertEquals(404, viaForeignWorkspace.getStatusCode().value());
        assertEquals(404, viaOwnerWorkspaceByForeignUser.getStatusCode().value());
        assertEquals(200, ownAccess.getStatusCode().value());
    }

    @Test
    void concurrentPatchOfSameTaskYieldsOneSuccessOneConflict() throws Exception {
        Ctx ctx = newWorkspaceProject();
        TaskResponse task = createTask2(ctx, "Race me");
        String path = tasksPath(ctx) + "/" + task.getId();

        List<Integer> statuses = runConcurrentPatches(ctx,
                Map.of("title", "Writer A", "version", task.getVersion()),
                Map.of("title", "Writer B", "version", task.getVersion()), path);

        assertTrue(statuses.contains(200));
        assertTrue(statuses.contains(409));
    }

    @Test
    void concurrentPatchOfDifferentTasksBothSucceedWithContiguousSequences() throws Exception {
        Ctx ctx = newWorkspaceProject();
        TaskResponse first = createTask2(ctx, "First");
        TaskResponse second = createTask2(ctx, "Second");

        List<Integer> statuses = runConcurrentPatches(ctx,
                Map.of("title", "First edited"),
                Map.of("title", "Second edited"),
                tasksPath(ctx) + "/" + first.getId(), tasksPath(ctx) + "/" + second.getId());

        assertTrue(statuses.stream().allMatch(s -> s == 200));
        var sequences = outboxRepository.findByProjectIdOrderBySequenceNumberAsc(ctx.project().getId())
                .stream().map(e -> e.getSequenceNumber()).toList();
        assertEquals(List.of(1L, 2L, 3L, 4L), sequences);
    }

    private List<Integer> runConcurrentPatches(Ctx ctx, Map<String, Object> bodyA, Map<String, Object> bodyB,
            String... paths) throws Exception {
        String pathA = paths[0];
        String pathB = paths.length > 1 ? paths[1] : paths[0];
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<ResponseEntity<String>> futureA = executor.submit(() -> {
                ready.countDown();
                start.await();
                return call(HttpMethod.PATCH, pathA, ctx.token(), bodyA, String.class);
            });
            Future<ResponseEntity<String>> futureB = executor.submit(() -> {
                ready.countDown();
                start.await();
                return call(HttpMethod.PATCH, pathB, ctx.token(), bodyB, String.class);
            });
            ready.await(10, TimeUnit.SECONDS);
            start.countDown();
            return List.of(futureA.get(30, TimeUnit.SECONDS).getStatusCode().value(),
                    futureB.get(30, TimeUnit.SECONDS).getStatusCode().value());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void outboxPollerPublishesAndReplayHonoursRetentionBoundary() throws Exception {
        CountDownLatch messages = new CountDownLatch(2);
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(redisConnectionFactory);
        container.addMessageListener((message, pattern) -> messages.countDown(),
                new ChannelTopic(TaskEvents.CHANNEL));
        container.afterPropertiesSet();
        container.start();
        try {
            Ctx ctx = newWorkspaceProject();
            TaskResponse task = createTask2(ctx, "Replay me");
            var patched = call(HttpMethod.PATCH, tasksPath(ctx) + "/" + task.getId(), ctx.token(),
                    Map.of("status", "IN_PROGRESS"), TaskResponse.class);
            assertEquals(200, patched.getStatusCode().value());

            assertTrue(messages.await(10, TimeUnit.SECONDS));
            awaitAllPublished(ctx.project().getId());

            var replay = call(HttpMethod.GET,
                    "/workspaces/" + ctx.workspaceId() + "/projects/" + ctx.project().getId()
                            + "/events?afterSeq=1", ctx.token(), null, EventsResponse.class);
            assertEquals(200, replay.getStatusCode().value());
            assertEquals(List.of(2L),
                    replay.getBody().getEvents().stream().map(e -> e.getSequenceNumber()).toList());
            assertEquals(2L, replay.getBody().getLatestSeq());
            assertFalse(replay.getBody().isHasMore());

            var earliest = outboxRepository.findFirstByProjectIdOrderBySequenceNumberAsc(ctx.project().getId())
                    .orElseThrow();
            outboxRepository.delete(earliest);

            var gone = call(HttpMethod.GET,
                    "/workspaces/" + ctx.workspaceId() + "/projects/" + ctx.project().getId()
                            + "/events?afterSeq=0", ctx.token(), null, String.class);
            assertEquals(410, gone.getStatusCode().value());

            var stillOk = call(HttpMethod.GET,
                    "/workspaces/" + ctx.workspaceId() + "/projects/" + ctx.project().getId()
                            + "/events?afterSeq=1", ctx.token(), null, EventsResponse.class);
            assertEquals(200, stillOk.getStatusCode().value());
            assertEquals(List.of(2L),
                    stillOk.getBody().getEvents().stream().map(e -> e.getSequenceNumber()).toList());
        } finally {
            container.stop();
            container.destroy();
        }
    }

    private void awaitAllPublished(UUID projectId) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (System.nanoTime() < deadline) {
            var rows = outboxRepository.findByProjectIdOrderBySequenceNumberAsc(projectId);
            if (!rows.isEmpty() && rows.stream().allMatch(r -> r.getPublishedAt() != null)) {
                return;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("Outbox rows were not published in time for project " + projectId);
    }
}
