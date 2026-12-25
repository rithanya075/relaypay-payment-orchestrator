-- RelayPay — India INR Currency Migration (V3)
-- Converts any pre-existing non-INR payment transactions in existing PostgreSQL deployments
-- using explicit static demo reference exchange rates (NOT live FX rates; never blindly relabels).
--
-- Documented reference FX assumptions (minor-unit to minor-unit scaling):
--   USD -> INR : 84.00
--   EUR -> INR : 91.00
--   GBP -> INR : 106.00
--   SGD -> INR : 62.50
--   CAD -> INR : 60.00

UPDATE payment_transactions
SET amount_cents = CASE UPPER(currency)
        WHEN 'USD' THEN ROUND(amount_cents * 84.00)
        WHEN 'EUR' THEN ROUND(amount_cents * 91.00)
        WHEN 'GBP' THEN ROUND(amount_cents * 106.00)
        WHEN 'SGD' THEN ROUND(amount_cents * 62.50)
        WHEN 'CAD' THEN ROUND(amount_cents * 60.00)
        ELSE amount_cents
    END,
    currency = 'INR',
    updated_at = NOW()
WHERE UPPER(currency) IN ('USD', 'EUR', 'GBP', 'SGD', 'CAD');

UPDATE payment_providers
SET region = CASE code
        WHEN 'NOVA_PAY' THEN 'Mumbai (ap-south-1) / India'
        WHEN 'VELTRIX'  THEN 'Hyderabad (ap-south-2) / India'
        WHEN 'KINETIX'  THEN 'Bengaluru / India'
        ELSE region
    END,
    fee_percentage = CASE code
        WHEN 'NOVA_PAY' THEN 0.0200
        WHEN 'VELTRIX'  THEN 0.0185
        WHEN 'KINETIX'  THEN 0.0150
        ELSE fee_percentage
    END,
    fixed_fee_cents = CASE code
        WHEN 'NOVA_PAY' THEN 300
        WHEN 'VELTRIX'  THEN 250
        WHEN 'KINETIX'  THEN 200
        ELSE fixed_fee_cents
    END,
    supported_currencies = 'INR',
    updated_at = NOW();

ALTER TABLE payment_providers ALTER COLUMN fixed_fee_cents SET DEFAULT 250;
ALTER TABLE payment_providers ALTER COLUMN supported_currencies SET DEFAULT 'INR';
ALTER TABLE payment_transactions ALTER COLUMN currency SET DEFAULT 'INR';
