-- V2: reference data needed in every environment (D19). Authored by the SYSTEM user.
-- Sample claimant and staff accounts, and their policies, come in a later migration
-- once the Keycloak realm exists, because their external_id must match Keycloak.

-- Markets (D17): each defined only by its currency.
INSERT INTO markets (code, name, currency_code, created_by, updated_by) VALUES
    ('SG', 'Singapore',   'SGD', '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('MY', 'Malaysia',    'MYR', '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('HK', 'Hong Kong',   'HKD', '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('TH', 'Thailand',    'THB', '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('ID', 'Indonesia',   'IDR', '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('PH', 'Philippines', 'PHP', '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001');

-- The markets now exist, so the SYSTEM user's home market can be checked.
ALTER TABLE users VALIDATE CONSTRAINT users_home_market_fkey;

-- Statuses: what the claimant sees (D5).
INSERT INTO claim_statuses (code, name, created_by, updated_by) VALUES
    ('SUBMITTED',       'Submitted',       '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('IN_PROGRESS',     'In progress',     '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('ACTION_REQUIRED', 'Action required', '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('SETTLED',         'Settled',         '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('REJECTED',        'Rejected',        '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('WITHDRAWN',       'Withdrawn',       '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001');

-- Sub-statuses: the internal steps (D5). Settled means approved; payment is out of scope (D18).
INSERT INTO claim_sub_statuses (code, status_code, name, is_terminal, created_by, updated_by) VALUES
    ('RECEIVED',              'SUBMITTED',       'Received, waiting in queue', false, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('UNDER_REVIEW',          'IN_PROGRESS',     'Under review',               false, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('DOCUMENTS_RECEIVED',    'IN_PROGRESS',     'Documents received',         false, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('SURVEY_REQUIRED',       'IN_PROGRESS',     'Survey required',            false, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('SURVEY_SCHEDULED',      'IN_PROGRESS',     'Survey scheduled',           false, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('SURVEY_COMPLETED',      'IN_PROGRESS',     'Survey completed',           false, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('PENDING_APPROVAL',      'IN_PROGRESS',     'Pending approval',           false, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('DOCUMENTS_REQUESTED',   'ACTION_REQUIRED', 'Documents requested',        false, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('APPROVED',              'SETTLED',         'Approved',                   true,  '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('NOT_COVERED',           'REJECTED',        'Not covered',                true,  '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('POLICY_INACTIVE',       'REJECTED',        'Policy inactive',            true,  '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('INSUFFICIENT_EVIDENCE', 'REJECTED',        'Insufficient evidence',      true,  '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('DUPLICATE',             'REJECTED',        'Duplicate claim',            true,  '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('FRAUD_SUSPECTED',       'REJECTED',        'Fraud suspected',            true,  '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('WITHDRAWN_BY_CLAIMANT', 'WITHDRAWN',       'Withdrawn by claimant',      true,  '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001');

-- Allowed moves (D6). Permissions come from the application.yml mapping (D25);
-- a null permission means the claimant makes the move.
INSERT INTO claim_status_transitions
    (from_sub_status, to_sub_status, required_permission, notification_event, requires_reason, created_by, updated_by) VALUES
    -- Review
    ('RECEIVED',            'UNDER_REVIEW',        'CLAIM_PICK_UP',           NULL,                 false, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('UNDER_REVIEW',        'DOCUMENTS_REQUESTED', 'CLAIM_REQUEST_DOCUMENTS', 'DOCUMENTS_REQUIRED', false, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('DOCUMENTS_RECEIVED',  'DOCUMENTS_REQUESTED', 'CLAIM_REQUEST_DOCUMENTS', 'DOCUMENTS_REQUIRED', false, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('DOCUMENTS_REQUESTED', 'DOCUMENTS_RECEIVED',  'CLAIM_REQUEST_DOCUMENTS', NULL,                 false, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    -- Survey
    ('UNDER_REVIEW',        'SURVEY_REQUIRED',     'CLAIM_REQUEST_DOCUMENTS', NULL,                 false, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('DOCUMENTS_RECEIVED',  'SURVEY_REQUIRED',     'CLAIM_REQUEST_DOCUMENTS', NULL,                 false, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('SURVEY_REQUIRED',     'SURVEY_SCHEDULED',    'SURVEY_RECORD',           NULL,                 false, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('SURVEY_SCHEDULED',    'SURVEY_COMPLETED',    'SURVEY_RECORD',           NULL,                 false, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    -- Approval (D16, D18): settled means approved
    ('UNDER_REVIEW',        'PENDING_APPROVAL',    'CLAIM_PICK_UP',           NULL,                 false, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('DOCUMENTS_RECEIVED',  'PENDING_APPROVAL',    'CLAIM_PICK_UP',           NULL,                 false, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('SURVEY_COMPLETED',    'PENDING_APPROVAL',    'SURVEY_RECORD',           NULL,                 false, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('PENDING_APPROVAL',    'UNDER_REVIEW',        'CLAIM_APPROVE',           NULL,                 true,  '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('PENDING_APPROVAL',    'APPROVED',            'CLAIM_APPROVE',           'CLAIM_SETTLED',      false, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001');

-- Rejection: from any open review step to any rejection reason. Always needs a reason.
INSERT INTO claim_status_transitions
    (from_sub_status, to_sub_status, required_permission, notification_event, requires_reason, created_by, updated_by)
SELECT f.code, t.code, 'CLAIM_REJECT', 'CLAIM_REJECTED', true, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'
FROM (VALUES ('UNDER_REVIEW'), ('DOCUMENTS_REQUESTED'), ('DOCUMENTS_RECEIVED'), ('SURVEY_COMPLETED'), ('PENDING_APPROVAL')) AS f (code)
CROSS JOIN (SELECT code FROM claim_sub_statuses WHERE status_code = 'REJECTED') AS t;

-- Withdrawal: the claimant can withdraw any claim that isn't closed yet.
INSERT INTO claim_status_transitions
    (from_sub_status, to_sub_status, required_permission, notification_event, requires_reason, created_by, updated_by)
SELECT code, 'WITHDRAWN_BY_CLAIMANT', NULL, NULL, false, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'
FROM claim_sub_statuses
WHERE NOT is_terminal;

-- Approval limits (D16): plain numbers, placeholders until the business sets them.
INSERT INTO approval_limits (role_code, max_amount, created_by, updated_by) VALUES
    ('REVIEWER',   5000.00, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('SUPERVISOR', NULL,    '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001');
