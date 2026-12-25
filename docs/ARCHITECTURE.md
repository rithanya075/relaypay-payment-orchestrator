# RelayPay — Adaptive Multi-Provider Payment Orchestration & Recovery Platform

## Architecture & System Design Specification

> **Safety Notice:** This platform integrates exclusively with three **simulated** payment provider adapters (`NOVA_PAY`, `VELTRIX`, `KINETIX`). No real payment networks, card numbers, bank accounts, or real funds are ever processed.

---

## 1. Requirements Analysis

### 1.1 Functional Requirements (FR)
| ID | Requirement | Priority | Acceptance Criteria |
|----|-------------|----------|---------------------|
| FR-01 | **Payment Initiation & Lifecycle Management** | P0 | Create, authorize/capture, query, list, and cancel simulated payments with strict state transitions (`PENDING` → `PROCESSING` → `SUCCEEDED` / `FAILED` / `RECOVERING` / `RECOVERED` / `CANCELLED`). |
| FR-02 | **Independent Payment Provider Adapters** | P0 | Decoupled Strategy + Adapter interface supporting 3 simulated providers with distinct latency baselines, success profiles, fee structures, currency strengths, and injectable failure modes. |
| FR-03 | **Intelligent Adaptive Routing** | P0 | Dynamic weighted scoring model computing a real-time score per healthy provider from **success rate**, **latency (EWMA)**, **health status**, **transaction fee**, and **currency affinity**; supports `ADAPTIVE`, `PRIORITY`, `LOWEST_LATENCY`, `LOWEST_COST`, and `ROUND_ROBIN` strategies. |
| FR-04 | **Provider Health Monitoring** | P0 | Continuous scheduled health probes + passive sliding-window telemetry aggregating success rate, error rate, average/P95 latency, consecutive failures, and uptime score in Redis & PostgreSQL. |
| FR-05 | **Retry with Exponential Backoff & Jitter** | P0 | Configurable retry policy (`baseDelayMs * 2^attempt + fullJitter`) for transient failures (`TIMEOUT`, `HTTP_5XX`, `NETWORK_ERROR`), never retrying non-retryable declines (`INSUFFICIENT_FUNDS`, `INVALID_CARD`, `FRAUD_BLOCK`). |
| FR-06 | **Circuit Breaker for Failing Providers** | P0 | Per-provider state machine (`CLOSED` → `OPEN` → `HALF_OPEN` → `CLOSED`) with configurable failure threshold, cooldown window, and half-open probe count, plus manual override controls (`FORCE_OPEN`, `FORCE_CLOSE`, `RESET`). |
| FR-07 | **Two-Tier Idempotency** | P0 | `Idempotency-Key` enforced via Redis fast-lock (`SET NX EX`) + PostgreSQL unique constraint with SHA-256 request fingerprint verification (`409 Conflict` if reused with a different payload; cached response returned with `X-Idempotent-Replay: true` if identical). |
| FR-08 | **Status Tracking & Recovery Queue** | P0 | Every payment attempt is recorded immutably with routing score snapshot, error code, latency, and backoff delay. Exhausted/transiently stuck payments enter a `recovery_jobs` queue with scheduled auto-retry, provider failover, and manual one-click recovery. |
| FR-09 | **Monitoring Dashboard & Analytics** | P1 | Real-time React dashboard with executive KPIs, volume/success trend charts, P50/P95/P99 latency breakdown, routing distribution, failover revenue saved, error taxonomy, circuit breaker controls, chaos fault injection, and an interactive API/idempotency playground. |

### 1.2 Non-Functional Requirements (NFR)
- **Latency Overhead:** Orchestration routing + idempotency lookup adds `< 25 ms` overhead (p95) excluding downstream provider execution.
- **Availability & Resilience:** Complete failure of up to 2 of 3 providers must not halt checkout; traffic automatically drains to the remaining healthy provider(s).
- **Consistency & Exactly-Once Semantics:** Strict database uniqueness on `(merchant_id, idempotency_key)` + distributed Redis lock ensures zero duplicate charges under concurrent client retries.
- **Observability:** Correlation ID (`X-Correlation-Id`), structured audit logs, immutable attempt ledger, real-time score snapshots, and Prometheus-ready Spring Boot Actuator metrics.
- **Extensibility:** Adding a 4th real or simulated provider requires only implementing `PaymentProviderAdapter` and inserting one `payment_providers` row—zero routing engine modifications.
- **Scalability:** Stateless Spring Boot API instances backed by shared PostgreSQL (source of truth) and Redis (ephemeral locks, sliding-window telemetry, circuit state, rate limiting).

---

## 2. Scalable System Architecture

### 2.1 High-Level Architecture

```mermaid
flowchart LR
    M["Merchant Client / React Console"] -->|HTTPS + API Key + Idempotency-Key| GW["API Layer\n(Security, Rate Limit, Correlation ID)"]

    subgraph Core["Spring Boot 3.4 Orchestration Engine (Java 21)"]
        GW --> IDEM["Idempotency Service\n(Two-Tier Lock + Fingerprint)"]
        IDEM --> ORCH["Payment Orchestration Service"]
        ORCH --> ROUTE["Adaptive Routing Engine\n(Weighted EWMA Scorer)"]
        ORCH --> CB["Circuit Breaker\n& Retry Engine"]
        ORCH --> REG["Provider Adapter Registry"]
        ORCH --> REC["Recovery Scheduler\n& Dead-Letter Queue"]
        MON["Provider Health Monitor\n(Active Probe + Passive Metrics)"] --> ROUTE
        MON --> CB
        ANA["Analytics Service"]
    end

    subgraph Adapters["Independent Simulated Providers"]
        P1["NovaPay Adapter\n(Stripe-Sim)"]
        P2["Veltrix Adapter\n(Adyen-Sim)"]
        P3["Kinetix Adapter\n(Razorpay-Sim)"]
    end

    REG --> P1
    REG --> P2
    REG --> P3

    IDEM --> REDIS[("Redis 7\nLocks, Telemetry,\nCircuit State, Rate Limit")]
    CB --> REDIS
    ROUTE --> REDIS
    ORCH --> PG[("PostgreSQL 16\nTransactions, Attempts,\nRecovery Jobs, Metrics, Audit")]
    REC --> PG
    MON --> PG
    ANA --> PG
```

### 2.2 Payment Execution & Failover Sequence

```mermaid
sequenceDiagram
    actor Client as Merchant / Dashboard
    participant API as PaymentController
    participant Idem as IdempotencyService (Redis+PG)
    participant Orch as PaymentOrchestrationService
    participant Route as AdaptiveRoutingEngine
    participant CB as CircuitBreakerService
    participant P1 as Provider 1 (NovaPay)
    participant P2 as Provider 2 (Veltrix)
    participant DB as PostgreSQL

    Client->>API: POST /api/v1/payments (Idempotency-Key)
    API->>Idem: acquireLock(merchantId, key, requestHash)
    alt Exact replay found
        Idem-->>API: Cached PaymentResponse (X-Idempotent-Replay: true)
        API-->>Client: 200 OK (same payment)
    else Key reused with different payload
        Idem-->>API: Fingerprint mismatch
        API-->>Client: 409 Conflict
    else New request
        Idem-->>Orch: Lock acquired
        Orch->>DB: Save transaction (PENDING)
        Orch->>Route: rankProviders(amount, currency, strategy)
        Route-->>Orch: Ranked list [NovaPay: 0.91, Veltrix: 0.86, Kinetix: 0.78]
        Orch->>CB: allowRequest(NOVA_PAY)
        CB-->>Orch: ALLOWED (CLOSED)
        Orch->>P1: charge(req)
        P1-->>Orch: TIMEOUT (retryable)
        Orch->>DB: Insert attempt #1 (TIMEOUT, latency, score)
        Orch->>CB: recordFailure(NOVA_PAY)
        Note over Orch: Exponential backoff + jitter, failover to next ranked provider
        Orch->>CB: allowRequest(VELTRIX)
        CB-->>Orch: ALLOWED (CLOSED)
        Orch->>P2: charge(req)
        P2-->>Orch: SUCCEEDED (providerRef)
        Orch->>DB: Insert attempt #2 (SUCCEEDED), mark tx SUCCEEDED (recovered via failover)
        Orch->>CB: recordSuccess(VELTRIX)
        Orch->>Idem: storeResponse(key, response)
        API-->>Client: 201 Created (transaction + attempt trace)
    end
```

---

## 3. Component Breakdown

| Component | Responsibility | Design Pattern |
|-----------|----------------|----------------|
| **API & Security Filter** | Extracts/verifies `X-API-Key`, assigns `X-Correlation-Id`, enforces token-bucket rate limiting, validates DTOs, maps exceptions to RFC-7807-style error responses. | Chain of Responsibility / Filter |
| **Idempotency Service** | Prevents duplicate charges via Redis lock (`SET NX EX`) + PostgreSQL unique constraint. Compares SHA-256 hash of canonical request body (`amount`, `currency`, `customerRef`, `paymentMethod`). | Double-Checked Lock / Idempotent Receiver |
| **Adaptive Routing Engine** | Computes normalized composite score `S(p) ∈ [0,1]` using configurable weights:<br>`S = w_sr * SuccessRate + w_lat * LatencyScore + w_h * HealthScore + w_cost * CostScore + w_aff * CurrencyAffinity`.<br>Excludes providers with `OPEN` circuits or disabled flags; supports manual pinning & fallback ordering. | Strategy Pattern |
| **Circuit Breaker Service** | Tracks per-provider failure rate and consecutive failures. Trips `CLOSED → OPEN` on threshold breach, transitions `OPEN → HALF_OPEN` after cooldown, allows limited probe traffic, recovers `HALF_OPEN → CLOSED` on consecutive successes. | State Pattern |
| **Retry Policy Engine** | Distinguishes transient errors (`TIMEOUT`, `PROVIDER_5XX`, `NETWORK_ERROR`, `RATE_LIMITED`) from terminal business declines (`INSUFFICIENT_FUNDS`, `CARD_EXPIRED`, `FRAUD_DETECTED`). Calculates exponential backoff with full jitter. | Policy / Decorator |
| **Provider Adapter Registry** | Holds independent `PaymentProviderAdapter` beans (`NovaPay`, `Veltrix`, `Kinetix`). Supports live **chaos fault injection** (forced latency, error rate, timeout rate, downtime) for reproducible demos and resilience testing. | Adapter + Registry |
| **Provider Health Monitor** | Periodically probes every provider's health endpoint (`@Scheduled`), computes EWMA latency & rolling success rates, persists time-series snapshots to `provider_health_metrics`, and emits status transitions to audit logs. | Observer / Health Check |
| **Recovery Scheduler** | Scans `recovery_jobs` where `status = 'PENDING'` and `next_retry_at <= NOW()`. Re-attempts via the highest-scored healthy provider, marks exhausted jobs as `DEAD_LETTER`, and exposes manual retry / failover APIs. | Transactional Outbox / Retry Queue |
| **Traffic Simulator** | Generates controlled bursts of realistic payments (multi-currency, variable amounts) so evaluators can watch adaptive routing automatically shift traffic away from a degraded provider in real time. | Built-in Load Harness |
| **React Operations Console** | Stitch-grade executive light-surface fintech UI built with React 19, Vite, TypeScript, Vanilla CSS design tokens, Recharts, and Lucide icons. Provides 7 interactive views synced live with Spring Boot. | SPA / Component Architecture |

---

## 4. Database Schema Design (PostgreSQL 16)

### 4.1 Entity-Relationship Diagram

```mermaid
erDiagram
    MERCHANTS ||--o{ PAYMENT_TRANSACTIONS : initiates
    MERCHANTS ||--o{ IDEMPOTENCY_RECORDS : scopes
    PAYMENT_PROVIDERS ||--o{ PAYMENT_ATTEMPTS : processes
    PAYMENT_PROVIDERS ||--o{ PROVIDER_HEALTH_METRICS : records
    PAYMENT_TRANSACTIONS ||--o{ PAYMENT_ATTEMPTS : contains
    PAYMENT_TRANSACTIONS ||--o| RECOVERY_JOBS : schedules
    PAYMENT_TRANSACTIONS ||--o{ AUDIT_LOGS : logs

    MERCHANTS {
        uuid id PK
        varchar name
        varchar api_key_hash UK
        varchar webhook_url
        varchar status
        timestamp created_at
    }
    PAYMENT_PROVIDERS {
        uuid id PK
        varchar code UK
        varchar display_name
        varchar region
        boolean enabled
        int priority_order
        decimal fee_percentage
        int fixed_fee_cents
        varchar supported_currencies
        varchar circuit_state
        varchar health_status
        int consecutive_failures
        int consecutive_successes
        double ewma_latency_ms
        double rolling_success_rate
        timestamp circuit_opened_at
    }
    PAYMENT_TRANSACTIONS {
        uuid id PK
        uuid merchant_id FK
        varchar idempotency_key
        varchar order_reference
        bigint amount_cents
        varchar currency
        varchar status
        varchar payment_method
        varchar customer_email_masked
        varchar selected_provider_code
        varchar provider_reference
        varchar routing_strategy
        boolean failover_used
        int attempt_count
        bigint processing_time_ms
        varchar failure_code
        text failure_message
        timestamp created_at
        timestamp updated_at
    }
    PAYMENT_ATTEMPTS {
        uuid id PK
        uuid transaction_id FK
        int attempt_number
        varchar provider_code
        varchar status
        varchar error_code
        text error_message
        boolean retryable
        bigint latency_ms
        bigint backoff_delay_ms
        double routing_score
        varchar routing_reason
        varchar provider_reference
        timestamp attempted_at
    }
    IDEMPOTENCY_RECORDS {
        uuid id PK
        uuid merchant_id FK
        varchar idempotency_key
        varchar request_hash
        uuid transaction_id
        int response_status
        text response_body
        timestamp expires_at
        timestamp created_at
    }
    ROUTING_RULES {
        uuid id PK
        varchar name
        varchar strategy
        double weight_success_rate
        double weight_latency
        double weight_health
        double weight_cost
        double weight_affinity
        int max_retries
        bigint base_backoff_ms
        bigint max_backoff_ms
        int cb_failure_threshold
        int cb_open_duration_sec
        int cb_half_open_probes
        boolean active
        timestamp updated_at
    }
    PROVIDER_HEALTH_METRICS {
        uuid id PK
        varchar provider_code
        varchar health_status
        varchar circuit_state
        double success_rate
        double avg_latency_ms
        double p95_latency_ms
        int sample_count
        int error_count
        timestamp recorded_at
    }
    RECOVERY_JOBS {
        uuid id PK
        uuid transaction_id FK
        varchar status
        int retry_count
        int max_retries
        varchar last_provider_code
        varchar last_error_code
        timestamp next_retry_at
        text resolution_note
        timestamp created_at
        timestamp updated_at
    }
    AUDIT_LOGS {
        uuid id PK
        varchar entity_type
        varchar entity_id
        varchar action
        varchar actor
        text details
        varchar correlation_id
        timestamp created_at
    }
```

### 4.2 Key Indexes & Integrity Constraints
- `UNIQUE (merchant_id, idempotency_key)` on `payment_transactions` and `idempotency_records` — guarantees hard DB-level duplicate prevention even if Redis restarts.
- `INDEX idx_tx_status_created ON payment_transactions (status, created_at DESC)` — fast filtered ledger and dashboard pagination.
- `INDEX idx_tx_provider_created ON payment_transactions (selected_provider_code, created_at DESC)` — fast provider analytics.
- `INDEX idx_attempts_tx ON payment_attempts (transaction_id, attempt_number)` — instant drill-down timeline.
- `INDEX idx_recovery_due ON recovery_jobs (status, next_retry_at)` — efficient scheduler polling.
- `INDEX idx_metrics_provider_ts ON provider_health_metrics (provider_code, recorded_at DESC)` — low-latency time-series charts.

---

## 5. REST API Specification

Base URL: `/api/v1`

| Method | Endpoint | Purpose | Key Headers / Query |
|--------|----------|---------|---------------------|
| `POST` | `/payments` | Initiate payment with adaptive routing, failover & idempotency | `Idempotency-Key` (optional/recommended), `X-API-Key` |
| `GET` | `/payments` | Paginated, filtered transaction ledger | `status`, `provider`, `currency`, `failoverOnly`, `search`, `page`, `size` |
| `GET` | `/payments/{id}` | Detailed transaction with immutable attempt timeline & routing scores | — |
| `POST` | `/payments/{id}/recover` | Manually trigger recovery/failover for a failed or recovering transaction | Optional `preferredProvider` |
| `POST` | `/payments/{id}/cancel` | Cancel a `PENDING` or `RECOVERING` transaction | — |
| `GET` | `/providers` | List all providers with health, circuit state, EWMA latency, success rate & chaos config | — |
| `GET` | `/providers/{code}/metrics` | Time-series health & latency metrics for a provider | `limit` |
| `POST` | `/providers/{code}/health-check` | Trigger an immediate active health probe | — |
| `PATCH` | `/providers/{code}` | Enable/disable provider, adjust priority or fee | Body JSON |
| `POST` | `/providers/{code}/circuit` | Circuit breaker manual control (`OPEN`, `CLOSE`, `HALF_OPEN`, `RESET`) | Body JSON |
| `PUT` | `/providers/{code}/chaos` | Configure fault injection (latency, failure rate, timeout rate, outage) | Body JSON |
| `GET` | `/routing/config` | Fetch active adaptive routing rule, weights, retry & circuit breaker thresholds | — |
| `PUT` | `/routing/config` | Update strategy, scoring weights, retry backoff, and circuit breaker policy | Body JSON |
| `POST` | `/routing/simulate` | Dry-run scoring matrix for a hypothetical payment (amount, currency, strategy) | Body JSON |
| `GET` | `/recovery/jobs` | List recovery queue (`PENDING`, `PROCESSING`, `SUCCEEDED`, `DEAD_LETTER`) | `status` |
| `POST` | `/recovery/jobs/{id}/retry` | Retry a single recovery job immediately | Optional `preferredProvider` |
| `POST` | `/recovery/process-due` | Run the recovery worker immediately against due jobs | — |
| `GET` | `/analytics/overview` | Executive KPIs, revenue recovered, failover saves, success rate, avg latency | `hours` |
| `GET` | `/analytics/trends` | Time-bucketed volume, success rate, and provider latency trends | `hours` |
| `GET` | `/analytics/errors` | Breakdown of error codes & retryable vs non-retryable ratio | — |
| `GET` | `/analytics/audit-logs` | Recent system/operator audit trail (circuit trips, routing updates, recoveries) | `limit` |
| `GET` | `/webhooks/events` | List recent HMAC-SHA256 signed simulated merchant webhook events | `limit` |
| `POST` | `/webhooks/verify` | Constant-time verification of a webhook payload against `X-RelayPay-Signature` | `{ payload, signature }` |
| `POST` | `/simulator/burst` | Fire a batch of simulated INR payments to demonstrate live failover & routing | `{ count, currency, minAmountCents, maxAmountCents }` |
| `GET` | `/health` | Platform readiness (DB, Redis/cache mode, default currency `INR`, locale `en-IN`, active provider count) | — |

### Standard Error Response
```json
{
  "timestamp": "2026-12-24T07:45:12.104Z",
  "status": 409,
  "error": "IDEMPOTENCY_CONFLICT",
  "message": "Idempotency key was already used with a different request payload.",
  "correlationId": "req-9f2c8b41",
  "path": "/api/v1/payments"
}
```

---

## 6. Phased Implementation Plan

| Phase | Scope | Deliverables |
|-------|-------|--------------|
| **Phase 1: Foundation** | Monorepo scaffold, Docker Compose (PostgreSQL 16 + Redis 7), Flyway DDL & seed migrations, Maven/Spring Boot 3.4 setup | Runnable infra + schema + dual `docker`/`local` profiles |
| **Phase 2: Provider Layer** | `PaymentProviderAdapter` SPI, 3 independent simulated providers (`NovaPay`, `Veltrix`, `Kinetix`), configurable chaos fault injector | Realistic latency/error simulation + health probe |
| **Phase 3: Resilience Core** | Observable Circuit Breaker state machine, Exponential Backoff + Jitter Retry Policy, Two-Tier Idempotency Service (Redis + PostgreSQL) | Zero-duplicate payments + automatic circuit tripping & recovery |
| **Phase 4: Orchestration & Recovery** | Adaptive Routing Engine (multi-factor weighted scoring), Payment Orchestration flow with failover, Health Monitor scheduler, Recovery Queue & Dead-Letter handling | End-to-end payment lifecycle + automatic/manual recovery |
| **Phase 5: REST APIs & Verification** | Full REST API suite, Analytics aggregation, Audit Logs, Traffic Simulator, unit & integration tests | Passing Maven test suite + verified live API endpoints |
| **Phase 6: Stitch-Grade React UI** | Design system (`index.css`), 7 interactive dashboard pages, Recharts telemetry, Transaction Drawer, Chaos Console, API/Idempotency Playground | Live verified UI connected to Spring Boot backend |

---

## 7. Security & Failure-Handling Requirements

### 7.1 Security Controls
- **No Sensitive Card Data (PCI Scope Reduction):** Only tokenized/masked payment method descriptors (`VISA •••• 4242`) are accepted; raw PAN/CVV fields are rejected.
- **API Key Protection:** Merchant API keys are stored as SHA-256 hashes (`api_key_hash`), never plaintext. `ApiKeyAuthFilter` enforces constant-time verification when `relaypay.security.enforce-api-key=true` (leaving `/api/v1/health` public).
- **Webhook Signing:** Outbound event payloads include an HMAC-SHA256 signature (`X-RelayPay-Signature: t=<epoch>,v1=<hex>`) generated by `WebhookEventService` and verifiable in constant time via `POST /api/v1/webhooks/verify`.
- **Currency Integrity (India / INR):** Default currency is `INR` (`en-IN` locale, paise minor units in `*Cents` fields for compatibility). Original transaction currency is strictly preserved through routing, retries, failover, and recovery. Existing non-INR PostgreSQL deployments are converted via explicit static reference rates in `V3__india_inr_currency_migration.sql`.
- **Input Validation & SQL Injection Prevention:** Strict Jakarta Bean Validation (`@NotNull`, `@Positive`, `@Pattern`, `@Size`) + parameterized JPA queries.
- **Rate Limiting:** Per-client token-bucket limiter returning `429 Too Many Requests` with `Retry-After` header.
- **CORS & Security Headers:** Strict allow-listed origins, `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, correlation ID propagation.
- **Idempotency Payload Binding:** Request fingerprint hashing prevents key-hijacking or accidental parameter tampering on retries.

### 7.2 Failure-Handling Matrix
| Failure Scenario | System Response |
|------------------|-----------------|
| **Provider timeout / slow spike** | Attempt times out after configured deadline → EWMA latency rises → routing score drops → automatic failover to next provider. |
| **Provider returns HTTP 5xx / outage** | Consecutive failure counter increments → Circuit trips `OPEN` at threshold → traffic instantly bypasses dead provider → enters `HALF_OPEN` after cooldown for safe probing. |
| **Client retries request (network drop)** | Same `Idempotency-Key` hits Redis/DB → returns exact original response with `X-Idempotent-Replay: true` (zero double-charge). |
| **All 3 providers transiently fail** | Transaction moves to `RECOVERING` → `recovery_jobs` row created with exponential backoff `next_retry_at` → scheduler retries automatically until `RECOVERED` or `DEAD_LETTER`. |
| **Terminal business decline** (e.g., `INSUFFICIENT_FUNDS`) | Marked non-retryable immediately → no pointless retries or failover spam → does **not** trip provider circuit breaker. |
| **Redis unavailable (local / outage)** | Graceful degradation to PostgreSQL unique constraint & in-process fallback state — payments remain safe and idempotent. |
| **Retry storm prevention** | Full jitter on exponential backoff + bounded `maxRetries` + strict circuit breaker short-circuiting. |
