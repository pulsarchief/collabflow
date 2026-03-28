# Collabflow

Collabflow is a multi-tenant task-management API built as a set of Spring Boot microservices. It covers workspaces with two-plane RBAC (PaaS platform roles plus workspace/project memberships), projects and assigned tasks, JWT authentication, Redis caching, and real-time task updates over STOMP WebSockets.

Version: 2.0.0

## Architecture

| Service              | Port | Responsibility                                                                                      |
| -------------------- | ---- | --------------------------------------------------------------------------------------------------- |
| API Gateway          | 8080 | Single entry point. Stateless JWT verification, `platformRole` perimeter guard for `/admin/**`, and tenant-aware routing. |
| User Service         | 8081 | Identity and auth, PaaS operator plane (`/admin/**` + audit logs), workspaces, members, invites, and post-commit `workspace-events` publishing. |
| Task Service         | 8082 | Tenant-scoped projects and tasks with hierarchical RBAC, a synced `workspace_members_projection`, Redis ACL/task caches, SQL project summaries, and event publishing. |
| Notification Service | 8083 | STOMP broker. Authenticates CONNECT, authorizes SUBSCRIBE from the Redis ACL cache (with HTTP fallback), fans out to project/workspace topics, and force-disconnects revoked sessions. |

Actuator is isolated on separate localhost management ports (9090–9093) and exposes only `health` and `info`.

The `/ws/**` route is public at the HTTP level because browsers cannot set WebSocket handshake headers. Authentication and authorization are enforced on STOMP CONNECT and SUBSCRIBE frames instead.

## Prerequisites

- Java 21
- Docker (for the full stack, or just PostgreSQL and Redis when running services locally)

## Configuration

Create a `.env` file in the repository root using `.env.example` as a template. No credentials or signing keys are committed, and the services fail to start if they are missing.

`JWT_SECRET` must be at least 32 bytes. Generate one with `openssl rand -base64 48`.

Optional overrides: `WS_ALLOWED_ORIGINS`, `TASK_SERVICE_URL`, `USER_SERVICE_URL`, `NOTIFICATION_SERVICE_URL`, `USER_DB_URL`, `TASK_DB_URL`, `REDIS_HOST`, `REDIS_PORT`, `SERVER_ADDRESS`, `SHOW_SQL`, `TRUSTED_PROXIES`.

Services also have a `docker` profile (`SPRING_PROFILES_ACTIVE=docker`) that expects the Compose service names (`postgres-users`, `postgres-tasks`, `redis`, `task-service`, ...). Every service has a multi-stage `Dockerfile`, and `docker-compose.yml` runs the whole stack (PostgreSQL, Redis, and all four services; only the gateway's port 8080 is published to the host). Schemas are owned by Flyway (`V1__init.sql` baselines, plus `V2__workspaces_and_rbac.sql` in `user-service` and `task-service`) with Hibernate in `validate` mode, so the schema is never auto-altered at startup.

## Running locally

1. Start the whole stack: `docker compose up --build`. The gateway is on port 8080; PostgreSQL is available on ports 5433 (`users_db`) and 5434 (`tasks_db`); Redis is on 6379.
2. Or run locally without containers: `docker compose up -d postgres-users postgres-tasks redis`, build with `./mvnw clean install -DskipTests`, then start the services in order: user-service, task-service, notification-service, gateway.

## Tests

`./mvnw test` runs the unit tests. They do not need PostgreSQL or Redis.

`./mvnw verify` additionally runs the Testcontainers integration tests (`*IT` classes in `user-service` and `task-service`) against real PostgreSQL 16 and Redis 7 containers, with Flyway migrations applied automatically. Docker must be running; without it the integration tests are skipped (`disabledWithoutDocker`), so check the Failsafe reports under `target/failsafe-reports` to confirm they actually executed. The first `verify` run pulls the container images and can take several minutes.

## API

Every endpoint except `POST /auth/register` and `POST /auth/login` requires `Authorization: Bearer <token>` (tokens carry `sub`, `email`, and `platformRole` claims). Access is tenant-scoped under `/workspaces/{workspaceId}/...`: foreign-tenant projects/tasks answer 404, suspended workspaces answer 403 to members, and effective project roles resolve from explicit `project_members` rows first, then workspace visibility. Auth endpoints are rate limited per IP and email (5 failed logins per 15 minutes, 3 failed registrations per hour) via a distributed Redis Lua sliding-window limiter that fails closed (429 with `Retry-After: 60`) when Redis is unavailable.

Task responses are flat DTOs containing `projectId` and `workspaceId`; there is no nested `project` object.

```bash
curl -X POST http://localhost:8080/auth/register \
  -H "Content-Type: application/json" \
  -d '{"email":"alice@example.com","name":"Alice","password":"password123"}'

curl -X POST http://localhost:8080/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"alice@example.com","password":"password123"}'

curl -X POST http://localhost:8080/workspaces \
  -H "Authorization: Bearer <token>" \
  -H "Content-Type: application/json" \
  -d '{"name":"Acme"}'

curl -X POST http://localhost:8080/workspaces/<WORKSPACE_ID>/projects \
  -H "Authorization: Bearer <token>" \
  -H "Content-Type: application/json" \
  -d '{"name":"Example","description":"Example project","visibility":"WORKSPACE"}'

curl -X POST http://localhost:8080/workspaces/<WORKSPACE_ID>/projects/<PROJECT_ID>/tasks \
  -H "Authorization: Bearer <token>" \
  -H "Content-Type: application/json" \
  -d '{"title":"First task"}'

curl -X PATCH http://localhost:8080/workspaces/<WORKSPACE_ID>/projects/<PROJECT_ID>/tasks/<TASK_ID> \
  -H "Authorization: Bearer <token>" \
  -H "Content-Type: application/json" \
  -d '{"status":"IN_PROGRESS","version":0}'

curl -X GET http://localhost:8080/workspaces/<WORKSPACE_ID>/projects/<PROJECT_ID>/tasks \
  -H "Authorization: Bearer <token>"
```

## WebSocket updates

Task events are written transactionally to the `outbox_events` table in the same database transaction as the task change, with a monotonic per-project `sequenceNumber`, and published to the Redis channel `task-updates` by a `SKIP LOCKED` poller (at-least-once; clients dedupe by sequence number). They are broadcast to both `/topic/project.{projectId}` and `/topic/workspace.{workspaceId}`. Events carry an `eventId`, `occurredAt` and a snapshot of the task (`title`, `description`, `assignedTo`, `status`, `priority`, `position`, `workspaceId`), so clients can update from the event instead of refetching. Subscriptions are authorized from the Redis ACL cache written by task-service (with a bounded HTTP fallback), and sessions are force-disconnected when a user is removed from a workspace or the workspace is suspended. Workspace membership/status events are forwarded on `/topic/workspace.{workspaceId}`. Missed events can be caught up via `GET /workspaces/{workspaceId}/projects/{projectId}/events?afterSeq={seq}` (max 200 per page, with `latestSeq`/`hasMore`); if the requested position has rotated out of the 7-day retention window the endpoint returns `410 Gone` and clients should reload the board.

A browser tester is served by the notification service at `http://localhost:8083/websocket-tester.html`. It still needs an origin listed in `WS_ALLOWED_ORIGINS` (the default does), so paste a JWT and a project ID, connect, then trigger a task change. Opening a saved copy from disk is rejected by the origin check.

## What changed after 2.0.0 (unreleased)

- Transactional outbox: task changes and their events are persisted in the same transaction with monotonic per-project sequence numbers, published by a `SKIP LOCKED` poller, and replayable (with 410 handling) after downtime; see WebSocket updates above.
- Auth rate limiting is now distributed: an atomic Redis Lua sliding-window limiter (sorted sets, per-operation keys, fail-closed on Redis outage) replaces the in-memory limiter.
- Testcontainers integration suites in `user-service` and `task-service` cover rate limiting, invites, the operator plane/audit log, cross-tenant isolation, concurrent optimistic-locking behaviour, and outbox publishing/replay against real PostgreSQL and Redis.

## What changed in 2.0.0

- Containerised deployment and Flyway-owned schemas: every service has a multi-stage Dockerfile, `docker compose up --build` starts the full stack, schemas are applied by versioned migrations (`V1` baselines, `V2` tenancy) with Hibernate in `validate` mode, and packaged jars are produced by binding `spring-boot:repackage`.
- Two-plane authorization: PaaS `platformRole` (`USER`/`PLATFORM_SUPPORT`/`PLATFORM_ADMIN`) enforced at the gateway and in user-service `/admin/**` (every mutation audit-logged), plus workspace → project → task tenant roles under `/workspaces/{workspaceId}/...` with 404 tenant isolation.
- Workspaces with members and hashed, expiring, max-use invites; workspace membership changes are published post-commit to Redis `workspace-events` and synced into task-service's projection (bounded HTTP fallback on cache miss).
- Tenant-scoped projects/tasks with visibility, priorities, Kanban positions, SQL summary analytics, exact-key Redis task/ACL caches, and internal access endpoints for STOMP authorization.
- STOMP subscriptions to project/workspace topics are ACL-gated with forced disconnect on member removal or workspace suspension.
- First platform operator must be bootstrapped out-of-band (there is no seed endpoint): register a user, then `UPDATE users SET platform_role = 'PLATFORM_ADMIN' WHERE email = '...';` against `users_db`, and log in again to receive the claim.

## Known limitations

- Locked accounts are rejected at login and re-checked per request in user-service, but already-issued tokens remain valid in task-service/notification-service until expiry (the gateway is stateless by design); suspension/removal propagate asynchronously via Redis pub/sub, so there is a brief eventual-consistency window.
- Pre-workspace projects (`workspace_id IS NULL`) are intentionally inaccessible (404) until an operator backfills their workspace.
- Access tokens live for 24 hours with no refresh, revocation, or logout.
- Integration tests cover user-service and task-service against real PostgreSQL/Redis, but there are no gateway/notification integration tests or end-to-end tests yet.
- Live WebSocket delivery is at-least-once pub/sub (clients must dedupe by `sequenceNumber`); events missed while the notification service is down are recoverable through the replay endpoint within the 7-day retention window, after which the endpoint returns 410 and a full board reload is required.

## License

MIT
