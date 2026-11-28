# mendel-transactions-service

RESTful service for managing financial transactions, filtering by type, and computing transitive sums across parent-child hierarchies.

## Overview & Tech Stack

- **Language:** Java 21
- **Framework:** Spring Boot 4.2.0 (Spring Web, Bean Validation)
- **Build Tool:** Maven (with self-contained Maven Wrapper)
- **Testing:** JUnit 5 & Spring Boot MockMvc integration tests
- **API Documentation:** Springdoc OpenAPI (`swagger-ui`)
- **Containerization:** Docker (multi-stage build with Eclipse Temurin 21 Alpine)

## Architecture

The project follows a lightweight Clean Architecture with clear separation of concerns:

```text
com.mendel.transactions
├── domain
│   ├── model          # Immutable Transaction record with invariant checks
│   ├── repository     # TransactionRepository port (framework-agnostic)
│   └── exception      # Domain exceptions (InvalidTransactionException, TransactionNotFoundException)
├── application
│   └── service        # TransactionService (hierarchy validation, cycle detection, BFS sum)
└── infrastructure
    ├── persistence    # InMemoryTransactionRepository (HashMap + secondary indexes + RW lock)
    └── web            # TransactionController, DTOs, GlobalExceptionHandler
```

- **Domain (`domain`)** has zero Spring dependencies and defines the core model, invariants, and repository port.
- **Application (`application`)** orchestrates use cases (`createOrUpdateTransaction`, `getTransactionIdsByType`, `getTransitiveSum`) against the repository port.
- **Infrastructure (`infrastructure`)** provides the in-memory repository adapter and the RESTful HTTP layer.

## Design Decisions & Trade-offs

- **Secondary Indexes & Repository Concurrency:** `InMemoryTransactionRepository` maintains secondary indexes (`idsByType` and `childIdsByParentId`) alongside the primary store, coordinated by a `ReentrantReadWriteLock`. This enables $O(1)$ / $O(k)$ lookups without full scans while keeping the primary map and both indexes consistent on updates/reparenting.
- **Service-Level Read-Write Lock:** `TransactionService` uses a `ReentrantReadWriteLock` (`writeLock` on `createOrUpdateTransaction`, `readLock` around `getTransactionIdsByType` and the entire BFS traversal in `getTransitiveSum`). This guarantees consistent snapshots during concurrent reparenting without blocking concurrent readers. All state is in-memory and volatile across restarts.
- **Deterministic Ordering:** `GET /transactions/types/{type}` returns an ascending sorted `List<Long>` so responses are deterministic regardless of internal hash set iteration order.
- **Iterative BFS & Cycle Prevention:** `getTransitiveSum` traverses descendants using an iterative BFS (`ArrayDeque`) with a `visited` set safeguard to avoid `StackOverflowError` on deep hierarchies. `createOrUpdateTransaction` walks ancestors upward before saving to reject direct and indirect cycles.
- **Monetary Precision & Domain Assumptions:**
  - Amounts are stored and summed using `BigDecimal` to avoid IEEE-754 floating-point rounding drift, with scale bounded to `[-350, 350]` to prevent arithmetic overflow/DoS on extreme exponents.
  - Negative and zero amounts are allowed (e.g., refunds or adjustments).
  - `type` is case-sensitive and stored without automatic trimming (blank values are rejected).
  - Unknown JSON properties in request payloads are ignored by default.
- **HTTP Semantics & Contract Scope:**
  - `PUT /transactions/{transaction_id}` acts as an idempotent full replacement (*upsert* with client-supplied ID).
  - Additional read endpoints (`GET /transactions`, `GET /transactions/{id}`) were intentionally omitted to adhere strictly to the challenge specification.
  - Validation errors, non-existent `parent_id` references, and cyclic relationships return `400 Bad Request`; missing transactions return `404 Not Found`.

## How to Run & Test

### Local (Maven)

Run the full test suite (unit + integration):

```bash
./mvnw test
```

On Windows PowerShell:

```powershell
.\mvnw.cmd test
```

Start the service locally on port `8080`:

```bash
./mvnw spring-boot:run
```

### Docker

Build the multi-stage image:

```bash
docker build -t mendel-transactions-service .
```

> **Note:** The `Dockerfile` uses `-DskipTests` to keep container packaging fast, assuming the test suite has already been verified in a prior CI/local test step.

Run the container:

```bash
docker run --rm -p 8080:8080 mendel-transactions-service
```

### API Docs (Swagger UI)

Once running, interactive OpenAPI documentation is available at:

- Swagger UI: `http://localhost:8080/swagger-ui.html`
- OpenAPI JSON: `http://localhost:8080/v3/api-docs`

## API Examples (`curl`)

Create a root transaction (`id = 10`):

```bash
curl -X PUT http://localhost:8080/transactions/10 \
  -H "Content-Type: application/json" \
  -d '{"amount": 5000, "type": "cars"}'
# Response: {"status":"ok"}
```

Create child transactions (`id = 11` -> parent `10`, `id = 12` -> parent `11`):

```bash
curl -X PUT http://localhost:8080/transactions/11 \
  -H "Content-Type: application/json" \
  -d '{"amount": 10000, "type": "shopping", "parent_id": 10}'
# Response: {"status":"ok"}

curl -X PUT http://localhost:8080/transactions/12 \
  -H "Content-Type: application/json" \
  -d '{"amount": 5000, "type": "shopping", "parent_id": 11}'
# Response: {"status":"ok"}
```

Query transaction IDs by type:

```bash
curl http://localhost:8080/transactions/types/cars
# Response: [10]
```

Query transitive sum for transaction `10`:

```bash
curl http://localhost:8080/transactions/sum/10
# Response: {"sum":20000}
```
