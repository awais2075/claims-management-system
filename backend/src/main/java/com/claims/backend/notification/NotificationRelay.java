package com.claims.backend.notification;

import com.claims.backend.model.enums.NotificationStatus;
import com.claims.backend.repository.ClaimRepository;
import com.claims.backend.repository.NotificationRepository;
import java.time.Clock;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Moves queued emails from the outbox table (D9) to the Kafka topic, then marks them
 * PUBLISHED. The outbox keeps D9's guarantees: no email for a change that rolled back,
 * and none lost while Kafka is down (rows stay PENDING and are published on a later run).
 *
 * <p>Safe to run on several app instances at once. Each email is claimed with
 * {@code FOR UPDATE SKIP LOCKED}, published, and marked PUBLISHED in one transaction, so every
 * instance takes different rows. If Kafka fails, the transaction rolls back and the row stays
 * PENDING. If the commit fails after Kafka acknowledged, the email is published again on a
 * later run; the consumer locks the row and skips emails already sent.
 */
@Component
@ConditionalOnBooleanProperty(name = "claims.notifications.enabled", matchIfMissing = true)
@ConditionalOnProperty(name = "claims.notifications.transport", havingValue = "kafka", matchIfMissing = true)
public class NotificationRelay {

    static final int BATCH_SIZE = 50;

    private static final Logger log = LoggerFactory.getLogger(NotificationRelay.class);

    private final NotificationRepository notifications;
    private final ClaimRepository claims;
    private final EmailComposer composer;
    private final KafkaTemplate<String, String> kafka;
    private final TransactionTemplate transaction;
    private final JsonMapper json;
    private final Clock clock;
    private final String topic;

    public NotificationRelay(NotificationRepository notifications, ClaimRepository claims, EmailComposer composer,
                             KafkaTemplate<String, String> kafka, TransactionTemplate transaction, JsonMapper json,
                             Clock clock, @Value("${claims.notifications.kafka.topic}") String topic) {
        this.notifications = notifications;
        this.claims = claims;
        this.composer = composer;
        this.kafka = kafka;
        this.transaction = transaction;
        this.json = json;
        this.clock = clock;
        this.topic = topic;
    }

    /** Publishes due emails, oldest first, up to a batch per run. Stops at the first Kafka failure and tries again next run. */
    @Scheduled(initialDelayString = "${claims.notifications.initial-delay:10s}",
               fixedDelayString = "${claims.notifications.poll-interval:15s}")
    public int publishDue() {
        var published = 0;
        while (published < BATCH_SIZE) {
            try {
                if (!Boolean.TRUE.equals(transaction.execute(status -> publishNext()))) {
                    break;
                }
            } catch (KafkaUnavailableException e) {
                log.warn("Kafka unavailable; due emails stay queued: {}", e.getCause().toString());
                break;
            }
            published++;
        }
        if (published > 0) {
            log.debug("Published {} email(s) to {}", published, topic);
        }
        return published;
    }

    /** Claims the next due email, publishes it and marks it PUBLISHED. False when none is due. */
    private boolean publishNext() {
        var notification = notifications.lockNextDue(clock.instant()).orElse(null);
        if (notification == null) {
            return false;
        }
        var claim = claims.findById(notification.getClaimId()).orElseThrow();
        var message = new EmailMessage(notification.getId(), claim.getId(), notification.getEventCode().name(),
            notification.getRecipientEmail(), notification.getSubject(), composer.body(notification, claim));
        try {
            kafka.send(topic, message.claimId().toString(), json.writeValueAsString(message)).get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new KafkaUnavailableException(e);
        }
        notification.setStatus(NotificationStatus.PUBLISHED);
        notification.setPublishedAt(clock.instant());
        return true;
    }

    /** Rolls back the claim on a row, so it stays PENDING for the next run. */
    private static final class KafkaUnavailableException extends RuntimeException {
        KafkaUnavailableException(Exception cause) {
            super(cause);
        }
    }
}
