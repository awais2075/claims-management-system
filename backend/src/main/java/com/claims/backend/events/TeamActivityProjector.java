package com.claims.backend.events;

import java.sql.Timestamp;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Consumer of {@code claims.events} that builds the team performance read model
 * ({@code team_activity}, D27).
 *
 * <p>Stands in for a separate reporting service: it uses the event payload only and never
 * reads the claim tables. Each event becomes zero or more facts about a staff member:
 * <ul>
 *   <li>STARTED: picked up a claim, or was given it by a reassignment;</li>
 *   <li>HANDED_OFF: released it, or had it reassigned away;</li>
 *   <li>APPROVED / REJECTED: moved it to a settled or rejected status;</li>
 *   <li>REFUSED_OVER_LIMIT: tried to approve an amount above their approval limit.</li>
 * </ul>
 * Facts are inserted with {@code ON CONFLICT DO NOTHING} on (event, person), so a redelivered
 * event changes nothing. Figures are computed when read, so the order facts arrive in doesn't
 * matter.
 */
@Component
@ConditionalOnBooleanProperty(name = "claims.events.enabled", matchIfMissing = true)
public class TeamActivityProjector {

    private static final Logger log = LoggerFactory.getLogger(TeamActivityProjector.class);

    private final JdbcTemplate jdbc;
    private final JsonMapper json;

    public TeamActivityProjector(JdbcTemplate jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @KafkaListener(topics = "${claims.events.topic}", groupId = "${claims.events.team-performance-group-id}")
    public void on(String payload) {
        var event = json.readValue(payload, ClaimEventMessage.class);
        if (event.schemaVersion() > ClaimEventMessage.SCHEMA_VERSION) {
            log.warn("Skipping claim event {} with unknown schema version {}", event.eventId(), event.schemaVersion());
            return;
        }
        switch (event.eventType()) {
            case "PICKED_UP" -> fact(event, event.toAssigneeId(), "STARTED");
            case "REASSIGNED" -> {
                fact(event, event.fromAssigneeId(), "HANDED_OFF");
                fact(event, event.toAssigneeId(), "STARTED");
            }
            case "RELEASED" -> fact(event, event.fromAssigneeId(), "HANDED_OFF");
            case "APPROVAL_REFUSED_OVER_LIMIT" -> fact(event, event.actorId(), "REFUSED_OVER_LIMIT");
            case "STATUS_CHANGED" -> {
                if ("SETTLED".equals(event.toStatus())) {
                    fact(event, event.actorId(), "APPROVED");
                } else if ("REJECTED".equals(event.toStatus())) {
                    fact(event, event.actorId(), "REJECTED");
                }
            }
            default -> {
                // Other events don't change team performance.
            }
        }
    }

    private void fact(ClaimEventMessage event, UUID staffId, String activity) {
        if (staffId == null) {
            return;
        }
        jdbc.update("""
            INSERT INTO team_activity (event_id, staff_id, claim_id, market_code, activity, occurred_at)
            VALUES (?, ?, ?, ?, ?, ?)
            ON CONFLICT (event_id, staff_id) DO NOTHING""",
            event.eventId(), staffId, event.claimId(), event.marketCode(), activity, Timestamp.from(event.occurredAt()));
    }
}
