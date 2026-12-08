package com.claims.backend.notification;

import com.claims.backend.observability.ClaimMetrics;
import com.claims.backend.model.Claim;
import com.claims.backend.model.Notification;
import com.claims.backend.model.enums.ClaimEventType;
import com.claims.backend.model.enums.NotificationStatus;
import com.claims.backend.repository.ClaimEventRepository;
import com.claims.backend.repository.ClaimRepository;
import com.claims.backend.repository.NotificationRepository;
import com.claims.backend.repository.UserRepository;
import com.claims.backend.service.ClaimLifecycle;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sends the queued emails from the outbox (D9, D22). Each email goes in its own transaction;
 * a failure is retried with back-off (1, 2, 4, 8 minutes) and given up after 5 tries.
 * The wording is written here, in English (D22). Runs on one instance; with several, claim
 * rows with SELECT ... FOR UPDATE SKIP LOCKED first.
 */
@Component
@ConditionalOnProperty(name = "claims.notifications.enabled", havingValue = "true", matchIfMissing = true)
public class NotificationSender {

    static final int MAX_ATTEMPTS = 5;

    private static final Logger log = LoggerFactory.getLogger(NotificationSender.class);

    private final NotificationRepository notifications;
    private final ClaimRepository claims;
    private final ClaimEventRepository events;
    private final UserRepository users;
    private final ClaimLifecycle lifecycle;
    private final EmailSender emailSender;
    private final TransactionTemplate transaction;
    private final ClaimMetrics metrics;
    private final Clock clock;

    public NotificationSender(NotificationRepository notifications, ClaimRepository claims, ClaimEventRepository events,
                              UserRepository users, ClaimLifecycle lifecycle, EmailSender emailSender,
                              TransactionTemplate transaction, ClaimMetrics metrics, Clock clock) {
        this.notifications = notifications;
        this.claims = claims;
        this.events = events;
        this.users = users;
        this.lifecycle = lifecycle;
        this.emailSender = emailSender;
        this.transaction = transaction;
        this.metrics = metrics;
        this.clock = clock;
    }

    @Scheduled(initialDelayString = "${claims.notifications.initial-delay:10s}",
               fixedDelayString = "${claims.notifications.poll-interval:15s}")
    public void sendDue() {
        var due = notifications.findTop50ByStatusAndNextAttemptAtLessThanEqualOrderByNextAttemptAtAsc(
            NotificationStatus.PENDING, clock.instant());
        for (var notification : due) {
            transaction.executeWithoutResult(status -> sendOne(notification.getId()));
        }
    }

    void sendOne(UUID notificationId) {
        var notification = notifications.findById(notificationId).orElseThrow();
        if (notification.getStatus() != NotificationStatus.PENDING) {
            return;
        }
        notification.setAttempts((short) (notification.getAttempts() + 1));
        try {
            var claim = claims.findById(notification.getClaimId()).orElseThrow();
            emailSender.send(notification.getRecipientEmail(), notification.getSubject(), body(notification, claim));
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

    String body(Notification notification, Claim claim) {
        var name = users.findById(notification.getRecipientId()).map(u -> u.getFullName()).orElse("there");
        var number = claim.getClaimNumber();
        var text = switch (notification.getEventCode()) {
            case CLAIM_SUBMITTED -> """
                We've received your claim %s. We'll review it and let you know if we need anything else.
                You can follow its progress in the claims portal.""".formatted(number);
            case DOCUMENTS_REQUIRED -> """
                We need more documents to continue with your claim %s:

                %s

                Please upload them in the claims portal.""".formatted(number, latestRequest(claim));
            case CLAIM_SETTLED -> """
                Good news: your claim %s has been approved for %s %s.""".formatted(number,
                claim.getApprovedAmount(), claim.getCurrencyCode());
            case CLAIM_REJECTED -> {
                var reason = ClaimLifecycle.FRAUD_SUSPECTED.equals(claim.getSubStatusCode()) ? null
                    : events.findFirstByClaimIdAndEventTypeOrderByCreatedAtDescIdDesc(claim.getId(), ClaimEventType.STATUS_CHANGED)
                        .map(e -> e.getReason()).orElse(null);
                yield "We're sorry: we can't accept your claim %s.%s\nIf you have questions, reply to this email."
                    .formatted(number, reason == null ? "" : "\n\nReason: " + reason);
            }
        };
        return "Dear %s,\n\n%s\n\nClaims team".formatted(name, text);
    }

    private String latestRequest(Claim claim) {
        return events.findFirstByClaimIdAndEventTypeOrderByCreatedAtDescIdDesc(claim.getId(), ClaimEventType.DOCUMENT_REQUESTED)
            .map(e -> lifecycle.fromJson(e.getDetails()))
            .map(d -> String.valueOf(d.get("message")))
            .orElse("See the claims portal for details.");
    }
}
