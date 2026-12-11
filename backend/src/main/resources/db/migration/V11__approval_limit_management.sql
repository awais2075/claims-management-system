-- Approval limits set in the app (D29), instead of only by migration (D28).
--
-- Supervisors set the limits of roles ranked below them in their own markets: today that
-- means REVIEWER. Nobody changes the limit of their own rank, so the supervisors' limit
-- (none) stays a governance decision, changed by migration. A role above supervisor
-- (e.g. Head of Claims) can be added later with a higher rank and this permission.

-- Approval authority: a role may set limits only for roles ranked below its own.
-- Null: the role doesn't approve (SURVEYOR, ADMIN) and has no limit to set.
ALTER TABLE roles ADD COLUMN authority_rank smallint CHECK (authority_rank > 0);
UPDATE roles SET authority_rank = 10 WHERE code = 'REVIEWER';
UPDATE roles SET authority_rank = 20 WHERE code = 'SUPERVISOR';

INSERT INTO permissions (code, description, created_by, updated_by) VALUES
    ('APPROVAL_LIMIT_MANAGE', 'Set approval limits for lower-ranked roles in own markets',
     '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001');
INSERT INTO role_permissions (role_code, permission_code, created_by, updated_by) VALUES
    ('SUPERVISOR', 'APPROVAL_LIMIT_MANAGE', '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001');

-- Every change to a limit, so the limit in force at any time can be found
-- (approval_limits keeps only the current value). Written by the app, never updated.
-- The person who changed it is created_by, and the time is created_at.
CREATE TABLE approval_limit_changes (
    id             uuid          PRIMARY KEY DEFAULT uuidv7(),
    role_code      text          NOT NULL REFERENCES roles (code),
    market_code    char(2)       NOT NULL REFERENCES markets (code),
    currency_code  char(3)       NOT NULL,
    old_max_amount numeric(18,2),                -- null: no limit, or no row before
    new_max_amount numeric(18,2) NOT NULL CHECK (new_max_amount > 0),
    reason         text          NOT NULL,
    created_at     timestamptz   NOT NULL DEFAULT now(),
    updated_at     timestamptz   NOT NULL DEFAULT now(),
    created_by     uuid          NOT NULL REFERENCES users (id),
    updated_by     uuid          NOT NULL REFERENCES users (id),
    FOREIGN KEY (market_code, currency_code) REFERENCES markets (code, currency_code)
);
CREATE INDEX approval_limit_changes_market_role_idx
    ON approval_limit_changes (market_code, role_code, created_at DESC);
