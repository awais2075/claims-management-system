-- Approval limits per role and market, in the market's currency (D28, replaces D16).
--
-- Before: one plain number per role (REVIEWER 5,000) for every market, so a reviewer
-- could approve S$5,000 in Singapore but only Rp5,000 (about US$0.30) in Indonesia.
-- Now each market sets its own limit in its own currency. A role with no row for a
-- market can't approve there; a null max_amount still means no upper limit.
--
-- The rows are reference data, but they're reshaped here together with the key.

ALTER TABLE approval_limits DROP CONSTRAINT approval_limits_pkey;
DELETE FROM approval_limits;

ALTER TABLE approval_limits
    ADD COLUMN market_code   char(2) NOT NULL REFERENCES markets (code),
    ADD COLUMN currency_code char(3) NOT NULL;
ALTER TABLE approval_limits ADD PRIMARY KEY (role_code, market_code);

-- The limit's currency must be its market's currency.
ALTER TABLE markets ADD CONSTRAINT markets_code_currency_key UNIQUE (code, currency_code);
ALTER TABLE approval_limits ADD CONSTRAINT approval_limits_market_currency_fkey
    FOREIGN KEY (market_code, currency_code) REFERENCES markets (code, currency_code);

-- Reviewer limits: about S$5,000 in each market, rounded. Placeholders for the business to set.
-- Supervisors: no upper limit.
INSERT INTO approval_limits (role_code, market_code, currency_code, max_amount, created_by, updated_by) VALUES
    ('REVIEWER',   'SG', 'SGD',        5000.00, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('REVIEWER',   'MY', 'MYR',       17000.00, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('REVIEWER',   'HK', 'HKD',       30000.00, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('REVIEWER',   'TH', 'THB',      130000.00, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('REVIEWER',   'ID', 'IDR',   60000000.00, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('REVIEWER',   'PH', 'PHP',      220000.00, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('SUPERVISOR', 'SG', 'SGD',           NULL, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('SUPERVISOR', 'MY', 'MYR',           NULL, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('SUPERVISOR', 'HK', 'HKD',           NULL, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('SUPERVISOR', 'TH', 'THB',           NULL, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('SUPERVISOR', 'ID', 'IDR',           NULL, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('SUPERVISOR', 'PH', 'PHP',           NULL, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001');
