# Airline Booking System

A Java and Spring Boot REST backend for flight management, authentication and seat reservations. The project focuses on transactional consistency, concurrent inventory updates, idempotent booking requests and secure resource access.

**Current milestone:** transactional booking engine in a single Spring Boot application. Microservices extraction is planned, not yet implemented.

## Features

- Flight CRUD, route search, availability search, pagination and sorting.
- User registration, BCrypt password hashing, JWT access tokens and refresh-token rotation.
- Role-based access control with separate USER and ADMIN permissions.
- Seat reservations and cancellation with atomic inventory updates.
- Pessimistic database locking to protect against overbooking.
- User-scoped idempotency keys and database uniqueness constraints.
- Booking ownership checks, historical price snapshots and booking-history protection for flight deletion and route/schedule changes.
- Flyway migrations, DTO validation and centralized exception handling.

## Technology stack

| Layer | Technology |
|---|---|
| Language | Java 21 |
| Framework | Spring Boot 4.1.2, Spring MVC |
| Security | Spring Security, OAuth2 Resource Server, HS256 JWT, BCrypt |
| Persistence | Spring Data JPA, Hibernate, PostgreSQL |
| Migrations | Flyway |
| Build | Maven Wrapper |
| Testing | JUnit, Mockito, MockMvc, Testcontainers, Java HttpClient |

## Architecture

```mermaid
flowchart TD
    C[HTTP client] --> S[Spring Security / JWT]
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

## Getting started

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
│   └── db/migration/
└── src/test/
```

## Limitations and roadmap

The current system reserves seat quantities, not individual assigned seats, and confirms bookings without payment. Flight times use local date-time values; time-zone handling needs refinement. Flight numbers can currently be edited despite booking history. Production hardening also requires lock timeouts, rate limiting, stronger token lifecycle controls, stable pagination/error contracts, observability and deployment security.

Planned milestones:

- Extract independently deployable auth, flight and booking services with separate data ownership.
- Introduce API Gateway, Eureka and centralized configuration.
- Implement distributed reservation consistency, Kafka events and payment/notification workflows.
- Add Redis caching, Docker Compose, GitHub Actions and Kubernetes deployment.

These are planned capabilities, not features of the current snapshot.
