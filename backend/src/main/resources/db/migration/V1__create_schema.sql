-- V1: schema for the claims management portal (docs/db-design.md).
-- 19 tables. Every table has the four audit columns (D21); created_by and
-- updated_by point to users. Primary keys are UUID v7 (PostgreSQL 18 uuidv7()).
-- Claim types, loss causes, roles and permissions are not tables: they come from
-- application.yml and Keycloak (D23, D25).

-- ---------------------------------------------------------------------------
-- Users and markets
-- ---------------------------------------------------------------------------

-- users comes first: every table's created_by and updated_by point to it.
CREATE TABLE users (
    id            uuid        PRIMARY KEY DEFAULT uuidv7(),
    user_type     text        NOT NULL CHECK (user_type IN ('CLAIMANT', 'STAFF', 'SYSTEM')),
    email         text        NOT NULL,
    external_id   text        UNIQUE,          -- Keycloak user id (D25); null for SYSTEM
    full_name     text        NOT NULL,
    phone         text,
    home_market   char(2)     NOT NULL,        -- FK added after markets exists
    employee_code text        UNIQUE,
    status        text        NOT NULL CHECK (status IN ('ACTIVE', 'INACTIVE', 'LOCKED')),
    last_login_at timestamptz,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    created_by    uuid        NOT NULL REFERENCES users (id),
    updated_by    uuid        NOT NULL REFERENCES users (id),
    CONSTRAINT users_employee_code_staff_only CHECK ((user_type = 'STAFF') = (employee_code IS NOT NULL))
);
CREATE UNIQUE INDEX users_email_lower_uk ON users (lower(email));
CREATE TABLE markets (
    code          char(2)     PRIMARY KEY,     -- ISO country code, also the claim number prefix
    name          text        NOT NULL,
    currency_code char(3)     NOT NULL,
    active        boolean     NOT NULL DEFAULT true,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    created_by   uuid        NOT NULL REFERENCES users (id),
    updated_by   uuid        NOT NULL REFERENCES users (id)
);

INSERT INTO users (id, user_type, email, full_name, home_market, status, created_by, updated_by)
VALUES ('00000000-0000-0000-0000-000000000001', 'SYSTEM', 'system@claims.local', 'System', 'SG', 'ACTIVE',
        '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001');

-- users.home_market -> markets: added NOT VALID because the markets rows only arrive
-- in V2; V2 validates it once they exist.
ALTER TABLE users
    ADD CONSTRAINT users_home_market_fkey FOREIGN KEY (home_market) REFERENCES markets (code) NOT VALID;

-- ---------------------------------------------------------------------------
-- Approval limits (D16): one plain number per staff role, no market, no currency.
-- ---------------------------------------------------------------------------
CREATE TABLE approval_limits (
    role_code  text          PRIMARY KEY,     -- REVIEWER, SUPERVISOR: matches Keycloak roles
    max_amount numeric(18,2),                  -- null means no upper limit
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    created_by   uuid        NOT NULL REFERENCES users (id),
    updated_by   uuid        NOT NULL REFERENCES users (id)
);

-- ---------------------------------------------------------------------------
-- Policies (pre-seeded, D15): one policy covers one vehicle or one property.
-- ---------------------------------------------------------------------------
CREATE TABLE policies (
    id              uuid          PRIMARY KEY DEFAULT uuidv7(),
    policy_number   text          NOT NULL UNIQUE,
    policyholder_id uuid          NOT NULL REFERENCES users (id),
    market_code     char(2)       NOT NULL REFERENCES markets (code),
    claim_type      text          NOT NULL CHECK (claim_type IN ('MOTOR', 'PROPERTY')),
    status          text          NOT NULL CHECK (status IN ('ACTIVE', 'LAPSED', 'CANCELLED')),
    start_date      date          NOT NULL,
    end_date        date          NOT NULL,
    sum_insured     numeric(18,2) NOT NULL,
    deductible      numeric(18,2) NOT NULL,
    currency_code   char(3)       NOT NULL,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    created_by   uuid        NOT NULL REFERENCES users (id),
    updated_by   uuid        NOT NULL REFERENCES users (id),
    CONSTRAINT policies_dates_ck CHECK (end_date >= start_date),
    -- Targets for the composite foreign keys below.
    CONSTRAINT policies_id_type_uk UNIQUE (id, claim_type),
    CONSTRAINT policies_claim_match_uk UNIQUE (id, policyholder_id, market_code, claim_type)
);
CREATE INDEX policies_policyholder_ix ON policies (policyholder_id);

CREATE TABLE policy_motor_vehicles (
    policy_id       uuid     PRIMARY KEY,
    claim_type      text     NOT NULL DEFAULT 'MOTOR' CHECK (claim_type = 'MOTOR'),
    registration_no text     NOT NULL,
    make            text     NOT NULL,
    model           text     NOT NULL,
    year            smallint NOT NULL,
    chassis_no      text,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    created_by   uuid        NOT NULL REFERENCES users (id),
    updated_by   uuid        NOT NULL REFERENCES users (id),
    -- Only a MOTOR policy can have a vehicle.
    CONSTRAINT policy_motor_vehicles_policy_fkey FOREIGN KEY (policy_id, claim_type) REFERENCES policies (id, claim_type)
);

CREATE TABLE policy_properties (
    policy_id      uuid PRIMARY KEY,
    claim_type     text NOT NULL DEFAULT 'PROPERTY' CHECK (claim_type = 'PROPERTY'),
    property_type  text NOT NULL CHECK (property_type IN ('RESIDENTIAL', 'COMMERCIAL')),
    address_line1  text NOT NULL,
    address_line2  text,
    city           text NOT NULL,
    state_province text,
    postal_code    text NOT NULL,
    ownership      text NOT NULL CHECK (ownership IN ('OWNER', 'TENANT', 'LANDLORD')),
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    created_by   uuid        NOT NULL REFERENCES users (id),
    updated_by   uuid        NOT NULL REFERENCES users (id),
    -- Only a PROPERTY policy can have a property.
    CONSTRAINT policy_properties_policy_fkey FOREIGN KEY (policy_id, claim_type) REFERENCES policies (id, claim_type)
);

-- ---------------------------------------------------------------------------
-- Status and sub-status (D5, D6)
-- ---------------------------------------------------------------------------
CREATE TABLE claim_statuses (
    code text PRIMARY KEY,                   -- what the claimant sees
    name text NOT NULL,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    created_by   uuid        NOT NULL REFERENCES users (id),
    updated_by   uuid        NOT NULL REFERENCES users (id)
);

CREATE TABLE claim_sub_statuses (
    code        text    PRIMARY KEY,         -- the internal step
    status_code text    NOT NULL REFERENCES claim_statuses (code),
    name        text    NOT NULL,
    is_terminal boolean NOT NULL DEFAULT false,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    created_by   uuid        NOT NULL REFERENCES users (id),
    updated_by   uuid        NOT NULL REFERENCES users (id),
    -- Lets claims check that status_code matches its sub-status.
    CONSTRAINT claim_sub_statuses_code_status_uk UNIQUE (code, status_code)
);

CREATE TABLE claim_status_transitions (
    from_sub_status     text    NOT NULL REFERENCES claim_sub_statuses (code),
    to_sub_status       text    NOT NULL REFERENCES claim_sub_statuses (code),
    required_permission text,                -- from application.yml (D25); null = claimant action
    notification_event  text    CHECK (notification_event IN ('CLAIM_SUBMITTED', 'DOCUMENTS_REQUIRED', 'CLAIM_SETTLED', 'CLAIM_REJECTED')),
    requires_reason     boolean NOT NULL DEFAULT false,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    created_by   uuid        NOT NULL REFERENCES users (id),
    updated_by   uuid        NOT NULL REFERENCES users (id),
    PRIMARY KEY (from_sub_status, to_sub_status),
    CONSTRAINT claim_status_transitions_not_self_ck CHECK (from_sub_status <> to_sub_status)
);

-- ---------------------------------------------------------------------------
-- Claims
-- ---------------------------------------------------------------------------
CREATE TABLE claims (
    id                uuid          PRIMARY KEY DEFAULT uuidv7(),
    claim_number      text          NOT NULL UNIQUE,   -- e.g. SG-MOT-2026-000123
    policy_id         uuid          NOT NULL,
    claimant_id       uuid          NOT NULL REFERENCES users (id),
    market_code       char(2)       NOT NULL REFERENCES markets (code),
    claim_type        text          NOT NULL CHECK (claim_type IN ('MOTOR', 'PROPERTY')),
    loss_cause        text          NOT NULL,          -- checked against application.yml (D23)
    incident_at       timestamptz   NOT NULL,
    incident_location text          NOT NULL,
    description       text          NOT NULL,
    claimed_amount    numeric(18,2),
    approved_amount   numeric(18,2),
    approved_by       uuid          REFERENCES users (id),
    approved_at       timestamptz,
    currency_code     char(3)       NOT NULL,
    status_code       text          NOT NULL REFERENCES claim_statuses (code),
    sub_status_code   text          NOT NULL REFERENCES claim_sub_statuses (code),
    closed_at         timestamptz,
    version           integer       NOT NULL DEFAULT 0,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    created_by   uuid        NOT NULL REFERENCES users (id),
    updated_by   uuid        NOT NULL REFERENCES users (id),
    -- A claimant can only claim on their own policy, in its market and of its type (D15).
    CONSTRAINT claims_policy_match_fkey FOREIGN KEY (policy_id, claimant_id, market_code, claim_type)
        REFERENCES policies (id, policyholder_id, market_code, claim_type),
    -- status_code always matches the sub-status's status (D5).
    CONSTRAINT claims_status_match_fkey FOREIGN KEY (sub_status_code, status_code)
        REFERENCES claim_sub_statuses (code, status_code),
    CONSTRAINT claims_id_type_uk UNIQUE (id, claim_type)
);
CREATE INDEX claims_queue_ix ON claims (market_code, status_code, sub_status_code);
CREATE INDEX claims_claimant_ix ON claims (claimant_id, created_at DESC);
CREATE INDEX claims_policy_incident_ix ON claims (policy_id, incident_at);

CREATE TABLE claim_number_sequences (
    market_code char(2)  NOT NULL REFERENCES markets (code),
    claim_type  text     NOT NULL CHECK (claim_type IN ('MOTOR', 'PROPERTY')),
    year        smallint NOT NULL,
    last_value  integer  NOT NULL DEFAULT 0,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    created_by   uuid        NOT NULL REFERENCES users (id),
    updated_by   uuid        NOT NULL REFERENCES users (id),
    PRIMARY KEY (market_code, claim_type, year)
);

CREATE TABLE motor_claim_details (
    claim_id               uuid    PRIMARY KEY,
    claim_type             text    NOT NULL DEFAULT 'MOTOR' CHECK (claim_type = 'MOTOR'),
    driver_name            text    NOT NULL,
    driver_license_no      text,
    driver_is_policyholder boolean NOT NULL,
    third_party_involved   boolean NOT NULL,
    third_party_details    text,
    police_report_no       text,
    preferred_workshop     text,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    created_by   uuid        NOT NULL REFERENCES users (id),
    updated_by   uuid        NOT NULL REFERENCES users (id),
    CONSTRAINT motor_claim_details_claim_fkey FOREIGN KEY (claim_id, claim_type) REFERENCES claims (id, claim_type)
);

CREATE TABLE property_claim_details (
    claim_id               uuid    PRIMARY KEY,
    claim_type             text    NOT NULL DEFAULT 'PROPERTY' CHECK (claim_type = 'PROPERTY'),
    damaged_items          text    NOT NULL,
    is_habitable           boolean,
    emergency_repairs_done boolean NOT NULL,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    created_by   uuid        NOT NULL REFERENCES users (id),
    updated_by   uuid        NOT NULL REFERENCES users (id),
    CONSTRAINT property_claim_details_claim_fkey FOREIGN KEY (claim_id, claim_type) REFERENCES claims (id, claim_type)
);

-- ---------------------------------------------------------------------------
-- Assignment and trail (D7, D8)
-- ---------------------------------------------------------------------------
CREATE TABLE claim_assignments (
    id              uuid        PRIMARY KEY DEFAULT uuidv7(),
    claim_id        uuid        NOT NULL REFERENCES claims (id),
    assignee_id     uuid        NOT NULL REFERENCES users (id),
    assignment_role text        NOT NULL CHECK (assignment_role IN ('REVIEWER', 'SURVEYOR', 'SUPERVISOR')),
    assignment_type text        NOT NULL CHECK (assignment_type IN ('PICKED_UP', 'ASSIGNED', 'REASSIGNED')),
    ended_at        timestamptz,
    end_reason      text        CHECK (end_reason IN ('RELEASED', 'REASSIGNED', 'COMPLETED', 'USER_DEACTIVATED')),
    note            text,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    created_by   uuid        NOT NULL REFERENCES users (id),
    updated_by   uuid        NOT NULL REFERENCES users (id),
    CONSTRAINT claim_assignments_end_ck CHECK ((ended_at IS NULL) = (end_reason IS NULL)),
    CONSTRAINT claim_assignments_note_ck CHECK (assignment_type <> 'REASSIGNED' OR note IS NOT NULL)
);
-- At most one active person per role on a claim.
CREATE UNIQUE INDEX claim_assignments_active_uk ON claim_assignments (claim_id, assignment_role) WHERE ended_at IS NULL;
CREATE INDEX claim_assignments_assignee_ix ON claim_assignments (assignee_id) WHERE ended_at IS NULL;

CREATE TABLE claim_events (
    id                  uuid    PRIMARY KEY DEFAULT uuidv7(),
    claim_id            uuid    NOT NULL REFERENCES claims (id),
    event_type          text    NOT NULL CHECK (event_type IN ('SUBMITTED', 'STATUS_CHANGED', 'PICKED_UP', 'RELEASED',
                                    'REASSIGNED', 'DOCUMENT_REQUESTED', 'DOCUMENT_UPLOADED', 'SURVEY_SCHEDULED',
                                    'SURVEY_COMPLETED', 'CLAIM_APPROVED', 'APPROVAL_REFUSED_OVER_LIMIT', 'NOTE_ADDED',
                                    'NOTIFICATION_SENT', 'AMOUNT_CHANGED')),
    from_sub_status     text    REFERENCES claim_sub_statuses (code),
    to_sub_status       text    REFERENCES claim_sub_statuses (code),
    from_assignee_id    uuid    REFERENCES users (id),
    to_assignee_id      uuid    REFERENCES users (id),
    reason              text,
    details             jsonb,
    visible_to_claimant boolean NOT NULL DEFAULT false,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    created_by   uuid        NOT NULL REFERENCES users (id),
    updated_by   uuid        NOT NULL REFERENCES users (id)
);
CREATE INDEX claim_events_claim_ix ON claim_events (claim_id, created_at);

-- The trail is append-only (D7): refuse every UPDATE and DELETE, whoever runs it.
CREATE FUNCTION claim_events_append_only() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'claim_events is append-only: % is not allowed', TG_OP;
END;
$$;
CREATE TRIGGER claim_events_append_only
    BEFORE UPDATE OR DELETE ON claim_events
    FOR EACH ROW EXECUTE FUNCTION claim_events_append_only();

-- ---------------------------------------------------------------------------
-- Documents, surveys, notes
-- ---------------------------------------------------------------------------
CREATE TABLE claim_documents (
    id              uuid   PRIMARY KEY DEFAULT uuidv7(),
    claim_id        uuid   NOT NULL REFERENCES claims (id),
    document_type   text   NOT NULL CHECK (document_type IN ('PHOTO', 'POLICE_REPORT', 'REPAIR_QUOTE', 'INVOICE',
                                'OWNERSHIP_PROOF', 'SURVEY_REPORT', 'OTHER')),
    file_name       text   NOT NULL,
    content_type    text   NOT NULL,
    size_bytes      bigint NOT NULL CHECK (size_bytes >= 0),
    storage_key     text   NOT NULL UNIQUE,     -- the file itself is in object storage
    checksum_sha256 text   NOT NULL,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    created_by   uuid        NOT NULL REFERENCES users (id),
    updated_by   uuid        NOT NULL REFERENCES users (id)
);
CREATE INDEX claim_documents_claim_ix ON claim_documents (claim_id);

CREATE TABLE claim_surveys (
    id                 uuid          PRIMARY KEY DEFAULT uuidv7(),
    claim_id           uuid          NOT NULL REFERENCES claims (id),
    surveyor_id        uuid          NOT NULL REFERENCES users (id),
    scheduled_at       timestamptz,
    location           text,
    completed_at       timestamptz,
    findings           text,
    assessed_amount    numeric(18,2),
    report_document_id uuid          REFERENCES claim_documents (id),
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    created_by   uuid        NOT NULL REFERENCES users (id),
    updated_by   uuid        NOT NULL REFERENCES users (id)
);
CREATE INDEX claim_surveys_claim_ix ON claim_surveys (claim_id);

CREATE TABLE claim_notes (
    id       uuid PRIMARY KEY DEFAULT uuidv7(),
    claim_id uuid NOT NULL REFERENCES claims (id),
    body     text NOT NULL,                   -- staff only; the author is created_by
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    created_by   uuid        NOT NULL REFERENCES users (id),
    updated_by   uuid        NOT NULL REFERENCES users (id)
);
CREATE INDEX claim_notes_claim_ix ON claim_notes (claim_id);

-- ---------------------------------------------------------------------------
-- Notifications: email outbox (D9). Wording is in the backend code (D22).
-- ---------------------------------------------------------------------------
CREATE TABLE notifications (
    id              uuid        PRIMARY KEY DEFAULT uuidv7(),
    claim_id        uuid        NOT NULL REFERENCES claims (id),
    recipient_id    uuid        NOT NULL REFERENCES users (id),
    recipient_email text        NOT NULL,
    event_code      text        NOT NULL CHECK (event_code IN ('CLAIM_SUBMITTED', 'DOCUMENTS_REQUIRED', 'CLAIM_SETTLED', 'CLAIM_REJECTED')),
    subject         text        NOT NULL,   -- the subject line actually sent
    status          text        NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'SENT', 'FAILED')),
    attempts        smallint    NOT NULL DEFAULT 0,
    next_attempt_at timestamptz NOT NULL DEFAULT now(),
    sent_at         timestamptz,
    last_error      text,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    created_by   uuid        NOT NULL REFERENCES users (id),
    updated_by   uuid        NOT NULL REFERENCES users (id)
);
-- Picks the next emails to send.
CREATE INDEX notifications_pending_ix ON notifications (next_attempt_at) WHERE status = 'PENDING';
CREATE INDEX notifications_claim_ix ON notifications (claim_id);
