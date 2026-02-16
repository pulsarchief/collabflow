# Collabflow

Collabflow is a task-management API built as a set of Spring Boot microservices. It covers projects, assigned tasks, JWT authentication, Redis caching and real-time task updates over STOMP WebSockets.

Version: 1.2.0

## Architecture

| Service | Port | Responsibility |
| --- | --- | --- |
| API Gateway | 8080 | Single entry point. Validates JWTs on REST routes and forwards the authenticated identity. |
| User Service | 8081 | Registration, login, BCrypt hashing, JWT issuance and auth rate limiting. |
| Task Service | 8082 | Projects and tasks, ownership and assignee authorization, Redis caching and event publishing. |
| Notification Service | 8083 | STOMP broker. Authenticates CONNECT frames, authorizes SUBSCRIBE frames and broadcasts task events. |

Actuator is isolated on separate localhost management ports (9090–9093) and exposes only `health` and `info`.

The `/ws/**` route is public at the HTTP level because browsers cannot set WebSocket handshake headers. Authentication and authorization are enforced on STOMP CONNECT and SUBSCRIBE frames instead.

## Prerequisites

- Java 21
- Docker (for PostgreSQL and Redis)

## Configuration

Create a `.env` file in the repository root using `.env.example` as a template. No credentials or signing keys are committed, and the services fail to start if they are missing.

`JWT_SECRET` must be at least 32 bytes. Generate one with `openssl rand -base64 48`.

Optional overrides: `WS_ALLOWED_ORIGINS`, `TASK_SERVICE_URL`.

## Running locally

1. Start the infrastructure: `docker compose up -d`. PostgreSQL is available on ports 5433 (`users_db`) and 5434 (`tasks_db`); Redis is on 6379.
2. Build: `./mvnw clean install -DskipTests`.
3. Start the services in order: user-service, task-service, notification-service, gateway.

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

Task events are published to the Redis channel `task-updates` and broadcast to `/topic/project.{projectId}`.

A browser tester is included as `websocket-tester.html` in the repository root and in the static resources of user-service and notification-service; the three copies are identical. Serve it from an origin listed in `WS_ALLOWED_ORIGINS` (the notification-service copy at `http://localhost:8083/websocket-tester.html` works with the default configuration), paste a JWT and a project ID, connect, then trigger a task change. Opening the file from disk is rejected by the origin check.

## What changed in 1.2.0

- Request DTOs are validated with Bean Validation, and invalid UUIDs produce clean 400 responses instead of stack traces.
- Errors from the user and task services use one JSON shape with mapped 400/404/409/429 statuses.
- Registration and login normalize emails, handle duplicate-email races, and are rate limited.
- Task updates use optimistic locking and run inside transactions; conflicting updates return 409.
- WebSocket events are published to Redis only after the database transaction commits.
- Task lists are cached as JSON DTOs instead of JPA entities, with `open-in-view` disabled.

Version 1.1.0 introduced the security hardening: required JWT secret, task-service ownership checks, authenticated WebSocket frames, and localhost-only actuator ports.

## Known limitations

- Exception handling is duplicated between user-service and task-service; gateway and notification-service return different error shapes.
- JWT parsing is implemented separately in four services, with slightly different subject validation.
- User-service permits all requests at the Spring Security layer and relies on gateway filtering.
- Access tokens live for 24 hours with no refresh, revocation, or logout.

- There is no automated test coverage yet.

## License

MIT
