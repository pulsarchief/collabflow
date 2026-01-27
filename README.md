# Collabflow

Hey everyone! 👋 This is Collabflow, a little side project I've been working on. It's basically a microservices-based task manager (think a very simplified Jira or Trello clone). I built it to get more hands-on experience with Spring Boot, API Gateways, and WebSockets.

**Current version: v1.1.0** (security-hardened release — see [What changed in v1.1.0](#what-changed-in-v110)).

## What's under the hood?

I decided to split the app into a few different services to keep things decoupled:

*   **API Gateway**: Built with Spring Cloud Gateway. It's the main entry point. It validates JWTs on the REST routes (`/auth/**`, `/users/**`, `/tasks/**`, `/projects/**`) and forwards the verified user ID to the downstream services. The `/ws/**` route is intentionally open at the HTTP level — a browser cannot set WebSocket handshake headers — so WebSocket authentication happens on the STOMP frames instead.
*   **User Service**: Handles signups and logins, hashes passwords with BCrypt, and issues the JWTs.
*   **Task Service**: The meat of the app. It handles creating projects and tasks. It also validates the JWT itself and enforces project ownership, so calling it directly (port 8082) does not bypass authorization. Redis caches the task lists so it's super snappy.
*   **Notification Service**: A neat little STOMP WebSocket server. It listens to a Redis Pub/Sub channel and broadcasts task updates to the frontend in real-time. It validates the JWT on CONNECT and checks project ownership on every SUBSCRIBE.

**Tech stack:** Java 21, Spring Boot 3.5, Spring Cloud Gateway, PostgreSQL, Redis, and WebSockets (STOMP).

## How to run it locally

You'll need Docker and Java 21 installed.

1.  **Configure the environment**

    Create a `.env` file in the repository root. It is git-ignored. **There are no default credentials or JWT secrets** — the services (and Docker Compose) will fail to start if these are missing:

    ```properties
    DB_USERNAME=postgres
    DB_PASSWORD=postgres
    JWT_SECRET=replace-with-a-random-secret-at-least-32-bytes-long
    ```

    `JWT_SECRET` must be at least 32 bytes and must not be the old value that was committed in earlier versions. Generate a fresh one, e.g. `openssl rand -base64 48`.

    Optional overrides:
    ```properties
    WS_ALLOWED_ORIGINS=http://localhost:8080
    TASK_SERVICE_URL=http://localhost:8082
    ```

2.  **Spin up the databases**
    Instead of installing Postgres and Redis locally, I set up a `docker-compose.yml` that handles the infrastructure:
    ```bash
    docker compose up -d
    ```
    This spins up two Postgres databases (`users_db` on `localhost:5433`, `tasks_db` on `localhost:5434`) and a Redis instance on `localhost:6379`.

3.  **Build the code**
    ```bash
    ./mvnw clean install -DskipTests
    ```

4.  **Boot up the services**
    Start them in this order:
    -   `user-service` (app port 8081, actuator 9091)
    -   `task-service` (app port 8082, actuator 9092)
    -   `notification-service` (app port 8083, actuator 9093)
    -   `gateway` (app port 8080, actuator 9090)

    The service ports are bound to `127.0.0.1`, and actuator is on separate localhost-only ports exposing only `health` and `info`.

## Playing around with the API

Since there's no frontend yet, you can test the flow using Postman, Insomnia, or just good ol' `curl`. Everything goes through the Gateway on port `8080`.

**Every endpoint except registration/login requires `Authorization: Bearer <YOUR_JWT_TOKEN>`.** You can only read and modify projects you own (and you can update tasks assigned to you). The old `X-User-Id` header is no longer used — the user is derived from the verified token, so spoofing that header has no effect.

**1. Register & Login:**
```bash
# Register
curl -X POST http://localhost:8080/auth/register \
     -H "Content-Type: application/json" \
     -d '{"email":"test@example.com", "name":"Alice", "password":"password123"}'

# Login (if you already have an account)
curl -X POST http://localhost:8080/auth/login \
     -H "Content-Type: application/json" \
     -d '{"email":"test@example.com", "password":"password123"}'
```
*(Both endpoints return your user ID and a JWT token)*

**2. Manage Projects:**
Copy the JWT token from the registration/login step and use it here:
```bash
# Create a project
curl -X POST http://localhost:8080/projects \
     -H "Authorization: Bearer <YOUR_JWT_TOKEN>" \
     -H "Content-Type: application/json" \
     -d '{"name":"My First Project", "description":"Building collabflow"}'

# Get a project (only works for projects you own)
curl -X GET http://localhost:8080/projects/<PROJECT_ID> \
     -H "Authorization: Bearer <YOUR_JWT_TOKEN>"
```

**3. Manage Tasks (The cached data!):**
```bash
# Create a task (projectId is a UUID)
curl -X POST http://localhost:8080/tasks \
     -H "Authorization: Bearer <YOUR_JWT_TOKEN>" \
     -H "Content-Type: application/json" \
     -d '{"projectId":"<PROJECT_ID>", "title":"Write the README", "description":"Make it look human"}'

# Update a task (Triggers a WebSocket broadcast and evicts cache)
# The projectId query param must match the task's actual project.
curl -X PATCH "http://localhost:8080/tasks/<TASK_ID>?projectId=<PROJECT_ID>" \
     -H "Authorization: Bearer <YOUR_JWT_TOKEN>" \
     -H "Content-Type: application/json" \
     -d '{"status":"IN_PROGRESS"}'

# Fetch all tasks for a project (This hits the Redis Cache!)
curl -X GET http://localhost:8080/projects/<PROJECT_ID>/tasks \
     -H "Authorization: Bearer <YOUR_JWT_TOKEN>"
```

**4. Real-time Pub/Sub (WebSockets):**
Because Spring Boot uses STOMP over WebSockets (which requires specific framing and null characters), testing raw WebSockets in generic API tools can be frustrating.

To make testing seamless, this project includes a built-in test client:

1.  Serve the tester from an origin listed in `WS_ALLOWED_ORIGINS` (default: `http://localhost:8080`). A ready copy lives at `user-service/src/main/resources/static/websocket-tester.html`, so after starting user-service you can open **http://localhost:8081/websocket-tester.html** — just set `WS_ALLOWED_ORIGINS=http://localhost:8081` in your `.env` first and restart notification-service. Opening the raw HTML file from disk (`file://`) will be rejected by the origin check.
The copy present in notification-service will always get direct access regardless of allowed-origins property , since the host and origin are same i.e, http://localhost:8083.
The copy present in root folder of collabflow will not get access since it's not served through server , so it can't set origin.
2.  Paste the JWT token returned by `/auth/login` (or `/auth/register`), enter your `<PROJECT_ID>`, and click **Connect & Subscribe**. The token is sent in the STOMP `Authorization` header of the CONNECT frame.
3.  Fire the `PATCH` or `POST` task curl commands from Step 3 in your terminal.
4.  Watch the real-time JSON updates appear instantly in your browser!

The client connects to `ws://localhost:8080/ws` (gateway) which forwards to `ws://localhost:8083/ws`, and subscribes to `/topic/project.{projectId}`. Connections without a token, and subscriptions to a project the user does not own, are rejected with a STOMP ERROR frame.

## What changed in v1.1.0

*   **JWT secret is now required** from the environment; the previously committed fallback was removed and weak/known secrets are rejected at startup. Both signing and verification use UTF-8 consistently.
*   **Gateway rejects tokens with a missing/blank/non-UUID subject** instead of forwarding a broken user ID.
*   **Actuator is isolated** on localhost-only management ports with only `health`/`info` exposed.
*   **Task service now authenticates and authorizes**: every request requires a valid JWT, and project ownership is enforced on all project/task endpoints. Services bind to localhost only.
*   **WebSockets are authenticated**: STOMP CONNECT validates the JWT and SUBSCRIBE verifies project ownership before the broker accepts it; wildcard CORS is gone.
*   **Breaking API detail**: `projectId` in `TaskCreateRequest` is now a UUID, and the old `X-User-Id` header is no longer accepted as the identity source.

## Roadmap (next release)

The following improvements are still planned:

*   **Global Exception Handling**: Graceful error handling and unified HTTP responses using `@ControllerAdvice`. Right now malformed input or missing resources can still produce a 500.
*   **Data Validation**: `@Valid` on incoming DTOs (valid emails, passwords, statuses) and safe UUID parsing that returns 400 instead of a stack trace.
*   **Auth hardening follow-ups**: Rate limiting on login/register, avoiding user enumeration, and handling the email-uniqueness race cleanly.
*   **Data consistency**: `@Transactional` + optimistic locking (`@Version`) on updates, corrected cache eviction keys, publishing WebSocket events after commit, and caching DTOs instead of JPA entities.
*   **Dependency cleanup**: Align Spring Cloud with Spring Boot 3.5 (2025.0.x) and re-enable the compatibility verifier.
*   **Unit Testing**: Adding robust test coverage for core business logic in the microservices using JUnit and Mockito.

## License
MIT
