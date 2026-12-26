# RelayPay 
### Adaptive Multi-Provider INR Payment Orchestration & Recovery Platform

[![CI](https://github.com/rithanya075/relaypay-payment-orchestrator/actions/workflows/ci.yml/badge.svg)](https://github.com/rithanya075/relaypay-payment-orchestrator/actions/workflows/ci.yml)

RelayPay is an India-focused payment orchestration platform that intelligently routes transactions across multiple simulated payment providers. It demonstrates resilient payment processing through adaptive routing, automatic failover, circuit breakers, idempotency, retry policies, and transaction recovery.

The platform is designed to demonstrate how a merchant-facing orchestration layer can maintain payment reliability when individual payment providers experience latency, failures, or service disruptions.

## Live Application

| Component | Deployment |
|---|---|
| Frontend Dashboard | [Launch RelayPay](https://relaypay-payment-orchestrator.vercel.app) |
| Backend REST API | [Render Backend](https://relaypay-backend-9139.onrender.com) |
| API Health Check | [Backend Status](https://relaypay-backend-9139.onrender.com/api/v1/health) |

**Deployment note:** The backend uses Render's free tier. After inactivity, the first request may take approximately 30–50 seconds while the service wakes up.

> **Simulation disclaimer:** NOVA_PAY, VELTRIX, and KINETIX are simulated payment adapters. The application does not connect to real banks, UPI infrastructure, card networks, or financial institutions. No real money is processed.

---

## 1. Core Engineering Capabilities

### Intelligent Payment Orchestration
- Adaptive multi-provider routing based on EWMA latency, rolling success rate, provider health, transaction fees, and currency affinity.
- Five routing strategies: `ADAPTIVE`, `LOWEST_LATENCY`, `LOWEST_COST`, `PRIORITY`, and `ROUND_ROBIN`.
- Provider selection dynamically responds to changing performance and availability.

### Resilience & Fault Tolerance
- Circuit breaker state machine: `CLOSED → OPEN → HALF_OPEN → CLOSED`.
- Automatic failover when a provider experiences infrastructure failures.
- Exponential backoff with full jitter.
- Distinguishes retryable infrastructure errors from terminal business declines.
- Scheduled transaction recovery and dead-letter queue management.

### Idempotency & API Reliability
- Two-tier idempotency using Redis fast locks (`SET NX EX`) and durable database uniqueness constraints.
- SHA-256 request fingerprinting to detect payload changes.
- Exact replay returns `200 OK` without creating a duplicate transaction.
- Reusing an idempotency key with a modified payload returns `409 Conflict`.

### Security & Webhook Integrity
- Configurable API-key authentication.
- SHA-256 API-key verification with constant-time comparison.
- Strict CORS allow-list.
- Masked customer information.
- HMAC-SHA256 signed webhook events and signature verification.

### Observability & Analytics
- Provider health monitoring through active probes and passive telemetry.
- Transaction-level routing and failover traces.
- Latency and provider performance analytics.
- Recovery queue monitoring and audit events.
- Interactive chaos engineering controls for testing provider failures.

---

## 2. Multi-Provider Architecture

RelayPay uses independent simulated provider adapters built around the Strategy and Adapter patterns.

| Provider | Simulated Region | Fee Structure | Primary Characteristic |
|---|---|---|---|
| NOVA_PAY | Mumbai | 2.00% + ₹3.00 | Lowest baseline latency |
| VELTRIX | Hyderabad | 1.85% + ₹2.50 | Balanced reliability and fees |
| KINETIX | Bengaluru | 1.50% + ₹2.00 | Lowest transaction fee |

Each provider has independent latency, reliability, health, and fault-injection characteristics.

### Adaptive Routing Decision

The routing engine evaluates eligible providers using:

- EWMA latency
- Rolling success rate
- Provider health and circuit state
- Transaction fee
- Currency compatibility

This enables the orchestration layer to select a suitable provider instead of relying on a fixed payment gateway.

---

## 3. India-Native Currency Support

RelayPay uses INR as its default transaction currency.

- ISO currency: `INR`
- Locale: `en-IN`
- Display format: Indian Rupee (`₹`)
- Indian lakh/crore number formatting.
- Monetary values stored in minor units (paise), where 100 paise = ₹1.

Fresh H2 and PostgreSQL databases are seeded with INR-denominated transactions.

Existing PostgreSQL deployments use a dedicated migration with explicit demonstration conversion rates:

| Currency | Reference Rate |
|---|---:|
| USD → INR | 84.00 |
| EUR → INR | 91.00 |
| GBP → INR | 106.00 |
| SGD → INR | 62.50 |
| CAD → INR | 60.00 |

These are static demonstration rates, not live foreign-exchange rates.

---

## 4. Interactive Dashboard

The React dashboard provides seven functional views:

1. **Overview:** Transaction volume, authorization success, failover savings, and latency metrics.
2. **Transactions:** Payment ledger, transaction status, provider selection, and routing traces.
3. **Providers & Chaos:** Provider health, circuit breaker controls, and fault injection.
4. **Routing Engine:** Routing policy configuration and provider selection simulation.
5. **Recovery Queue:** Scheduled retries, failed transactions, and manual recovery.
6. **Analytics & Audit:** Provider performance, payment trends, and system audit events.
7. **API Playground:** Payment API testing, idempotency verification, and HTTP response inspection.

---

## 5. Technology Stack

| Layer | Technologies |
|---|---|
| Backend | Java 21, Spring Boot 3.4.2 |
| API & Validation | Spring Web, Spring Data JPA, Bean Validation |
| Database | PostgreSQL 16, H2 |
| Cache & Distributed Locking | Redis 7 |
| Database Migrations | Flyway |
| Frontend | React 18, TypeScript, Vite 6 |
| Visualization | Recharts, Lucide Icons |
| Testing | JUnit 5, MockMvc |
| Infrastructure | Docker, Docker Compose, Nginx |
| Deployment | Render, Vercel |
| CI/CD | GitHub Actions |

---

## 6. System Architecture

```text
                   Merchant / API Client
                           |
                           v
                  Spring Boot REST API
                           |
                           v
                 Idempotency Validation
                    /           \
                   v             v
                Redis         PostgreSQL
                   \             /
                    \           /
                     v         v
                  Routing Engine
                         |
                         v
                Provider Selection
                         |
             +-----------+-----------+
             |           |           |
             v           v           v
          NOVA_PAY    VELTRIX     KINETIX
             |           |           |
             +-----------+-----------+
                         |
                         v
                Circuit Breaker
                 & Retry Policy
                         |
                         v
                 Failover Engine
                         |
                         v
                Recovery Queue
                         |
                         v
               Analytics & Audit
                         |
                         v
                 React Dashboard
```

---

## 7. Getting Started

### Prerequisites

- Java 21
- Maven
- Node.js and npm
- Docker Desktop with Docker Compose (for the containerized setup)

### Option A: Run with Docker Compose

Clone the repository:

```bash
git clone https://github.com/rithanya075/relaypay-payment-orchestrator.git
cd relaypay-payment-orchestrator
```

Build and start the application:

```bash
docker compose up --build
```

Access the services:

- Frontend: http://localhost:3000
- Backend health: http://localhost:8080/api/v1/health

### Option B: Run in Local Development Mode

**Terminal 1 – Backend**

```bash
cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=local
```

**Terminal 2 – Frontend**

```bash
cd frontend
npm install
npm run dev
```

Access the application:

- Frontend: http://localhost:5173
- Backend API: http://localhost:8080
- H2 Console: http://localhost:8080/h2-console

H2 JDBC URL:

```text
jdbc:h2:mem:relaypay
```

---

## 8. Testing & Performance Evaluation

### Run Backend Tests

```bash
cd backend
mvn test
```

### Build Frontend

```bash
cd frontend
npm install
npm run build
```

### Run Payment Benchmark

```powershell
./scripts/benchmark.ps1 -Requests 40
```

### Key Test Coverage

| Test Suite | What It Validates |
|---|---|
| CurrencyUtilsTest | INR defaults and Indian currency formatting |
| AdaptiveRoutingEngineTest | Weighted routing, provider health, and cost selection |
| CircuitBreakerServiceTest | Circuit state transitions and manual overrides |
| RetryPolicyTest | Bounded exponential backoff and jitter |
| IdempotencyConcurrencyTest | Concurrent requests and duplicate prevention |
| RecoveryServiceTest | Recovery queue and dead-letter handling |
| ApiKeyAuthAndWebhookTest | API-key authentication and webhook integrity |
| RelayPayIntegrationTest | End-to-end payment orchestration and failover |

The concurrency test uses eight simultaneous threads to validate that only one transaction is created for competing requests with the same idempotency key.

---

## 9. Demonstration Scenarios

The following scenarios demonstrate the platform's core engineering behavior.

| Scenario | Expected Result |
|---|---|
| New payment request | `201 Created` |
| Exact payment replay | `200 OK`, no duplicate transaction |
| Same key with modified payload | `409 Conflict` |
| Provider infrastructure failure | Retry or automatic failover |
| Circuit breaker threshold reached | Provider transitions to `OPEN` |
| Recovery of eligible failed transaction | Scheduled or manual retry |
| Business decline | No inappropriate infrastructure failover |

### Recommended Live Demo

1. Open the Overview dashboard and inspect transaction and provider metrics.
2. Navigate to API Playground and create a payment.
3. Replay the same idempotency key and verify duplicate prevention.
4. Modify the amount while reusing the same key and verify the `409 Conflict`.
5. Open Providers & Chaos and simulate a provider outage.
6. Trigger a failover burst and inspect the transaction routing trace.
7. Switch the routing strategy to `LOWEST_COST` and inspect the selected provider.
8. Explore the Recovery Queue and Analytics & Audit views.

---

## 10. Engineering Limitations & Future Improvements

The current implementation is a functional simulation and portfolio engineering project, not a production payment processor.

Potential production improvements include:

- Externalizing in-memory chaos configurations and webhook buffers to distributed storage.
- Introducing distributed scheduler locking for multi-instance deployments.
- Separating merchant authentication from operator/admin authorization using RBAC or JWT.
- Integrating real provider sandbox environments.
- Adding distributed tracing and centralized observability.
- Implementing automated load testing and more extensive failure-recovery benchmarks.
- Using production-grade secrets management and key rotation.

---

## 11. Documentation

For additional technical details, see:

- [System Architecture](docs/ARCHITECTURE.md)
- [API and Integration Tests](backend/src/test)
- [CI Workflow](.github/workflows/ci.yml)

---

## Project Information

**Project:** RelayPay India  
**Domain:** FinTech / Distributed Systems / Backend Engineering  
**Primary Focus:** Payment Orchestration, Reliability Engineering, API Security, and Fault Tolerance  
**Backend:** Java & Spring Boot  
**Frontend:** React & TypeScript  
**Deployment:** Render & Vercel

**Author:** Rithanya S

[GitHub Repository](https://github.com/rithanya075/relaypay-payment-orchestrator) · [Live Application](https://relaypay-payment-orchestrator.vercel.app)
