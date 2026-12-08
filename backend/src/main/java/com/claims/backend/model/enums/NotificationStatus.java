package com.claims.backend.model.enums;

/**
 * Delivery state of a queued email (D9). Stored as text.
 * PENDING in the outbox, PUBLISHED to Kafka, then SENT, or FAILED after the last retry.
 */
public enum NotificationStatus {
    PENDING, PUBLISHED, SENT, FAILED
}
