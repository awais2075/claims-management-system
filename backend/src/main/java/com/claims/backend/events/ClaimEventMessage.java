package com.claims.backend.events;

import java.time.Instant;
import java.util.UUID;

/**
 * One claim trail event as published on {@code claims.events}, keyed by claim id.
 *
 * <p>Carries codes and ids only: free text (reasons, notes) and amounts stay in the claims
 * database, so the topic holds no personal data beyond ids. Consumers read
 * {@code schemaVersion}; fields are only ever added, and a breaking change means a new
 * version. Delivery is at-least-once, so consumers dedupe by {@code eventId}.
 *
 * @param toStatus the claimant-facing status of {@code toSubStatus}, e.g. SETTLED or REJECTED
 * @param actorId  who did it: the event's {@code created_by}
 */
public record ClaimEventMessage(
    int schemaVersion,
    UUID eventId,
    UUID claimId,
    String claimNumber,
    String marketCode,
    String claimType,
    String eventType,
    String fromSubStatus,
    String toSubStatus,
    String toStatus,
    UUID fromAssigneeId,
    UUID toAssigneeId,
    UUID actorId,
    Instant occurredAt) {

    public static final int SCHEMA_VERSION = 1;
}
