-- RelayPay — India INR Seed Data (V2): 3 simulated payment providers configured for INR (paise) and active routing policy.
-- Note: SHA-256('rp_live_demo_merchant_key_2026') is seeded via application bootstrap if absent.
-- Fixed fees and transaction amounts are stored in minor currency units (paise: 100 paise = ₹1.00).

INSERT INTO payment_providers (
    id, code, display_name, adapter_type, region, enabled, priority_order,
    fee_percentage, fixed_fee_cents, supported_currencies, circuit_state, health_status,
    ewma_latency_ms, rolling_success_rate, last_health_check_at
) VALUES
(
    '11111111-1111-1111-1111-111111111101',
    'NOVA_PAY',
    'NovaPay Gateway (Sim)',
    'StripeSimAdapter',
    'Mumbai (ap-south-1) / India',
    TRUE, 1, 0.0200, 300, 'INR',
    'CLOSED', 'HEALTHY', 142.0, 0.978, NOW()
),
(
    '11111111-1111-1111-1111-111111111102',
    'VELTRIX',
    'Veltrix Payments (Sim)',
    'AdyenSimAdapter',
    'Hyderabad (ap-south-2) / India',
    TRUE, 2, 0.0185, 250, 'INR',
    'CLOSED', 'HEALTHY', 186.0, 0.954, NOW()
),
(
    '11111111-1111-1111-1111-111111111103',
    'KINETIX',
    'Kinetix Pay (Sim)',
    'RazorpaySimAdapter',
    'Bengaluru / India',
    TRUE, 3, 0.0150, 200, 'INR',
    'CLOSED', 'HEALTHY', 214.0, 0.941, NOW()
)
ON CONFLICT (code) DO NOTHING;

INSERT INTO routing_rules (
    id, name, strategy,
    weight_success_rate, weight_latency, weight_health, weight_cost, weight_affinity,
    max_retries, base_backoff_ms, max_backoff_ms,
    cb_failure_threshold, cb_open_duration_sec, cb_half_open_probes, active
) VALUES (
    '22222222-2222-2222-2222-222222222201',
    'Default Adaptive Multi-Factor Policy',
    'ADAPTIVE',
    0.45, 0.25, 0.15, 0.10, 0.05,
    3, 150, 2500,
    5, 30, 2, TRUE
)
ON CONFLICT (id) DO NOTHING;
