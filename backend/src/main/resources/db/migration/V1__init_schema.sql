-- RelayPay — PostgreSQL 16 Schema (V1)
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

CREATE TABLE IF NOT EXISTS merchants (
    id UUID PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    email VARCHAR(160) NOT NULL,
    api_key_hash VARCHAR(64) NOT NULL UNIQUE,
    webhook_url VARCHAR(255),
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS payment_providers (
    id UUID PRIMARY KEY,
    code VARCHAR(40) NOT NULL UNIQUE,
    display_name VARCHAR(100) NOT NULL,
    adapter_type VARCHAR(60) NOT NULL,
    region VARCHAR(60) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    priority_order INT NOT NULL DEFAULT 1,
    fee_percentage NUMERIC(6,4) NOT NULL DEFAULT 0.0200,
    -- Minor currency units (paise for INR; column kept as fixed_fee_cents for compatibility)
    fixed_fee_cents INT NOT NULL DEFAULT 250,
    supported_currencies VARCHAR(120) NOT NULL DEFAULT 'INR',
    circuit_state VARCHAR(20) NOT NULL DEFAULT 'CLOSED',
    health_status VARCHAR(20) NOT NULL DEFAULT 'HEALTHY',
    consecutive_failures INT NOT NULL DEFAULT 0,
    consecutive_successes INT NOT NULL DEFAULT 0,
    total_requests BIGINT NOT NULL DEFAULT 0,
    total_successes BIGINT NOT NULL DEFAULT 0,
    total_failures BIGINT NOT NULL DEFAULT 0,
    ewma_latency_ms DOUBLE PRECISION NOT NULL DEFAULT 120.0,
    rolling_success_rate DOUBLE PRECISION NOT NULL DEFAULT 0.99,
    circuit_opened_at TIMESTAMP WITH TIME ZONE,
    last_health_check_at TIMESTAMP WITH TIME ZONE,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS routing_rules (
    id UUID PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    strategy VARCHAR(32) NOT NULL DEFAULT 'ADAPTIVE',
    weight_success_rate DOUBLE PRECISION NOT NULL DEFAULT 0.45,
    weight_latency DOUBLE PRECISION NOT NULL DEFAULT 0.25,
    weight_health DOUBLE PRECISION NOT NULL DEFAULT 0.15,
    weight_cost DOUBLE PRECISION NOT NULL DEFAULT 0.10,
    weight_affinity DOUBLE PRECISION NOT NULL DEFAULT 0.05,
    max_retries INT NOT NULL DEFAULT 3,
    base_backoff_ms BIGINT NOT NULL DEFAULT 150,
    max_backoff_ms BIGINT NOT NULL DEFAULT 2500,
    cb_failure_threshold INT NOT NULL DEFAULT 5,
    cb_open_duration_sec INT NOT NULL DEFAULT 30,
    cb_half_open_probes INT NOT NULL DEFAULT 2,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS payment_transactions (
    id UUID PRIMARY KEY,
    merchant_id UUID NOT NULL REFERENCES merchants(id),
    idempotency_key VARCHAR(128) NOT NULL,
    order_reference VARCHAR(80) NOT NULL,
    -- Minor currency units (paise for INR, 100 paise = ₹1.00; column kept as amount_cents for compatibility)
    amount_cents BIGINT NOT NULL CHECK (amount_cents > 0),
    currency VARCHAR(3) NOT NULL DEFAULT 'INR',
    status VARCHAR(24) NOT NULL,
    payment_method VARCHAR(60) NOT NULL,
    customer_email_masked VARCHAR(160) NOT NULL,
    description VARCHAR(240),
    selected_provider_code VARCHAR(40),
    preferred_provider_code VARCHAR(40),
    provider_reference VARCHAR(120),
    routing_strategy VARCHAR(32) NOT NULL,
    failover_used BOOLEAN NOT NULL DEFAULT FALSE,
    attempt_count INT NOT NULL DEFAULT 0,
    processing_time_ms BIGINT NOT NULL DEFAULT 0,
    failure_code VARCHAR(60),
    failure_message TEXT,
    correlation_id VARCHAR(64),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_tx_merchant_idempotency UNIQUE (merchant_id, idempotency_key)
);

CREATE INDEX idx_tx_status_created ON payment_transactions (status, created_at DESC);
CREATE INDEX idx_tx_provider_created ON payment_transactions (selected_provider_code, created_at DESC);
CREATE INDEX idx_tx_created_at ON payment_transactions (created_at DESC);

CREATE TABLE IF NOT EXISTS payment_attempts (
    id UUID PRIMARY KEY,
    transaction_id UUID NOT NULL REFERENCES payment_transactions(id) ON DELETE CASCADE,
    attempt_number INT NOT NULL,
    provider_code VARCHAR(40) NOT NULL,
    status VARCHAR(24) NOT NULL,
    error_code VARCHAR(60),
    error_message TEXT,
    retryable BOOLEAN NOT NULL DEFAULT FALSE,
    latency_ms BIGINT NOT NULL DEFAULT 0,
    backoff_delay_ms BIGINT NOT NULL DEFAULT 0,
    routing_score DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    routing_reason VARCHAR(255),
    provider_reference VARCHAR(120),
    attempted_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_attempts_tx ON payment_attempts (transaction_id, attempt_number);
CREATE INDEX idx_attempts_provider_ts ON payment_attempts (provider_code, attempted_at DESC);

CREATE TABLE IF NOT EXISTS idempotency_records (
    id UUID PRIMARY KEY,
    merchant_id UUID NOT NULL REFERENCES merchants(id),
    idempotency_key VARCHAR(128) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    transaction_id UUID,
    response_status INT NOT NULL,
    response_body TEXT NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_idem_merchant_key UNIQUE (merchant_id, idempotency_key)
);

CREATE TABLE IF NOT EXISTS provider_health_metrics (
    id UUID PRIMARY KEY,
    provider_code VARCHAR(40) NOT NULL,
    health_status VARCHAR(20) NOT NULL,
    circuit_state VARCHAR(20) NOT NULL,
    success_rate DOUBLE PRECISION NOT NULL,
    avg_latency_ms DOUBLE PRECISION NOT NULL,
    p95_latency_ms DOUBLE PRECISION NOT NULL,
    sample_count INT NOT NULL,
    error_count INT NOT NULL,
    recorded_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_metrics_provider_ts ON provider_health_metrics (provider_code, recorded_at DESC);

CREATE TABLE IF NOT EXISTS recovery_jobs (
    id UUID PRIMARY KEY,
    transaction_id UUID NOT NULL REFERENCES payment_transactions(id) ON DELETE CASCADE,
    status VARCHAR(24) NOT NULL,
    retry_count INT NOT NULL DEFAULT 0,
    max_retries INT NOT NULL DEFAULT 3,
    last_provider_code VARCHAR(40),
    last_error_code VARCHAR(60),
    next_retry_at TIMESTAMP WITH TIME ZONE NOT NULL,
    resolution_note TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_recovery_due ON recovery_jobs (status, next_retry_at);

CREATE TABLE IF NOT EXISTS audit_logs (
    id UUID PRIMARY KEY,
    entity_type VARCHAR(40) NOT NULL,
    entity_id VARCHAR(80) NOT NULL,
    action VARCHAR(60) NOT NULL,
    actor VARCHAR(80) NOT NULL,
    details TEXT,
    correlation_id VARCHAR(64),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_audit_created ON audit_logs (created_at DESC);
