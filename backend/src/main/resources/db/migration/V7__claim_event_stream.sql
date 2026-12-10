-- Claim events published to Kafka (topic claims.events) for other systems.
--
-- The trail (claim_events) stays append-only (D7): it is never updated, so it can't
-- carry a "published" flag. Instead every new trail row gets an outbox row in the same
-- transaction, filled by a trigger so no writer can forget it. The relay publishes
-- unpublished rows in order per claim and sets published_at.
CREATE TABLE claim_event_outbox (
    event_id     uuid        PRIMARY KEY REFERENCES claim_events (id),
    claim_id     uuid        NOT NULL REFERENCES claims (id),
    published_at timestamptz,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    created_by   uuid        NOT NULL REFERENCES users (id),
    updated_by   uuid        NOT NULL REFERENCES users (id)
);
-- What the relay looks for: claims with events still to publish, oldest first.
CREATE INDEX claim_event_outbox_unpublished_ix ON claim_event_outbox (claim_id, created_at)
    WHERE published_at IS NULL;

CREATE FUNCTION claim_events_to_outbox() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO claim_event_outbox (event_id, claim_id, created_at, updated_at, created_by, updated_by)
    VALUES (NEW.id, NEW.claim_id, NEW.created_at, NEW.created_at, NEW.created_by, NEW.created_by);
    RETURN NEW;
END;
$$;
CREATE TRIGGER claim_events_to_outbox
    AFTER INSERT ON claim_events
    FOR EACH ROW EXECUTE FUNCTION claim_events_to_outbox();

-- Events recorded before this migration are published too, so consumers can build
-- their view from the whole history.
INSERT INTO claim_event_outbox (event_id, claim_id, created_at, updated_at, created_by, updated_by)
SELECT id, claim_id, created_at, created_at, created_by, created_by FROM claim_events;

-- Team performance read model (D27). Written only by the consumer of claims.events,
-- from the event payload alone; one row per person per event, so a redelivered event
-- is ignored. In production this would live in a separate reporting service.
CREATE TABLE team_activity (
    event_id    uuid        NOT NULL,
    staff_id    uuid        NOT NULL,
    claim_id    uuid        NOT NULL,
    market_code char(2)     NOT NULL,
    activity    text        NOT NULL CHECK (activity IN ('STARTED', 'HANDED_OFF', 'APPROVED', 'REJECTED')),
    occurred_at timestamptz NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    created_by  uuid        NOT NULL DEFAULT '00000000-0000-0000-0000-000000000001' REFERENCES users (id),
    updated_by  uuid        NOT NULL DEFAULT '00000000-0000-0000-0000-000000000001' REFERENCES users (id),
    PRIMARY KEY (event_id, staff_id)
);
CREATE INDEX team_activity_market_ix ON team_activity (market_code, occurred_at);
