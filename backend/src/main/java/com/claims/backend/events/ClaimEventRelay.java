package com.claims.backend.events;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Publishes the claim trail to {@code claims.events} (D27), from {@code claim_event_outbox}.
 *
 * <p>Works a claim at a time: it takes a transaction-scoped advisory lock on the claim, so
 * with several app instances only one publishes a given claim's events, and in the order they
 * happened. Other instances skip that claim and take the next. The claim's unpublished events
 * are sent in order and marked published in the same transaction. If Kafka fails, the
 * transaction rolls back and the claim is retried from its first unpublished event next run;
 * events Kafka already took are sent again, which consumers ignore by event id.
 */
@Component
@ConditionalOnBooleanProperty(name = "claims.events.enabled", matchIfMissing = true)
public class ClaimEventRelay {

    static final int CLAIMS_PER_RUN = 50;

    private static final Logger log = LoggerFactory.getLogger(ClaimEventRelay.class);

    private final JdbcTemplate jdbc;
    private final KafkaTemplate<String, String> kafka;
    private final TransactionTemplate transaction;
    private final JsonMapper json;
    private final Clock clock;
    private final String topic;

    public ClaimEventRelay(JdbcTemplate jdbc, KafkaTemplate<String, String> kafka, TransactionTemplate transaction,
                           JsonMapper json, Clock clock, @Value("${claims.events.topic}") String topic) {
        this.jdbc = jdbc;
        this.kafka = kafka;
        this.transaction = transaction;
        this.json = json;
        this.clock = clock;
        this.topic = topic;
    }

    /** Publishes unpublished events, claim by claim, oldest claim first. Returns how many were published. */
    @Scheduled(initialDelayString = "${claims.events.initial-delay:10s}",
               fixedDelayString = "${claims.events.poll-interval:5s}")
    public int publishDue() {
        var claimIds = jdbc.queryForList("""
            SELECT claim_id FROM claim_event_outbox
            WHERE published_at IS NULL
            GROUP BY claim_id
            ORDER BY min(created_at)
            LIMIT ?""", UUID.class, CLAIMS_PER_RUN);
        var published = 0;
        for (var claimId : claimIds) {
            try {
                var count = transaction.execute(status -> publishClaim(claimId));
                published += count == null ? 0 : count;
            } catch (KafkaUnavailableException e) {
                log.warn("Kafka unavailable; claim events stay queued: {}", e.getCause().toString());
                break;
            }
        }
        if (published > 0) {
            log.debug("Published {} claim event(s) to {}", published, topic);
        }
        return published;
    }

    /** Publishes one claim's unpublished events in order. 0 if another instance has the claim. */
    private int publishClaim(UUID claimId) {
        var mine = jdbc.queryForObject("SELECT pg_try_advisory_xact_lock(hashtextextended(?::text, 0))",
            Boolean.class, claimId.toString());
        if (!Boolean.TRUE.equals(mine)) {
            return 0;
        }
        // Read after taking the lock, so events published meanwhile by another instance aren't sent again.
        var messages = jdbc.query("""
            SELECT e.id, e.claim_id, c.claim_number, c.market_code, c.claim_type, e.event_type,
                   e.from_sub_status, e.to_sub_status, s.status_code AS to_status,
                   e.from_assignee_id, e.to_assignee_id, e.created_by, e.created_at
            FROM claim_event_outbox o
            JOIN claim_events e ON e.id = o.event_id
            JOIN claims c ON c.id = e.claim_id
            LEFT JOIN claim_sub_statuses s ON s.code = e.to_sub_status
            WHERE o.claim_id = ? AND o.published_at IS NULL
            ORDER BY e.created_at, e.id""", ClaimEventRelay::toMessage, claimId);
        for (var message : messages) {
            try {
                kafka.send(topic, claimId.toString(), json.writeValueAsString(message)).get(10, TimeUnit.SECONDS);
            } catch (Exception e) {
                if (e instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                throw new KafkaUnavailableException(e);
            }
        }
        var now = Timestamp.from(clock.instant());
        jdbc.update("UPDATE claim_event_outbox SET published_at = ?, updated_at = ? WHERE event_id = ANY (?)",
            now, now, messages.stream().map(ClaimEventMessage::eventId).toArray(UUID[]::new));
        return messages.size();
    }

    private static ClaimEventMessage toMessage(ResultSet rs, int row) throws SQLException {
        return new ClaimEventMessage(ClaimEventMessage.SCHEMA_VERSION,
            rs.getObject("id", UUID.class), rs.getObject("claim_id", UUID.class), rs.getString("claim_number"),
            rs.getString("market_code"), rs.getString("claim_type"), rs.getString("event_type"),
            rs.getString("from_sub_status"), rs.getString("to_sub_status"), rs.getString("to_status"),
            rs.getObject("from_assignee_id", UUID.class), rs.getObject("to_assignee_id", UUID.class),
            rs.getObject("created_by", UUID.class), rs.getTimestamp("created_at").toInstant());
    }

    /** Rolls back the claim's batch, so its events stay unpublished for the next run. */
    private static final class KafkaUnavailableException extends RuntimeException {
        KafkaUnavailableException(Exception cause) {
            super(cause);
        }
    }

    /** Events not yet on the topic: how far behind the stream is. */
    public long unpublished() {
        var count = jdbc.queryForObject("SELECT count(*) FROM claim_event_outbox WHERE published_at IS NULL", Long.class);
        return count == null ? 0 : count;
    }
}
