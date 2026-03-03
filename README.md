# Collabflow

Collabflow is a task-management API built as a set of Spring Boot microservices. It covers projects, assigned tasks, JWT authentication, Redis caching and real-time task updates over STOMP WebSockets.

Version: 1.3.0

## Architecture

| Service              | Port | Responsibility                                                                                      |
| -------------------- | ---- | --------------------------------------------------------------------------------------------------- |
| API Gateway          | 8080 | Single entry point. Validates JWTs on REST routes.                                                  |
| User Service         | 8081 | Registration, login, BCrypt hashing, JWT issuance and auth rate limiting.                           |
| Task Service         | 8082 | Projects and tasks, ownership and assignee authorization, Redis caching and event publishing.       |
| Notification Service | 8083 | STOMP broker. Authenticates CONNECT frames, authorizes SUBSCRIBE frames and broadcasts task events. |

Actuator is isolated on separate localhost management ports (9090–9093) and exposes only `health` and `info`.

The `/ws/**` route is public at the HTTP level because browsers cannot set WebSocket handshake headers. Authentication and authorization are enforced on STOMP CONNECT and SUBSCRIBE frames instead.

## Prerequisites

- Java 21
- Docker (for the full stack, or just PostgreSQL and Redis when running services locally)

## Configuration

Create a `.env` file in the repository root using `.env.example` as a template. No credentials or signing keys are committed, and the services fail to start if they are missing.

`JWT_SECRET` must be at least 32 bytes. Generate one with `openssl rand -base64 48`.

Optional overrides: `WS_ALLOWED_ORIGINS`, `TASK_SERVICE_URL`, `USER_SERVICE_URL`, `NOTIFICATION_SERVICE_URL`, `USER_DB_URL`, `TASK_DB_URL`, `REDIS_HOST`, `REDIS_PORT`, `SERVER_ADDRESS`, `SHOW_SQL`, `TRUSTED_PROXIES`.

Services also have a `docker` profile (`SPRING_PROFILES_ACTIVE=docker`) that expects the Compose service names (`postgres-users`, `postgres-tasks`, `redis`, `task-service`, ...). Every service has a multi-stage `Dockerfile`, and `docker-compose.yml` runs the whole stack (PostgreSQL, Redis, and all four services; only the gateway's port 8080 is published to the host). Schemas are owned by Flyway (`V1__init.sql` baselines in `user-service` and `task-service`) with Hibernate in `validate` mode, so the schema is never auto-altered at startup.

## Running locally

1. Start the whole stack: `docker compose up --build`. The gateway is on port 8080; PostgreSQL is available on ports 5433 (`users_db`) and 5434 (`tasks_db`); Redis is on 6379.
2. Or run locally without containers: `docker compose up -d postgres-users postgres-tasks redis`, build with `./mvnw clean install -DskipTests`, then start the services in order: user-service, task-service, notification-service, gateway.

## Tests

`./mvnw test` runs the unit tests. They do not need PostgreSQL or Redis.

## API

Every endpoint except `/auth/register` and `/auth/login` requires `Authorization: Bearer <token>`. Projects are visible only to their owner; tasks may also be updated by their assignee. Auth endpoints are rate limited per IP and email (5 failed logins per 15 minutes, 3 failed registrations per hour).

Task responses are flat DTOs containing `projectId`; there is no nested `project` object.

```bash
curl -X POST http://localhost:8080/auth/register \
  -H "Content-Type: application/json" \
  -d '{"email":"alice@example.com","name":"Alice","password":"password123"}'

curl -X POST http://localhost:8080/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"alice@example.com","password":"password123"}'

curl -X POST http://localhost:8080/projects \
  -H "Authorization: Bearer <token>" \
  -H "Content-Type: application/json" \
  -d '{"name":"Example","description":"Example project"}'

curl -X POST http://localhost:8080/tasks \
  -H "Authorization: Bearer <token>" \
  -H "Content-Type: application/json" \
  -d '{"projectId":"<PROJECT_ID>","title":"First task"}'

curl -X PATCH "http://localhost:8080/tasks/<TASK_ID>?projectId=<PROJECT_ID>" \
  -H "Authorization: Bearer <token>" \
  -H "Content-Type: application/json" \
  -d '{"status":"IN_PROGRESS"}'

curl -X GET http://localhost:8080/projects/<PROJECT_ID>/tasks \
  -H "Authorization: Bearer <token>"
```

## WebSocket updates

Task events are published to the Redis channel `task-updates` and broadcast to `/topic/project.{projectId}`. Events carry an `eventId`, `occurredAt` and a snapshot of the task (`title`, `description`, `assignedTo`, `status`), so clients can update from the event instead of refetching. Events are not stored anywhere; refetch on reconnect if you may have missed one.

A browser tester is served by the notification service at `http://localhost:8083/websocket-tester.html`. It still needs an origin listed in `WS_ALLOWED_ORIGINS` (the default does), so paste a JWT and a project ID, connect, then trigger a task change. Opening a saved copy from disk is rejected by the origin check.

## What changed in 1.2.0

- Request DTOs are validated with Bean Validation, and invalid UUIDs produce clean 400 responses instead of stack traces.
- Errors from the user and task services use one JSON shape with mapped 400/404/409/429 statuses.
- Registration and login normalize emails, handle duplicate-email races, and are rate limited.
- Task updates use optimistic locking and run inside transactions; conflicting updates return 409.
- WebSocket events are published to Redis only after the database transaction commits.
- Task lists are cached as JSON DTOs instead of JPA entities, with `open-in-view` disabled.

Version 1.1.0 introduced the security hardening: required JWT secret, task-service ownership checks, authenticated WebSocket frames, and localhost-only actuator ports.

## What changed in 1.3.0

- Unit tests in all modules (`./mvnw test`).
- JWT verification is shared through common's `JwtVerifier`; the gateway now also rejects tokens without a UUID subject.
- User-service and task-service share one exception handler from `common-webmvc`. The gateway and task service return the same JSON error shape on 401.
- Service addresses are environment-configured, with a `docker` profile for Compose hostnames. The gateway replaces inbound `X-Forwarded-For` with the peer IP instead of appending to it.
- WebSocket events include an id, timestamp and task snapshot.
- Blank task titles are rejected on update, login takes the same time for unknown emails, cache deserialization is limited to known types, and the auth rate limiter evicts old keys instead of clearing all of them.

## Known limitations

- User-service permits all requests at the Spring Security layer. It binds to localhost by default and only trusts `X-Forwarded-For` from configured proxies, but it has no protected endpoints of its own yet.
- Access tokens live for 24 hours with no refresh, revocation, or logout.
- Tests are unit tests only. There are no tests against PostgreSQL or Redis, and no end-to-end tests yet.
- Real-time events are pub/sub only. Changes made while Redis or the notification service is down are missed.

## License

MIT
