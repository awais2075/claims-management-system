-- V4: back to our own sign-in, roles and permissions (D2, D3, D26); Keycloak removed.
-- Restores the tables and columns D25 had moved to Keycloak:
--   roles, permissions, role_permissions, staff_market_roles, users.password_hash,
-- and the foreign keys D25 dropped. users.external_id (the Keycloak id) goes.

-- Users sign in with email and password, checked by the backend.
ALTER TABLE users DROP COLUMN external_id;
ALTER TABLE users ADD COLUMN password_hash text;                 -- BCrypt; null = can't sign in (SYSTEM)
ALTER TABLE users ADD CONSTRAINT users_system_no_password
    CHECK (user_type <> 'SYSTEM' OR password_hash IS NULL);

-- Staff roles (D2). Claimants have no role row: user_type = 'CLAIMANT' is enough.
CREATE TABLE roles (
    code        text        PRIMARY KEY,
    name        text        NOT NULL,
    description text,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    created_by  uuid        NOT NULL REFERENCES users (id),
    updated_by  uuid        NOT NULL REFERENCES users (id)
);

-- What a role may do (D3). Code checks permissions, never role names.
CREATE TABLE permissions (
    code        text        PRIMARY KEY,
    description text        NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    created_by  uuid        NOT NULL REFERENCES users (id),
    updated_by  uuid        NOT NULL REFERENCES users (id)
);

CREATE TABLE role_permissions (
    role_code       text        NOT NULL REFERENCES roles (code),
    permission_code text        NOT NULL REFERENCES permissions (code),
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    created_by      uuid        NOT NULL REFERENCES users (id),
    updated_by      uuid        NOT NULL REFERENCES users (id),
    PRIMARY KEY (role_code, permission_code)
);

-- Which staff member holds which role in which market (D2).
CREATE TABLE staff_market_roles (
    user_id     uuid        NOT NULL REFERENCES users (id),
    market_code char(2)     NOT NULL REFERENCES markets (code),
    role_code   text        NOT NULL REFERENCES roles (code),
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    created_by  uuid        NOT NULL REFERENCES users (id),
    updated_by  uuid        NOT NULL REFERENCES users (id),
    PRIMARY KEY (user_id, market_code, role_code)
);
CREATE INDEX staff_market_roles_market_role_idx ON staff_market_roles (market_code, role_code);

-- Only staff can hold roles.
CREATE FUNCTION staff_market_roles_staff_only() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM users WHERE id = NEW.user_id AND user_type = 'STAFF') THEN
        RAISE EXCEPTION 'Only staff users can hold roles (user %)', NEW.user_id;
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER staff_market_roles_staff_only
    BEFORE INSERT OR UPDATE ON staff_market_roles
    FOR EACH ROW EXECUTE FUNCTION staff_market_roles_staff_only();

-- Reference data: the four staff roles and their permissions.
INSERT INTO roles (code, name, description, created_by, updated_by) VALUES
    ('REVIEWER',   'Reviewer',   'Reviews claims and approves within their limit', '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('SURVEYOR',   'Surveyor',   'Inspects losses and records surveys',            '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('SUPERVISOR', 'Supervisor', 'Oversees a market and reassigns claims',         '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('ADMIN',      'Admin',      'Manages users and their roles',                  '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001');

INSERT INTO permissions (code, description, created_by, updated_by) VALUES
    ('CLAIM_VIEW',              'See claims in own markets',                     '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('CLAIM_PICK_UP',           'Self-assign a claim from the queue',            '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('CLAIM_RELEASE',           'Give an own claim back to the queue',           '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('CLAIM_REASSIGN',          'Move a claim to another person',                '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('CLAIM_REQUEST_DOCUMENTS', 'Ask the claimant for documents',                '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('SURVEY_RECORD',           'Schedule and record surveys',                   '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('CLAIM_APPROVE',           'Approve a claim within the approval limit',     '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('CLAIM_REJECT',            'Reject a claim',                                '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'),
    ('USER_MANAGE',             'Manage users and their roles',                  '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001');

INSERT INTO role_permissions (role_code, permission_code, created_by, updated_by)
SELECT r, p, '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001'
FROM (VALUES
    ('REVIEWER', 'CLAIM_VIEW'), ('REVIEWER', 'CLAIM_PICK_UP'), ('REVIEWER', 'CLAIM_RELEASE'),
    ('REVIEWER', 'CLAIM_REQUEST_DOCUMENTS'), ('REVIEWER', 'CLAIM_APPROVE'), ('REVIEWER', 'CLAIM_REJECT'),
    ('SURVEYOR', 'CLAIM_VIEW'), ('SURVEYOR', 'CLAIM_PICK_UP'), ('SURVEYOR', 'CLAIM_RELEASE'),
    ('SURVEYOR', 'CLAIM_REQUEST_DOCUMENTS'), ('SURVEYOR', 'SURVEY_RECORD'),
    ('SUPERVISOR', 'CLAIM_VIEW'), ('SUPERVISOR', 'CLAIM_PICK_UP'), ('SUPERVISOR', 'CLAIM_RELEASE'),
    ('SUPERVISOR', 'CLAIM_REASSIGN'), ('SUPERVISOR', 'CLAIM_REQUEST_DOCUMENTS'), ('SUPERVISOR', 'CLAIM_APPROVE'),
    ('SUPERVISOR', 'CLAIM_REJECT'),
    ('ADMIN', 'CLAIM_VIEW'), ('ADMIN', 'USER_MANAGE')
) AS grants (r, p);

-- Restore the foreign keys D25 had dropped.
ALTER TABLE approval_limits
    ADD CONSTRAINT approval_limits_role_code_fkey FOREIGN KEY (role_code) REFERENCES roles (code);
ALTER TABLE claim_assignments
    ADD CONSTRAINT claim_assignments_assignment_role_fkey FOREIGN KEY (assignment_role) REFERENCES roles (code);
ALTER TABLE claim_status_transitions
    ADD CONSTRAINT claim_status_transitions_required_permission_fkey
    FOREIGN KEY (required_permission) REFERENCES permissions (code);
