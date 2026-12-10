package com.claims.backend.notification;

import com.claims.backend.model.enums.ClaimEventType;
import com.claims.backend.model.enums.NotificationStatus;
import com.claims.backend.observability.ClaimMetrics;
import com.claims.backend.repository.NotificationRepository;
import com.claims.backend.service.ClaimLifecycle;
import java.time.Clock;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.BackOff;
import org.springframework.kafka.annotation.DltHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.retrytopic.TopicSuffixingStrategy;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sends the emails from the Kafka topic. A failed send is retried on delayed retry topics
 * (by default 1, 2, 4 and 8 minutes, so 5 tries, as before Kafka) without holding up other
 * emails; after the last try the message goes to the dead-letter topic and the email is
 * marked FAILED.
 *
 * <p>Delivery is at least once: an email already marked SENT is skipped, so a message
 * delivered twice isn't sent twice. If the mail server accepts an email but the database
 * update then fails, that one email can be sent again.
 */
@Component
@ConditionalOnBooleanProperty(name = "claims.notifications.enabled", matchIfMissing = true)
@ConditionalOnProperty(name = "claims.notifications.transport", havingValue = "kafka", matchIfMissing = true)
public class EmailConsumer {

    private static final Logger log = LoggerFactory.getLogger(EmailConsumer.class);

    private final NotificationRepository notifications;
    private final ClaimLifecycle lifecycle;
    private final EmailSender emailSender;
    private final TransactionTemplate transaction;
    private final ClaimMetrics metrics;
    private final JsonMapper json;
    private final Clock clock;

    public EmailConsumer(NotificationRepository notifications, ClaimLifecycle lifecycle, EmailSender emailSender,
                         TransactionTemplate transaction, ClaimMetrics metrics, JsonMapper json, Clock clock) {
        this.notifications = notifications;
        this.lifecycle = lifecycle;
        this.emailSender = emailSender;
        this.transaction = transaction;
        this.metrics = metrics;
        this.json = json;
        this.clock = clock;
    }

    @RetryableTopic(
        attempts = "${claims.notifications.kafka.attempts:5}",
        backOff = @BackOff(delayString = "${claims.notifications.kafka.retry-delay-ms:60000}", multiplier = 2),
        numPartitions = "${claims.notifications.kafka.partitions:3}",
        topicSuffixingStrategy = TopicSuffixingStrategy.SUFFIX_WITH_INDEX_VALUE)
    @KafkaListener(topics = "${claims.notifications.kafka.topic}", groupId = "${claims.notifications.kafka.group-id}")
    public void send(String payload) {
        var message = json.readValue(payload, EmailMessage.class);
        try {
            transaction.executeWithoutResult(status -> deliver(message));
        } catch (RuntimeException e) {
            // Count the failed try in its own transaction (the one above rolled back), then let Kafka retry.
            transaction.executeWithoutResult(status -> notifications.findById(message.notificationId()).ifPresent(n -> {
                n.setAttempts((short) (n.getAttempts() + 1));
                n.setLastError(e.getClass().getSimpleName() + ": " + e.getMessage());
            }));
            metrics.email(message.eventCode(), "RETRY");
            log.warn("Email {} failed, will retry: {}", message.notificationId(), e.toString());
            throw e;
        }
    }

    private void deliver(EmailMessage message) {
        // Locked, so two deliveries of the same message (a duplicate, or one waiting on a retry
        // topic) can't both send: the second waits, then sees SENT. It also waits for the relay
        // to commit PUBLISHED, so that update isn't lost.
        var notification = notifications.findByIdForUpdate(message.notificationId()).orElse(null);
        if (notification == null || notification.getStatus() == NotificationStatus.SENT
                || notification.getStatus() == NotificationStatus.FAILED) {
            log.debug("Email {} already handled; skipped", message.notificationId());
            return;
        }
        emailSender.send(message.to(), message.subject(), message.body());
        notification.setAttempts((short) (notification.getAttempts() + 1));
        notification.setStatus(NotificationStatus.SENT);
        notification.setSentAt(clock.instant());
        notification.setLastError(null);
        lifecycle.record(message.claimId(), ClaimEventType.NOTIFICATION_SENT, e -> e.setDetails(lifecycle.toJson(Map.of(
            "notificationId", message.notificationId().toString(), "eventCode", message.eventCode()))));
        metrics.email(message.eventCode(), "SENT");
    }

    /** Every try failed: the email is given up on. The message stays on the dead-letter topic for inspection or replay. */
    @DltHandler
    public void giveUp(String payload) {
        var message = json.readValue(payload, EmailMessage.class);
        var lastError = transaction.execute(status -> notifications.findById(message.notificationId()).map(n -> {
            if (n.getStatus() != NotificationStatus.SENT) {
                n.setStatus(NotificationStatus.FAILED);
            }
            return n.getLastError();
        }).orElse(null));
        metrics.email(message.eventCode(), "FAILED");
        log.warn("Gave up on email {} after the last retry: {}", message.notificationId(), lastError);
    }
}
