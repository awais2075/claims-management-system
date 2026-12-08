package com.claims.backend.notification;

import java.util.UUID;

/**
 * One email on the Kafka topic. Self-contained (recipient, subject and body are in the
 * message), so a separate email service could consume the topic; {@code notificationId}
 * ties it back to the outbox row. Keyed by claim id, so a claim's emails stay in order.
 */
public record EmailMessage(UUID notificationId, UUID claimId, String eventCode, String to, String subject, String body) {
}
