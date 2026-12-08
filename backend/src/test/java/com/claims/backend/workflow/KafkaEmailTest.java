package com.claims.backend.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.claims.backend.notification.EmailMessage;
import com.claims.backend.notification.EmailSender;
import com.claims.backend.notification.NotificationRelay;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import tools.jackson.databind.json.JsonMapper;

/** Emails through Kafka: outbox -> topic -> consumer, retries, dead-letter topic, duplicates. */
@Import(KafkaEmailTest.RecordingSenderConfig.class)
class KafkaEmailTest extends ApiTestSupport {

    static final String SYSTEM = "00000000-0000-0000-0000-000000000001";
    static final String CLAIMANT_SG = "10000000-0000-0000-0000-000000000001";

    @Autowired
    NotificationRelay relay;

    @Autowired
    RecordingEmailSender sender;

    @Autowired
    KafkaTemplate<String, String> kafka;

    @Autowired
    ConsumerFactory<String, String> consumerFactory;

    @Autowired
    JsonMapper json;

    UUID claimId;

    @BeforeEach
    void someClaim() throws Exception {
        // A real claim to queue test emails against.
        claimId = UUID.fromString(submitSgMotorClaim());
    }

    @Test
    void emailGoesThroughKafkaAndIsSentOnce() throws Exception {
        var id = queueEmail("claimant.sg@example.com");
        relay.publishDue();
        await().atMost(Duration.ofSeconds(20)).until(() -> status(id).equals("SENT"));

        assertThat(jdbc.queryForObject("SELECT published_at IS NOT NULL FROM notifications WHERE id = ?", Boolean.class, id)).isTrue();
        assertThat(jdbc.queryForObject("SELECT attempts FROM notifications WHERE id = ?", Integer.class, id)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
            "SELECT count(*) FROM claim_events WHERE claim_id = ? AND event_type = 'NOTIFICATION_SENT' AND details->>'notificationId' = ?",
            Integer.class, claimId, id.toString())).isEqualTo(1);

        // The same message delivered again (at-least-once) doesn't send a second email.
        var before = sender.count();
        var message = new EmailMessage(id, claimId, "CLAIM_SUBMITTED", "claimant.sg@example.com", "Again", "Body");
        kafka.send("claims.notifications.email", claimId.toString(), json.writeValueAsString(message)).get();
        Thread.sleep(2000);
        assertThat(sender.count()).isEqualTo(before);
    }

    @Test
    void bouncingEmailIsRetriedThenGivenUpOnTheDeadLetterTopic() {
        var id = queueEmail("bounce@example.invalid");
        relay.publishDue();
        await().atMost(Duration.ofSeconds(30)).until(() -> status(id).equals("FAILED"));

        assertThat(jdbc.queryForObject("SELECT attempts FROM notifications WHERE id = ?", Integer.class, id)).isEqualTo(5);
        assertThat(jdbc.queryForObject("SELECT last_error FROM notifications WHERE id = ?", String.class, id))
            .contains("Mailbox unavailable");
        assertThat(deadLetters()).anyMatch(payload -> payload.contains(id.toString()));
    }

    @Test
    void outboxRowsStayQueuedUntilPublished() {
        var id = queueEmail("claimant.sg@example.com");
        assertThat(status(id)).isEqualTo("PENDING");
        relay.publishDue();
        await().atMost(Duration.ofSeconds(20)).until(() -> List.of("PUBLISHED", "SENT").contains(status(id)));
    }

    private UUID queueEmail(String to) {
        return jdbc.queryForObject("""
            INSERT INTO notifications (claim_id, recipient_id, recipient_email, event_code, subject, created_by, updated_by)
            VALUES (?, ?::uuid, ?, 'CLAIM_SUBMITTED', 'Test email', ?::uuid, ?::uuid) RETURNING id""",
            UUID.class, claimId, CLAIMANT_SG, to, SYSTEM, SYSTEM);
    }

    private String status(UUID id) {
        return jdbc.queryForObject("SELECT status FROM notifications WHERE id = ?", String.class, id);
    }

    private List<String> deadLetters() {
        // The app's consumer factory, so it reaches the test's Kafka container.
        try (var consumer = consumerFactory.createConsumer("dlt-reader-" + UUID.randomUUID(), "dlt-reader")) {
            consumer.subscribe(List.of("claims.notifications.email-dlt"));
            // A consumer may only be used from one thread, so poll here rather than in await().
            var payloads = new CopyOnWriteArrayList<String>();
            var deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
            while (payloads.isEmpty() && System.nanoTime() < deadline) {
                consumer.poll(Duration.ofMillis(500)).forEach(r -> payloads.add(r.value()));
            }
            return payloads;
        }
    }

    /** Records sends; addresses starting with "bounce" fail, like a mailbox that doesn't exist. */
    static class RecordingEmailSender implements EmailSender {
        private final List<String> sent = new CopyOnWriteArrayList<>();

        @Override
        public void send(String to, String subject, String body) {
            if (to.startsWith("bounce")) {
                throw new IllegalStateException("Mailbox unavailable: " + to);
            }
            sent.add(to + "|" + subject);
        }

        int count() {
            return sent.size();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class RecordingSenderConfig {
        @Bean
        @Primary
        RecordingEmailSender recordingEmailSender() {
            return new RecordingEmailSender();
        }
    }
}
