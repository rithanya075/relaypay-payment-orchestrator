# RelayPay India — Adaptive Multi-Provider INR Payment Orchestration & Recovery Platform

[![RelayPay CI](https://github.com/rithanya075/relaypay-payment-orchestrator/actions/workflows/ci.yml/badge.svg)](https://github.com/rithanya075/relaypay-payment-orchestrator/actions/workflows/ci.yml)

### Live Deployment
- **Frontend Dashboard (Vercel):** https://relaypay-payment-orchestrator.vercel.app
- **Backend API (Render):** https://relaypay-backend-9139.onrender.com
- **Health Check:** https://relaypay-backend-9139.onrender.com/api/v1/health

> *Note: Hosted on Render's free tier — the first request after idle may take ~30–50 seconds to wake the backend.*

An India-focused (`INR` / `en-IN` / `₹`) software engineering project demonstrating an intelligent, resilient payment orchestration layer between merchants and multiple independent simulated payment providers.

> **Disclaimer:** All three payment providers (`NOVA_PAY`, `VELTRIX`, `KINETIX`) are **simulated adapters**. No real money, cards, bank accounts, UPI rails, or payment networks are connected.

---

## Key Capabilities

1. **INR-Native Payment Lifecycle** — Defaults to ISO `INR` (`en-IN` locale, `₹` formatting with Indian lakh/crore grouping) across APIs, DB seeds, and all 7 UI views. Minor currency units are stored as **paise** (`100 paise = ₹1.00`; existing column/JSON names `*Cents` are preserved for schema compatibility).
2. **Independent Simulated Provider Adapters (Strategy + Adapter Pattern)** — Three India-region decoupled adapters with realistic latency baselines, INR fee schedules, and live **chaos fault injection**:
   - `NOVA_PAY` (`StripeSimAdapter`) — Mumbai (`ap-south-1`), `2.00% + ₹3.00`, lowest baseline latency
   - `VELTRIX` (`AdyenSimAdapter`) — Hyderabad (`ap-south-2`), `1.85% + ₹2.50`, balanced reliability & fee
   - `KINETIX` (`RazorpaySimAdapter`) — Bengaluru, `1.50% + ₹2.00`, lowest transaction fee
3. **Adaptive Multi-Factor Routing Engine** — Dynamically scores healthy providers using weighted EWMA latency, rolling success rate, health status, transaction fee, and currency affinity (`ADAPTIVE`, `LOWEST_LATENCY`, `LOWEST_COST`, `PRIORITY`, `ROUND_ROBIN`), while preserving original transaction currency across retries, failover, and recovery.
4. **Provider Health Monitoring** — Scheduled active probes + passive sliding-window telemetry persisted in PostgreSQL/H2.
5. **Retry with Exponential Backoff & Full Jitter** — Differentiates retryable infrastructure faults (`GATEWAY_TIMEOUT`, `PROVIDER_502`, `RATE_LIMITED`, `PROVIDER_UNAVAILABLE`) from terminal business declines (`INSUFFICIENT_FUNDS`, `CARD_DECLINED`).
6. **Observable Circuit Breaker** — Per-provider state machine (`CLOSED` → `OPEN` → `HALF_OPEN` → `CLOSED`) with manual override controls (`Force OPEN`, `HALF_OPEN`, `CLOSE`, `RESET`).
7. **Two-Tier Idempotency** — Redis fast lock (`SET NX EX`) + durable database uniqueness constraint with SHA-256 request fingerprint check (`X-Idempotent-Replay: true` on exact replay, `409 Conflict` on mutated payload).
8. **Automated Recovery & Dead-Letter Queue** — Exhausted transient failures queue into `recovery_jobs` for scheduled retries, `DEAD_LETTER` tracking, and one-click manual recovery.
9. **Security & Signed Webhooks** — Strict CORS allow-list, optional `ApiKeyAuthFilter` (`X-API-Key` verified with SHA-256 + constant-time comparison when `relaypay.security.enforce-api-key=true`), masked PII, and simulated HMAC-SHA256 webhook event signing (`t=<epoch>,v1=<hex>` via `/api/v1/webhooks/events` & `/api/v1/webhooks/verify`).
10. **Executive Monitoring Dashboard (React + Vite + Recharts)** — 7 interactive views: Overview, Transactions Ledger + Trace Drawer, Providers & Chaos Lab, Routing Engine Simulator, Recovery Queue, Analytics & Audit, and API/Idempotency Playground.

---

## Financial Data & Currency Conversion Rule

- Fresh databases (`local` H2 via `DataInitializer` and fresh PostgreSQL via `V2__seed_data.sql`) seed realistic **INR-denominated** sample transactions (₹499 – ₹49,999 across UPI, RuPay, VISA, Mastercard, and NetBanking).
- Existing PostgreSQL deployments are upgraded via `V3__india_inr_currency_migration.sql`, which converts non-INR amounts using explicit static demo reference rates (never blind relabeling):
  - `USD → INR`: `84.00`
  - `EUR → INR`: `91.00`
  - `GBP → INR`: `106.00`
  - `SGD → INR`: `62.50`
  - `CAD → INR`: `60.00`

---

## Tech Stack

- **Backend:** Java 21, Spring Boot 3.4.2, Spring Data JPA, Flyway, Bean Validation, Actuator
- **Database & Cache:** PostgreSQL 16 (Docker profile), H2 PostgreSQL mode (local zero-dep profile), Redis 7
- **Frontend:** React 18, TypeScript, Vite 6, Vanilla CSS Design System, Recharts, Lucide Icons
- **Quality & Ops:** JUnit 5, MockMvc, GitHub Actions CI, Docker & Docker Compose

---

## Quick Start

### Option 1: Docker Compose (PostgreSQL 16 + Redis 7 + Spring Boot + Nginx/React)
```bash
docker compose up --build
```
- Frontend Dashboard: http://localhost:3000
- Backend REST API: http://localhost:8080/api/v1/health

### Option 2: Fast Local Mode (Zero external database required)
```bash
# Terminal 1 — Backend (embedded H2 in PostgreSQL mode + in-memory lock store)
cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=local

# Terminal 2 — Frontend (proxies /api -> localhost:8080)
cd frontend
npm install
npm run dev
```
- Frontend Dashboard: http://localhost:5173
- H2 Console: http://localhost:8080/h2-console (JDBC URL: `jdbc:h2:mem:relaypay`)

### Enabling API Key Enforcement
Set `RELAYPAY_ENFORCE_API_KEY=true` and pass `X-API-Key: rp_live_demo_merchant_key_2026` (override via `RELAYPAY_DEMO_API_KEY`). `/api/v1/health` remains public for readiness checks.

---

## Testing & Benchmarking

```bash
# Backend unit, concurrency, resilience & integration suite
cd backend
mvn test

# Frontend TypeScript check & production build
cd frontend
npm run build

# Repeatable INR payment benchmark (PowerShell)
./scripts/benchmark.ps1 -Requests 40
```

Test suites cover:
- `CurrencyUtilsTest` — INR defaults, ISO 4217 validation, exact Indian lakh/crore `₹` formatting
- `AdaptiveRoutingEngineTest` — weighted scoring, circuit exclusion, `LOWEST_COST` INR fee ranking, default-to-INR
- `CircuitBreakerServiceTest` — `CLOSED → OPEN → HALF_OPEN → CLOSED`, probe failure re-open, manual overrides
- `RetryPolicyTest` — bounded exponential backoff with jitter
- `IdempotencyConcurrencyTest` — 8-thread simultaneous race proving only 1 transaction is created
- `RecoveryServiceTest` — `DEAD_LETTER` exhaustion & scheduled recovery preserving `INR`
- `ApiKeyAuthAndWebhookTest` — constant-time `X-API-Key` filter & HMAC-SHA256 webhook tamper detection
- `RelayPayIntegrationTest` — end-to-end idempotency, failover, business declines, INR defaults, and cross-currency preservation

---

## Recommended Demo Script (Evaluation / Interviews)

1. **Overview Dashboard:** Highlight `₹` volume formatted with Indian grouping, failover revenue saved, adaptive traffic split, and live seeded INR payments.
2. **Idempotency Proof:** Open **API Playground** → **Send Payment** (`201 Created`, `X-Idempotent-Replay: false`) → **Replay Exact Key** (`200 OK`, `X-Idempotent-Replay: true`) → **Mutate Amount (+₹500) + Same Key** (`409 Conflict`).
3. **Adaptive Failover & Circuit Breaker:** Open **Providers & Chaos** → enable **Outage (503)** on **NovaPay** → **Test Failover Burst** → inspect a `Failover` row in **Transactions** to trace `NOVA_PAY` failing and traffic rescuing via `VELTRIX` or `KINETIX`.
4. **Business Decline Correctness:** Click **New Payment** → toggle **Simulate issuer decline** (`INSUFFICIENT_FUNDS`) → confirm 1 attempt only, no failover, and provider health untouched.
5. **Routing Policy Tuning:** Open **Routing Engine** → switch to `LOWEST_COST` → click **Simulate Decision** → watch `KINETIX` (`1.50% + ₹2`) jump to `#1`.
6. **Signed Webhooks:** Query `GET http://localhost:8080/api/v1/webhooks/events` to inspect `X-RelayPay-Signature` (`t=...,v1=...`) payloads and verify via `POST /api/v1/webhooks/verify`.
7. **Recovery Queue:** Open **Recovery Queue** → inspect scheduled and `DEAD_LETTER` jobs → click **Recover** to retry through a healthy provider.

---

## Known Limitations & Production Next Steps

- Chaos configs and recent webhook event buffers live in JVM memory; multi-instance deployments should externalize both to Redis/PostgreSQL and add distributed scheduler locking (e.g., ShedLock).
- Operator/admin endpoints (chaos injection, circuit overrides) share the same API key gate when enabled; production deployments should separate merchant keys from operator RBAC/JWT auth.
- All database column/JSON minor-unit names retain `*Cents` suffix for backward schema compatibility (`paise` when `currency = INR`).

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the complete architecture, ER diagram, API contract, and security matrix.
