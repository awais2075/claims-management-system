package com.claims.backend.notification;

import com.claims.backend.model.Notification;
import com.claims.backend.model.enums.ClaimEventType;
import com.claims.backend.model.enums.NotificationStatus;
import com.claims.backend.observability.ClaimMetrics;
import com.claims.backend.repository.ClaimRepository;
import com.claims.backend.repository.NotificationRepository;
import com.claims.backend.service.ClaimLifecycle;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sends the queued emails straight from the outbox, without Kafka
 * ({@code claims.notifications.transport=direct}; the default is Kafka, see
 * {@link NotificationRelay}). Each email goes in its own transaction; a failure is retried
 * with back-off (1, 2, 4, 8 minutes) and given up after 5 tries. Safe on several instances:
 * each email is claimed with {@code FOR UPDATE SKIP LOCKED}, so only one instance sends it.
 */
@Component
@ConditionalOnBooleanProperty(name = "claims.notifications.enabled", matchIfMissing = true)
@ConditionalOnProperty(name = "claims.notifications.transport", havingValue = "direct")
public class NotificationSender {

    static final int MAX_ATTEMPTS = 5;
    static final int BATCH_SIZE = 50;

    private static final Logger log = LoggerFactory.getLogger(NotificationSender.class);

    private final NotificationRepository notifications;
    private final ClaimRepository claims;
    private final ClaimLifecycle lifecycle;
    private final EmailComposer composer;
    private final EmailSender emailSender;
    private final TransactionTemplate transaction;
    private final ClaimMetrics metrics;
    private final Clock clock;

    public NotificationSender(NotificationRepository notifications, ClaimRepository claims, ClaimLifecycle lifecycle,
                              EmailComposer composer, EmailSender emailSender, TransactionTemplate transaction,
                              ClaimMetrics metrics, Clock clock) {
        this.notifications = notifications;
        this.claims = claims;
        this.lifecycle = lifecycle;
        this.composer = composer;
        this.emailSender = emailSender;
        this.transaction = transaction;
        this.metrics = metrics;
        this.clock = clock;
    }

    @Scheduled(initialDelayString = "${claims.notifications.initial-delay:10s}",
               fixedDelayString = "${claims.notifications.poll-interval:15s}")
    public void sendDue() {
        for (var sent = 0; sent < BATCH_SIZE; sent++) {
            var claimed = transaction.execute(status -> notifications.lockNextDue(clock.instant())
                .map(notification -> {
                    sendOne(notification);
                    return true;
                })
                .orElse(false));
            if (!Boolean.TRUE.equals(claimed)) {
                return;
            }
        }
    }

    /** Sends one claimed (locked, PENDING) email; on failure schedules a retry or gives up. */
    void sendOne(Notification notification) {
        notification.setAttempts((short) (notification.getAttempts() + 1));
        try {
            var claim = claims.findById(notification.getClaimId()).orElseThrow();
            emailSender.send(notification.getRecipientEmail(), notification.getSubject(), composer.body(notification, claim));
            notification.setStatus(NotificationStatus.SENT);
            notification.setSentAt(clock.instant());
            notification.setLastError(null);
            lifecycle.record(claim.getId(), ClaimEventType.NOTIFICATION_SENT, e -> e.setDetails(lifecycle.toJson(Map.of(
                "notificationId", notification.getId().toString(), "eventCode", notification.getEventCode().name()))));
            metrics.email(notification.getEventCode().name(), "SENT");
        } catch (RuntimeException e) {
            notification.setLastError(e.getClass().getSimpleName() + ": " + e.getMessage());
            if (notification.getAttempts() >= MAX_ATTEMPTS) {
                notification.setStatus(NotificationStatus.FAILED);
                metrics.email(notification.getEventCode().name(), "FAILED");
                log.warn("Gave up on email {} after {} tries", notification.getId(), notification.getAttempts(), e);
            } else {
                var wait = Duration.ofMinutes(1L << (notification.getAttempts() - 1));
                notification.setNextAttemptAt(clock.instant().plus(wait));
                metrics.email(notification.getEventCode().name(), "RETRY");
                log.warn("Email {} failed, retrying in {}", notification.getId(), wait, e);
            }
        }
    }
}
