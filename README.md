# AERO — Airline Booking Platform

[![CI](https://github.com/kuldipsolanki46/airline-booking-microservices/actions/workflows/ci.yaml/badge.svg?branch=feature%2Fmicroservices-foundation)](https://github.com/kuldipsolanki46/airline-booking-microservices/actions/workflows/ci.yaml)
![Java 21](https://img.shields.io/badge/Java-21-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1.2-6DB33F)
![React](https://img.shields.io/badge/React-19-61DAFB)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-4169E1)
![Kafka](https://img.shields.io/badge/Kafka-4.1.2-231F20)
![Redis](https://img.shields.io/badge/Redis-7-DC382D)
![Kubernetes](https://img.shields.io/badge/Kubernetes-kind-326CE5)

A full-stack airline reservation platform built to demonstrate **concurrency-safe inventory management, distributed booking workflows, reliable event delivery and containerized microservices**.

AERO evolved from a transactional Spring Boot monolith into seven independently deployable Spring services, backed by service-owned PostgreSQL databases, Redis, Kafka and a React frontend.

## Live demo and project status

**[Open AERO live demo](https://aero-airline-booking.onrender.com/)** · [Health endpoint](https://aero-airline-booking.onrender.com/actuator/health)

| Edition | Status |
|---|---|
| Monolith | Deployed on Render with Neon PostgreSQL |
| Microservices | Implemented and validated locally |
| Docker Compose | Deployment verified |
| Kubernetes (kind) | Deployment, pod replacement and replica scaling verified |
| Event-driven workflow | Kafka publishing and notification persistence verified |
| Continuous Integration | GitHub Actions build and test pipeline |
| Public microservices hosting | Not deployed |

The hosted monolith demonstrates the original booking workflow. The latest React interface and distributed architecture are available by running the microservices edition locally. The hosted free instance may take time to wake up. All flights and tickets are demonstration data; there is no payment processing.

## Application and Deployment Showcase

The microservices edition has been deployed and validated
on a local Kubernetes cluster using kind.

### React Frontend

![AERO React Frontend](docs/screenshots/flight-search.webp)

### Kubernetes Deployment

All seven Spring application services and supporting
infrastructure were running and ready at capture time.

![Kubernetes Pods](docs/screenshots/kubernetes-pods.webp)

### Kubernetes Networking and Persistent Storage

Internal service networking and persistent storage
for PostgreSQL and Kafka.

![Services and PVCs](docs/screenshots/kubernetes-infrastructure.webp)

### Event-Driven Architecture

Booking confirmation events are published to Kafka
through the transactional outbox pattern.

![Kafka Events](docs/screenshots/kafka-events.webp)

The Notification Service consumes booking events
and persists notification records in its own database.

![Notification Records](docs/screenshots/notification-records.webp)

## Features

- Search flights by route, browse inventory and paginate flight listings.
- Register, sign in, refresh access tokens and manage personal bookings.
- Administrator flight creation, modification and deletion with booking-history protection.
- Concurrency-safe seat reservation and release using database row locks.
- User-scoped idempotency keys and durable reservation identifiers.
- Persisted booking and cancellation intents with automatic reconciliation.
- Reliable publishing of booking events using the transactional outbox pattern.
- Kafka consumer deduplication and dead-letter topic.
- Redis cache-aside for flight details with post-commit eviction and database fallback.
- React frontend, API Gateway, service discovery and centralized configuration.
- Docker Compose, local Kubernetes manifests and GitHub Actions CI.

## System architecture

```mermaid
flowchart TB
    Client["React Web Client"] --> Gateway["Spring Cloud API Gateway"]
    Gateway --> Auth["Auth Service"]
    Gateway --> Flight["Flight Service"]
    Gateway --> Booking["Booking Service"]
    Booking -->|"Internal REST: reserve / release"| Flight
    Auth --> AuthDB[("auth_db")]
    Flight --> FlightDB[("flight_db")]
    Flight --> Redis[("Redis")]
    Booking --> BookingDB[("booking_db + outbox")]
    BookingDB --> Publisher["Outbox Publisher"]
    Publisher --> Kafka["Kafka: booking.events.v1"]
    Kafka --> Notification["Notification Service"]
    Notification --> NotificationDB[("notification_db")]
    Kafka -. "Failed messages" .-> DLT["booking.events.v1.DLT"]
    Auth -. "JWKS" .-> Flight
    Auth -. "JWKS" .-> Booking
    Discovery["Eureka Discovery Server"] -.-> Gateway
    Discovery -.-> Booking
    Discovery -.-> Flight
    Discovery -.-> Auth
    Config["Spring Cloud Config Server"] -.-> Gateway
    Config -.-> Auth
    Config -.-> Flight
    Config -.-> Booking
    Config -.-> Notification
```

Only the gateway is required by the browser. The four domain services own their data. For local development, four separate databases and database users share one PostgreSQL server; services do not join or directly modify another service's database.

### Services

| Module | Port | Responsibility |
|---|---:|---|
| `api-gateway` | 8080 | React static assets, public API routing and service discovery |
| `auth-service` | 8081 | Identity, BCrypt password hashing, RS256 JWT, refresh tokens and JWKS |
| `flight-service` | 8082 | Flight inventory, availability, row locking and seat reservations |
| `booking-service` | 8083 | Booking state machine, cancellation, reconciliation and transactional outbox |
| `notification-service` | 8084 | Kafka event consumption and durable notification records |
| `discovery-server` | 8761 | Eureka service registry |
| `config-server` | 8888 | Centralized non-secret configuration |

## Technology stack

| Layer | Technologies |
|---|---|
| Application | Java 21, Spring Boot, Spring MVC, Spring Data JPA, Hibernate |
| Distributed systems | Spring Cloud Gateway (WebFlux), Eureka, Spring Cloud Config, Resilience4j |
| Security | Spring Security, OAuth2 Resource Server, RS256 JWT/JWKS, BCrypt |
| Storage | PostgreSQL, Flyway migrations, Redis |
| Messaging | Apache Kafka (KRaft), transactional outbox, dead-letter topic |
| Frontend | React 19, Vite, CSS, Fetch API |
| Testing | JUnit 5, Mockito, MockMvc, Testcontainers |
| Infrastructure | Docker, Docker Compose, Kubernetes (kind), Actuator |
| CI | GitHub Actions, Maven Wrapper, npm |

## Engineering design

### 1. Booking consistency and concurrency

```mermaid
sequenceDiagram
    participant U as Client
    participant B as Booking Service
    participant BD as Booking DB
    participant F as Flight Service
    participant FD as Flight DB
    participant K as Kafka
    participant N as Notification Service
    U->>B: POST booking (Idempotency-Key)
    B->>BD: Persist PENDING intent
    B->>F: Reserve seats (booking UUID)
    F->>FD: Lock flight, check capacity, persist reservation
    FD-->>F: Commit
    F-->>B: Reservation and price snapshot
    B->>BD: CONFIRMED + outbox event in one transaction
    B-->>U: Confirmed booking
    B->>K: Publish persisted event asynchronously
    K->>N: BOOKING_CONFIRMED
    N->>N: Persist notification once per event ID
```

Concurrent requests for a flight acquire a pessimistic database row lock before checking or mutating its available seats. The reservation record and inventory adjustment commit together. A repeated reservation request with the same booking UUID cannot deduct the seats twice.

Booking and flight services have separate transactions. The booking service therefore persists the intent before calling the flight service. Timeouts do not prove that the flight service failed to commit; such requests remain pending and are retried through reconciliation. Cancellation uses a durable release marker so a delayed reservation cannot recreate a cancelled reservation.

### 2. Booking lifecycle

```mermaid
stateDiagram-v2
    [*] --> PENDING
    PENDING --> CONFIRMED: Reservation verified
    PENDING --> REJECTED: Safe rejection
    PENDING --> CANCEL_PENDING: Cancellation requested
    CONFIRMED --> CANCEL_PENDING: Cancellation requested
    CANCEL_PENDING --> CANCELLED: Release verified
```

Pending creation and cancellation responses use HTTP 202. Confirmed creations and completed cancellations use HTTP 200. Definitive rejected creations use HTTP 409. The React interface polls pending bookings.

### 3. Event delivery

Booking status changes and outbox inserts occur within the same PostgreSQL transaction. A scheduled publisher selects unpublished outbox rows using `FOR UPDATE SKIP LOCKED`, publishes to Kafka with the booking UUID as the message key, and records publication after broker acknowledgement.

The resulting delivery model is **at least once**, not globally exactly once: a process can crash after Kafka acknowledges a message but before PostgreSQL records publication. Notification records have unique event IDs and insert using `ON CONFLICT DO NOTHING`. The consumer therefore tolerates redelivery; invalid messages can be sent to the dead-letter topic.

Topics:
- `booking.events.v1`
- `booking.events.v1.DLT`

Notifications are stored in the notification database; this edition does not send actual emails or SMS.

### 4. Caching and resilience

- Flight-detail reads use Redis cache-aside with a configurable TTL.
- Inventory-related writes evict affected cache entries after successful transaction commit.
- Redis failures fall back to PostgreSQL. Cached availability can be briefly stale, but booking validation always uses the authoritative database under a lock.
- Booking-to-flight REST calls use bounded timeouts and a circuit breaker. Pending workflows are reconciled rather than translated into unsafe successes or failures.

### 5. Authentication and authorization

The authentication service signs JWTs with an RSA private key. Resource services validate token signatures using the public JWKS endpoint, plus issuer and audience checks. USER and ADMIN roles restrict operations; booking ownership is checked using the authenticated user ID. Public registration always assigns USER. Refresh tokens are hashed before storage and rotate on use.

The booking service uses a separate internal credential for inventory reservation endpoints. The gateway exposes public APIs only, not internal inventory endpoints. Local secrets and RSA keys are generated outside version control. The React app keeps tokens in memory, so a page reload requires signing in again.

## Quick start — Docker Compose

Requirements: Git, Docker Engine with Compose v2, Bash and OpenSSL. A machine with at least 8 GB RAM is recommended; avoid running Compose and kind deployments simultaneously on a resource-constrained laptop.

```bash
git clone https://github.com/kuldipsolanki46/airline-booking-microservices.git
cd airline-booking-microservices
git switch feature/microservices-foundation

bash scripts/setup-microservices.sh

docker compose --env-file .env.microservices \
    -f compose.microservices.yaml up -d --build
```

The setup script generates database passwords, the internal service credential and RSA key pair. It preserves existing credentials. Do not commit the generated `.env.microservices` or private key files.

PostgreSQL initializes the four service databases, Flyway applies each service's migrations, and the Kafka initialization job creates the topics. Wait for services to become healthy and register with Eureka.

```bash
docker compose --env-file .env.microservices \
    -f compose.microservices.yaml ps

curl -fsS http://localhost:8080/actuator/health
curl -fsS http://localhost:8080/api/v1/flights
```

Open **http://localhost:8080**. The initial database is empty: register an account, promote a dedicated local test user to administrator, and create flights before making bookings.

### Create a local demo administrator

Register the intended admin through the UI first. Run this only against your own local demo database:

```bash
docker compose --env-file .env.microservices \
    -f compose.microservices.yaml exec postgres \
    psql -U postgres -d auth_db \
    -c "UPDATE users SET role='ADMIN' WHERE email='admin@example.com';"
```

Sign out and sign back in to obtain a token with the new role. Create future-dated flights in the admin dashboard, then use a separate customer account to reserve seats.

### Stop the stack

```bash
docker compose --env-file .env.microservices \
    -f compose.microservices.yaml down
```

Named volumes preserve PostgreSQL and Kafka data. Do not add `-v` unless you intentionally want to delete local data.

## Kubernetes — kind local deployment

Requirements: Docker, kind, kubectl, Python 3, Bash and OpenSSL. Use a dedicated local cluster. Stop the Compose stack before running the Kubernetes workload if memory or port conflicts are a concern.

Build images and generate local credentials:

```bash
bash scripts/setup-microservices.sh

docker compose --env-file .env.microservices \
    -f compose.microservices.yaml build

docker pull postgres:16-alpine
docker pull redis:7-alpine
docker pull apache/kafka:4.1.2

kind create cluster --name aero
kubectl apply -f k8s/namespace.yaml
```

If a cluster named `aero` already exists, reuse it and skip creation. Confirm `kubectl config current-context` is `kind-aero` before applying manifests.

```bash
kubectl -n aero create secret generic aero-credentials \
    --from-env-file=.env.microservices \
    --dry-run=client -o yaml | kubectl apply --server-side -f -

kubectl -n aero create secret generic auth-rsa-keys \
    --from-file=private.pem=auth-service/keys/docker/private.pem \
    --from-file=public.pem=auth-service/keys/docker/public.pem \
    --dry-run=client -o yaml | kubectl apply --server-side -f -

kubectl -n aero create configmap postgres-init \
    --from-file=01-init.sh=docker/postgres/init-microservices.sh \
    --dry-run=client -o yaml | kubectl apply -f -

kind load docker-image postgres:16-alpine redis:7-alpine \
    apache/kafka:4.1.2 --name aero

for service in config-server discovery-server auth-service flight-service \
    booking-service notification-service api-gateway; do
    kind load docker-image "aero-microservices-${service}:latest" --name aero
done
```

Deploy infrastructure and initialize topics:

```bash
kubectl apply -f k8s/infrastructure.yaml
kubectl -n aero rollout status statefulset/postgres --timeout=180s
kubectl -n aero rollout status statefulset/kafka --timeout=180s
kubectl -n aero rollout status deployment/redis --timeout=180s

kubectl apply -f k8s/kafka-topics.yaml
kubectl -n aero wait --for=condition=complete job/kafka-topics-init --timeout=300s
```

Deploy the application:

```bash
kubectl apply -f k8s/config-server.yaml
kubectl -n aero rollout status deployment/config-server --timeout=180s

python3 k8s/generate-apps.py > k8s/applications.json
kubectl apply -f k8s/applications.json

kubectl -n aero get pods
kubectl -n aero get pvc
kubectl -n aero rollout status deployment/api-gateway --timeout=180s
kubectl -n aero port-forward svc/api-gateway 8080:8080
```

Visit http://localhost:8080. Initial requests may return HTTP 503 until Eureka registration and discovery converge. PostgreSQL and Kafka run as StatefulSets with persistent volume claims; Redis and the applications run as Deployments. Use the generated application manifest rather than applying both it and individual service manifests.

For an administrator in the Kubernetes demo, register via the UI and run:

```bash
kubectl exec -n aero postgres-0 -- psql -U postgres -d auth_db \
    -c "UPDATE users SET role='ADMIN' WHERE email='admin@example.com';"
```

Verify the notification pipeline after a customer booking:

```bash
kubectl exec -n aero postgres-0 -- psql -U postgres -d notification_db \
    -P pager=off \
    -c "SELECT booking_id, event_type, message FROM notifications ORDER BY created_at DESC;"
```

Kubernetes validation performed locally includes pod replacement, manual Flight Service scaling from one to two replicas, persistent volume binding, and an end-to-end booking confirmation persisted by the notification service. This is a local demonstration, not proof of a production high-availability deployment.

## API reference

All public paths are relative to the API Gateway at `http://localhost:8080/api/v1`.

| Method | Endpoint | Authorization |
|---|---|---|
| POST | `/auth/register` | Public |
| POST | `/auth/login` | Public |
| POST | `/auth/refresh` | Refresh token |
| POST | `/auth/logout` | Refresh token |
| GET | `/auth/me` | Bearer token |
| GET | `/flights` | Public |
| GET | `/flights/{id}` | Public |
| GET | `/flights/search?source=Delhi&destination=Mumbai` | Public |
| GET | `/flights/search/availableSeats?availableSeats=2` | Public |
| GET | `/flights/{id}/availableSeats` | Public |
| POST | `/flights` | ADMIN |
| PUT | `/flights/{id}` | ADMIN |
| DELETE | `/flights/{id}` | ADMIN |
| POST | `/bookings` | Authenticated USER/ADMIN |
| GET | `/bookings` | Own bookings |
| GET | `/bookings/{id}` | Owner |
| DELETE | `/bookings/{id}` | Owner |

Flight listings support `page`, `size`, `sortBy` and `sortDir`. Booking creation requires an `Idempotency-Key` UUID header and a body such as `{"flightId":1,"seatCount":2}`. Reuse the same key and request body for retries of the same operation. Use a new key for a different booking. Internal reservation and release endpoints are intentionally not listed as public APIs.

## Frontend development

The production React build is served as static HTML, JS and CSS by the API Gateway. There is no separate Node.js runtime container.

For development, run the gateway on port 8080 and use Node.js 22:

```bash
cd frontend
npm ci
npm run dev
```

Open http://localhost:5173. Vite proxies API requests to the gateway.

To rebuild production assets after editing React:

```bash
cd frontend
npm ci
npm run build
cd ..
```

Replace the gateway's generated asset directory and copy the new build:

```bash
rm -rf api-gateway/src/main/resources/static/assets
cp -a frontend/dist/. api-gateway/src/main/resources/static/
```

Rebuild the gateway image afterward. The committed frontend build must match the source; frontend CI detects drift. Do not commit `node_modules/` or `frontend/dist/`. The source and generated gateway assets are committed.

## Tests and CI

Run the Java suite with Java 21 and a working Docker engine (Testcontainers):

```bash
./mvnw -B -ntp clean verify \
    -Dspring.cloud.config.enabled=false \
    -Deureka.client.enabled=false
```

The repository contains unit and integration coverage for authentication, flight controllers and persistence, seat reservations, booking cancellation and the flight-call circuit breaker, plus the legacy monolith tests.

GitHub Actions runs the Maven verification workflow, uploads test reports, and builds the React frontend to verify the generated gateway assets. See the [CI runs](https://github.com/kuldipsolanki46/airline-booking-microservices/actions) for the latest status.

## Repository layout

```text
.
├── api-gateway/             # Public gateway and compiled React assets
├── auth-service/            # Identity and tokens
├── flight-service/          # Flight inventory and reservations
├── booking-service/         # Booking lifecycle, reconciliation, outbox
├── notification-service/    # Kafka consumer
├── discovery-server/        # Eureka
├── config-server/           # Spring Cloud Config
├── frontend/                # React source and dependency lockfile
├── legacy-monolith/          # Original Spring Boot application
├── docker/postgres/         # Database initialization
├── scripts/                 # Local secret and RSA setup
├── k8s/                     # kind manifests and manifest generator
├── compose.microservices.yaml
├── Dockerfile.microservice
├── .github/workflows/ci.yaml
└── pom.xml                  # Multi-module Maven parent
```

## Limitations and trade-offs

- The public Render/Neon deployment is the monolith, not the microservices cluster.
- The local Kafka broker, PostgreSQL instance and service replicas are not configured for production high availability.
- Local service communication uses a private network with HTTP/basic service credentials; a public production deployment needs TLS, hardened secret management and network policies.
- Cross-service operations are eventually consistent. Reconciliation and idempotency avoid unsafe retries but do not provide a distributed ACID transaction.
- Outbox polling and cache TTL involve latency and throughput trade-offs. Redis is an optimization, not the source of truth.
- Notification persistence is implemented; external email/SMS, payment processing, and real airline integrations are out of scope.
- The architecture page describes system design rather than displaying live telemetry. CI is build/test automation, not automated cloud deployment.

## Author

**Kuldip Solanki** — B.Tech Computer Science & Engineering, IIIT Vadodara.

[GitHub profile](https://github.com/kuldipsolanki46) · [Project repository](https://github.com/kuldipsolanki46/airline-booking-microservices)
