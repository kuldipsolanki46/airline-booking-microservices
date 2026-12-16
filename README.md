# AERO — Airline Booking System

![Java 21](https://img.shields.io/badge/Java-21-orange) ![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1.2-6DB33F) ![PostgreSQL](https://img.shields.io/badge/PostgreSQL-4169E1) ![Docker](https://img.shields.io/badge/Docker-2496ED) ![Deployment](https://img.shields.io/badge/Deployment-Render%20%2B%20Neon-blue)

A full-stack airline reservation application built with Java 21, Spring Boot and PostgreSQL, featuring JWT authentication, role-based authorization, transactional seat reservations and concurrency-safe inventory management.

## Live demo

**[Explore AERO](https://aero-airline-booking.onrender.com/)** · [Health endpoint](https://aero-airline-booking.onrender.com/actuator/health)

- Browse available flights without signing in.
- Register a customer account to reserve seats and manage bookings.
- Administrators can manage flights and view reservations.

The application is hosted on Render using Docker, with Neon as the managed PostgreSQL database. The free hosting instance may take time to wake up after inactivity. Flight listings and reservations are demonstration data, not real airline tickets. No payments are collected.

**Current milestone:** deployed full-stack monolith. The `monolith-v1` branch is used for the live deployment; microservices extraction is planned, not yet implemented.

## Features

- Flight CRUD, route search, availability search, pagination and sorting.
- User registration, BCrypt password hashing, JWT access tokens and refresh-token rotation.
- Role-based access control with separate USER and ADMIN permissions.
- Seat reservations and cancellation with atomic inventory updates.
- Pessimistic database locking to protect against overbooking.
- User-scoped idempotency keys and database uniqueness constraints.
- Booking ownership checks, historical price snapshots and booking-history protection for flight deletion and route/schedule changes.
- Flyway migrations, DTO validation and centralized exception handling.
- Responsive browser interface for flight search, authentication, reservations and administration.
- Multi-stage Docker build, local Docker Compose environment and cloud deployment with health checks.

## Technology stack

| Layer | Technology |
|---|---|
| Language | Java 21 |
| Framework | Spring Boot 4.1.2, Spring MVC |
| Security | Spring Security, OAuth2 Resource Server, HS256 JWT, BCrypt |
| Persistence | Spring Data JPA, Hibernate, PostgreSQL |
| Migrations | Flyway |
| Frontend | HTML, CSS, JavaScript |
| Build | Maven Wrapper |
| Containerization | Docker, Docker Compose |
| Hosting | Render (application), Neon (PostgreSQL) |
| Monitoring | Spring Boot Actuator |
| Testing | JUnit, Mockito, MockMvc, Testcontainers, Java HttpClient |

## Architecture

```mermaid
flowchart TD
    C[Browser / HTTP client] --> S[Spring Security / JWT]
    S --> A[Auth controller]
    S --> F[Flight controller]
    S --> B[Booking and admin controllers]
    A --> AS[Auth and refresh token services]
    F --> FS[Flight service]
    B --> BS[Booking service]
    AS --> R[Spring Data JPA repositories]
    FS --> R
    BS --> R
    R --> DB[(PostgreSQL)]
```

All components currently run in one process and share one database. This allows booking and inventory updates to participate in the same local transaction.

### Cloud deployment architecture

```mermaid
flowchart LR
    G[GitHub: monolith-v1] -->|Auto-deploy on commit| R
    U[Browser] -->|HTTPS| R[Render Docker container]
    subgraph App[Spring Boot application]
        UI[Static HTML / CSS / JS] --> API[REST API]
        API --> JPA[Spring Data JPA]
    end
    R --> UI
    R --> API
    JPA -->|TLS JDBC| N[(Neon PostgreSQL)]
```

Render builds the repository Dockerfile and starts the packaged JAR. The frontend is served from the same Spring Boot application. Docker Compose is used locally, not by the cloud deployment. Neon persists data independently of application container restarts. Flyway applies pending migrations at startup.

## Database model

```mermaid
erDiagram
    USERS ||--o{ REFRESH_TOKENS : owns
    USERS ||--o{ BOOKINGS : makes
    FLIGHTS ||--o{ BOOKINGS : receives
    USERS {
        bigint id PK
        string email UK
        string password
        string role
        boolean enabled
    }
    FLIGHTS {
        bigint id PK
        string flight_number UK
        int total_seats
        int available_seats
        decimal price
        bigint version
    }
    BOOKINGS {
        bigint id PK
        bigint user_id FK
        bigint flight_id FK
        int seat_count
        decimal unit_price
        decimal total_price
        string status
        string idempotency_key
    }
    REFRESH_TOKENS {
        bigint id PK
        bigint user_id FK
        string token_hash UK
        timestamp expires_at
        timestamp revoked_at
    }
```

The schema is managed through eight Flyway migrations (V1–V8). Hibernate validates the schema rather than creating it. V6 is a retained empty historical migration; V7 creates the refresh-token table. Do not modify applied migrations.

## Getting started with Docker (recommended)

Prerequisites: Git, Docker Engine with Compose v2, Bash and OpenSSL.

```bash
git clone https://github.com/kuldipsolanki46/airline-booking-microservices.git
cd airline-booking-microservices
git switch monolith-v1
```

Create a local secret file once (do not overwrite an existing file):

```bash
if [ ! -e .env.docker ]; then
  (umask 077
   printf 'DB_PASSWORD=%s\n' "$(openssl rand -hex 24)"
   printf 'JWT_SECRET=%s\n' "$(openssl rand -base64 32)"
  ) > .env.docker
fi

docker compose --env-file .env.docker up -d --build
curl http://localhost:8080/actuator/health
```

Open http://localhost:8080. The application binds to localhost; PostgreSQL is reachable through the internal Compose network. The named volume preserves database data across container recreation.

```bash
docker compose --env-file .env.docker ps
docker compose --env-file .env.docker logs -f airline-app
docker compose --env-file .env.docker down
```

Do not use `down -v` unless you intentionally want to delete the local database volume. Stop any other application occupying port 8080 before starting Compose.

To create a local administrator, register through the UI, then run:

```bash
docker compose --env-file .env.docker exec postgres psql -U airline_user -d airline_flight_db
```

```sql
UPDATE users SET role = 'ADMIN' WHERE email = 'your-registered-email@example.com';
```

Log out and log back in to obtain updated role claims. Use your own email and never publish administrator credentials.

## Getting started without Docker

### Prerequisites

- JDK 21, PostgreSQL (14 or later recommended), Bash and OpenSSL.
- Docker running for integration tests.
- curl and jq for the optional API walkthrough.

### 1. Create the local database

On Linux with a local PostgreSQL installation:

```bash
sudo -u postgres psql
```

```sql
CREATE ROLE airline_user LOGIN;
\password airline_user
CREATE DATABASE airline_flight_db OWNER airline_user;
\q
```

Skip creation if the role and database already exist. Use a dedicated development database.

### 2. Configure environment variables

From the repository root:

```bash
cp .env.example .env
chmod 600 .env
openssl rand -base64 32
```

Edit `.env` and set the actual database password and the generated JWT secret. Because `run.sh` sources this file as Bash, quote values containing shell metacharacters appropriately. Keep the same secret across local restarts. Never commit `.env` or real credentials.

| Variable | Default / purpose |
|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/airline_flight_db` |
| `DB_USERNAME` | `airline_user` |
| `DB_PASSWORD` | Required database password |
| `JWT_SECRET` | Required Base64-encoded secret of at least 32 decoded bytes |
| `SERVER_PORT` | `8080` |

### 3. Start the application

```bash
chmod +x mvnw run.sh
./run.sh
```

Flyway applies pending migrations automatically. The API is available at `http://localhost:8080/api/v1` by default.

## Cloud deployment configuration

The deployed service uses the Docker runtime, `monolith-v1` branch, repository root as build context, `./Dockerfile`, and `/actuator/health` as the health check path. Render provides the runtime `PORT`. Create a Neon database and configure these environment variables in Render:

| Variable | Example / purpose |
|---|---|
| `DB_URL` | `jdbc:postgresql://YOUR_NEON_HOST/airline_flight_db?sslmode=require&channelBinding=require` |
| `DB_USERNAME` | Neon database role |
| `DB_PASSWORD` | Neon database password |
| `JWT_SECRET` | Fresh secret generated with `openssl rand -base64 32` |
| `DB_POOL_SIZE` | `3` |
| `SPRING_DATASOURCE_HIKARI_MINIMUM_IDLE` | `0` |
| `JAVA_TOOL_OPTIONS` | `-Xms64m -Xmx256m -XX:+ExitOnOutOfMemoryError` |
| `SERVER_TOMCAT_THREADS_MAX` | `30` |
| `SERVER_TOMCAT_THREADS_MIN_SPARE` | `2` |

These memory settings are initial values for a 512 MB instance, not performance benchmarks. Keep cloud credentials separate from local credentials. Do not commit secret files. The cloud database starts independently of local data; register and promote a private admin through the Neon SQL editor, then add demonstration flights. Automatic deployment is enabled on commits to the deployment branch; automated test gating is planned.

## REST API reference

All paths below are relative to `/api/v1`. Protected endpoints require `Authorization: Bearer <accessToken>`.

| Method | Path | Access |
|---|---|---|
| POST | `/auth/register` | Public |
| POST | `/auth/login` | Public |
| POST | `/auth/refresh` | Refresh token |
| POST | `/auth/logout` | Refresh token |
| GET | `/auth/me` | Authenticated |
| GET | `/flights` | Public |
| GET | `/flights/{id}` | Public |
| GET | `/flights/search?source=Delhi&destination=Mumbai` | Public |
| GET | `/flights/search/availableSeats?availableSeats=2` | Public |
| GET | `/flights/{id}/availableSeats` | Public |
| POST | `/flights` | ADMIN |
| PUT | `/flights/{id}` | ADMIN |
| DELETE | `/flights/{id}` | ADMIN |
| POST | `/bookings` | USER |
| GET | `/bookings` | USER, own records |
| GET | `/bookings/{bookingId}` | USER, owner only |
| POST | `/bookings/{bookingId}/cancel` | USER, owner only |
| GET | `/admin/bookings` | ADMIN |

Flight listing supports `page`, `size`, `sortBy` and `sortDir`. Booking lists support `page` and `size`.

## API walkthrough

Run against a fresh local development database. Example credentials are for local testing only.

```bash
BASE=http://localhost:8080/api/v1
curl -fsS -X POST "$BASE/auth/register" \
  -H 'Content-Type: application/json' \
  -d '{"name":"Demo User","email":"demo@example.com","password":"DemoPassword123!"}'

curl -fsS -X POST "$BASE/auth/register" \
  -H 'Content-Type: application/json' \
  -d '{"name":"Demo Admin","email":"admin@example.com","password":"DemoAdmin123!"}'
```

Registration always creates a USER. For local development only, promote the demo administrator using the database owner:

```bash
psql -h localhost -U airline_user -d airline_flight_db -W \
  -c "UPDATE users SET role='ADMIN' WHERE email='admin@example.com';"
```

Obtain tokens after the role update:

```bash
USER_TOKEN=$(curl -fsS -X POST "$BASE/auth/login" \
  -H 'Content-Type: application/json' \
  -d '{"email":"demo@example.com","password":"DemoPassword123!"}' | jq -er .accessToken)
ADMIN_TOKEN=$(curl -fsS -X POST "$BASE/auth/login" \
  -H 'Content-Type: application/json' \
  -d '{"email":"admin@example.com","password":"DemoAdmin123!"}' | jq -er .accessToken)
```

Create a future flight (GNU date on Linux):

```bash
DEPARTURE=$(date -d '+3 days' '+%Y-%m-%dT%H:%M:%S')
ARRIVAL=$(date -d '+3 days +2 hours' '+%Y-%m-%dT%H:%M:%S')
FLIGHT_ID=$(curl -fsS -X POST "$BASE/flights" \
  -H "Authorization: Bearer $ADMIN_TOKEN" \
  -H 'Content-Type: application/json' \
  -d "{\"flightNumber\":\"DEMO$(date +%s)\",\"source\":\"Delhi\",\"destination\":\"Mumbai\",\"departure\":\"$DEPARTURE\",\"arrival\":\"$ARRIVAL\",\"totalSeats\":5,\"price\":5000.00}" | jq -er .id)
```

Book two seats and retry with the same key:

```bash
KEY=$(cat /proc/sys/kernel/random/uuid)
PAYLOAD="{\"flightId\":$FLIGHT_ID,\"seatCount\":2}"
BOOKING_ID=$(curl -fsS -X POST "$BASE/bookings" \
  -H "Authorization: Bearer $USER_TOKEN" \
  -H "Idempotency-Key: $KEY" \
  -H 'Content-Type: application/json' \
  -d "$PAYLOAD" | jq -er .id)

curl -i -X POST "$BASE/bookings" \
  -H "Authorization: Bearer $USER_TOKEN" \
  -H "Idempotency-Key: $KEY" \
  -H 'Content-Type: application/json' -d "$PAYLOAD"

curl -fsS "$BASE/flights/$FLIGHT_ID/availableSeats"
curl -fsS -X POST "$BASE/bookings/$BOOKING_ID/cancel" \
  -H "Authorization: Bearer $USER_TOKEN"
```

Expected behavior: the initial booking returns 201, the identical retry returns 200 with the same booking ID, available seats decrease from five to three only once, and cancellation restores five seats.

## Booking consistency and concurrency

Creation locks the user row, checks the user-scoped idempotency key, locks the flight row, validates availability and departure, deducts seats and persists the booking in one transaction. Cancellation locks the user, booking and flight, restores inventory once and marks the booking CANCELLED. Administrative flight updates and deletion acquire the same flight lock.

The inventory invariant is:

```text
totalSeats = availableSeats + sum(seatCount of CONFIRMED bookings)
```

PostgreSQL constraints protect seat bounds, unique flight numbers, booking price consistency, foreign keys and cancellation state. Pessimistic locking serializes conflicting updates; consistent lock ordering reduces deadlock risk but does not eliminate it universally.

### Idempotency contract

| Request | Result |
|---|---|
| New valid key | 201, new booking |
| Same user, key and payload | 200, existing booking |
| Same user and key, different payload | 409 |
| Different users, same key | Independent requests |
| Retry after cancellation | Existing cancelled booking |

Keys contain 1–100 ASCII letters, digits, underscores or hyphens. Each booking reserves 1–9 seats. Prices are calculated on the server and stored as snapshots. Cancellation is permitted before departure; repeated cancellation does not restore inventory twice.

## Security design

- BCrypt with cost factor 12 for passwords.
- Stateless bearer JWT authentication with 15-minute access tokens and issuer validation.
- Opaque refresh tokens generated with SecureRandom, stored as SHA-256 hashes, rotated on refresh and valid for seven days from issuance.
- Logout revokes the supplied refresh token; existing access tokens remain valid until expiration.
- Ownership checks use authenticated user identity, not a client-supplied user ID.
- USER and ADMIN roles are separate. Public registration cannot assign ADMIN privileges.

## Testing

```bash
./mvnw clean test
./mvnw test -Dtest=BookingIntegrationTest
```

Docker must be available for the PostgreSQL Testcontainers tests. Tests use isolated databases and the test profile rather than the local development database.

| Test class | Test cases in source |
|---|---:|
| AuthIntegrationTest | 19 |
| FlightRepositoryIntegrationTest | 7 |
| FlightControllerTest | 8 |
| FlightServiceTest | 15 |
| FlightserviceApplicationTests | 1 |
| BookingIntegrationTest | 30 |
| **Total** | **80** |

Coverage includes authentication, authorization, database constraints, flight operations, concurrent seat reservations, duplicate requests, cancellation, ownership, price snapshots and rollback of a flushed inventory mutation. The rollback test exercises the transaction mechanism directly, not fault injection inside booking creation. The counts describe tests present in source, not a certified passing build.

## Repository structure

```text
.
├── Dockerfile
├── compose.yaml
├── .dockerignore
├── README.md
├── frontend/
├── pom.xml
├── mvnw
├── run.sh
├── .env.example
├── src/main/java/com/airline/flightservice/
│   ├── config/
│   ├── controller/
│   ├── dto/
│   ├── entity/
│   ├── exception/
│   ├── repository/
│   ├── security/
│   └── service/
├── src/main/resources/
│   ├── application.yaml
│   ├── static/
│   └── db/migration/
└── src/test/
```

## Limitations and roadmap

The current system reserves seat quantities, not individual assigned seats, and confirms bookings without payment. Flight times use local date-time values; time-zone handling needs refinement. Flight numbers can currently be edited despite booking history. Production hardening also requires lock timeouts, rate limiting, stronger token lifecycle controls, stable pagination/error contracts, observability and deployment security.

Planned milestones:

- Extract independently deployable auth, flight and booking services with separate data ownership.
- Introduce API Gateway, Eureka and centralized configuration.
- Implement distributed reservation consistency, Kafka events and payment/notification workflows.
- Add Redis caching, GitHub Actions and Kubernetes deployment.
- Improve demo data maintenance, authentication abuse protection and monitoring.
- Introduce stable pagination DTOs and automated deployment test gates.

These are planned capabilities, not features of the current snapshot.

## Author

**Kuldip Solanki** — [GitHub](https://github.com/kuldipsolanki46)
