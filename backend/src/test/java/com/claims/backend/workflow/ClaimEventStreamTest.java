package com.claims.backend.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.claims.backend.events.ClaimEventMessage;
import com.claims.backend.events.ClaimEventRelay;
import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import tools.jackson.databind.json.JsonMapper;

/** The claim trail on claims.events (D27), and the team performance view its consumer builds. */
class ClaimEventStreamTest extends ApiTestSupport {

    static final String REVIEWER = "reviewer.sg@example.com";
    static final String REVIEWER_2 = "reviewer.sgmy@example.com";
    static final String SUPERVISOR = "supervisor.sg@example.com";
    static final String TOPIC = "claims.events";

    @Autowired
    ClaimEventRelay relay;

    @Autowired
    KafkaTemplate<String, String> kafka;

    @Autowired
    ConsumerFactory<String, String> consumerFactory;

    @Autowired
    JsonMapper json;

    @Test
    void claimActivityReachesTheTopicInOrderAndBuildsTeamPerformance() throws Exception {
        String reviewerId = JsonPath.read(body(getAs(REVIEWER, "/api/auth/me")), "$.id");
        String reviewer2Id = JsonPath.read(body(getAs(REVIEWER_2, "/api/auth/me")), "$.id");
        drainOutbox();
        var before = performance();

        // Rejected by the reviewer.
        var rejected = submitSgMotorClaim();
        postAs(REVIEWER, null, "/api/claims/{id}/pick-up", rejected).andExpect(status().isOk());
        postAs(REVIEWER, "{\"toSubStatus\":\"NOT_COVERED\",\"reason\":\"Racing is excluded\"}",
            "/api/claims/{id}/transitions", rejected).andExpect(status().isOk());

        // Refused above the reviewer's limit, then approved within it.
        var approved = submitSgMotorClaim();
        postAs(REVIEWER, null, "/api/claims/{id}/pick-up", approved).andExpect(status().isOk());
        postAs(REVIEWER, "{\"toSubStatus\":\"PENDING_APPROVAL\"}", "/api/claims/{id}/transitions", approved)
            .andExpect(status().isOk());
        postAs(REVIEWER, "{\"approvedAmount\":6000}", "/api/claims/{id}/approval", approved)
            .andExpect(status().isUnprocessableContent());
        postAs(REVIEWER, "{\"approvedAmount\":3000}", "/api/claims/{id}/approval", approved).andExpect(status().isOk());

        // Reassigned by the supervisor from the reviewer to the second reviewer.
        var reassigned = submitSgMotorClaim();
        postAs(REVIEWER, null, "/api/claims/{id}/pick-up", reassigned).andExpect(status().isOk());
        postAs(SUPERVISOR, "{\"role\":\"REVIEWER\",\"assigneeId\":\"%s\",\"reason\":\"Balancing load\"}".formatted(reviewer2Id),
            "/api/claims/{id}/reassignment", reassigned).andExpect(status().isOk());

        // Two relays at once, as with two app instances.
        var start = new CountDownLatch(1);
        var relays = List.of(
            CompletableFuture.supplyAsync(() -> publishAfter(start)),
            CompletableFuture.supplyAsync(() -> publishAfter(start)));
        start.countDown();
        for (var r : relays) {
            r.get(60, TimeUnit.SECONDS);
        }

        // Each claim's events are on the topic once each, in the trail's order.
        var claims = List.of(rejected, approved, reassigned);
        var onTopic = readTopic(claims, claims.stream().mapToInt(this::trailSize).sum());
        for (var claim : claims) {
            var trail = jdbc.queryForList("SELECT id FROM claim_events WHERE claim_id = ?::uuid ORDER BY created_at, id",
                UUID.class, claim);
            assertThat(onTopic.stream().filter(m -> m.claimId().toString().equals(claim)).map(ClaimEventMessage::eventId))
                .as("events of claim %s", claim).containsExactlyElementsOf(trail);
        }

        // The consumer turns them into team performance.
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            var after = performance();
            assertThat(count(after, reviewerId, "claimsTaken") - count(before, reviewerId, "claimsTaken")).isEqualTo(3);
            assertThat(count(after, reviewerId, "rejected") - count(before, reviewerId, "rejected")).isEqualTo(1);
            assertThat(count(after, reviewerId, "approved") - count(before, reviewerId, "approved")).isEqualTo(1);
            assertThat(count(after, reviewerId, "handedOff") - count(before, reviewerId, "handedOff")).isEqualTo(1);
            assertThat(count(after, reviewerId, "refusedOverLimit") - count(before, reviewerId, "refusedOverLimit")).isEqualTo(1);
            assertThat(count(after, reviewer2Id, "claimsTaken") - count(before, reviewer2Id, "claimsTaken")).isEqualTo(1);
        });
        List<Object> hours = JsonPath.read(performance(), "$.members[?(@.staffId == '%s')].avgHoursToDecide".formatted(reviewerId));
        assertThat(hours).singleElement().isNotNull();
    }

    @Test
    void aRedeliveredEventIsCountedOnce() throws Exception {
        String reviewerId = JsonPath.read(body(getAs(REVIEWER, "/api/auth/me")), "$.id");
        var claimId = UUID.randomUUID();
        var rejection = message(claimId, reviewerId, "REJECTED");
        var marker = message(claimId, reviewerId, "SETTLED");
        // Same key, so same partition: once the marker is in, both copies of the rejection were handled.
        for (var m : List.of(rejection, rejection, marker)) {
            kafka.send(TOPIC, claimId.toString(), json.writeValueAsString(m)).get(10, TimeUnit.SECONDS);
        }
        await().atMost(Duration.ofSeconds(20)).until(() -> facts(marker.eventId()) == 1);
        assertThat(facts(rejection.eventId())).isEqualTo(1);
    }

    @Test
    void onlyTheMarketsSupervisorSeesTeamPerformance() throws Exception {
        getAs(SUPERVISOR, "/api/reports/team-performance?market=SG").andExpect(status().isOk())
            .andExpect(jsonPath("$.market").value("SG")).andExpect(jsonPath("$.days").value(30));
        getAs(REVIEWER, "/api/reports/team-performance?market=SG").andExpect(status().isForbidden());
        getAs(SUPERVISOR, "/api/reports/team-performance?market=MY").andExpect(status().isForbidden());
        getAs(SUPERVISOR, "/api/reports/team-performance?market=SG&days=0")
            .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("INVALID_DAYS"));
    }

    private ClaimEventMessage message(UUID claimId, String actorId, String toStatus) {
        return new ClaimEventMessage(ClaimEventMessage.SCHEMA_VERSION, UUID.randomUUID(), claimId, "SG-MOT-TEST",
            "SG", "MOTOR", "STATUS_CHANGED", "PENDING_APPROVAL", null, toStatus, null, null,
            UUID.fromString(actorId), Instant.now());
    }

    private int facts(UUID eventId) {
        return jdbc.queryForObject("SELECT count(*) FROM team_activity WHERE event_id = ?", Integer.class, eventId);
    }

    private int trailSize(String claimId) {
        return jdbc.queryForObject("SELECT count(*) FROM claim_events WHERE claim_id = ?::uuid", Integer.class, claimId);
    }

    private int publishAfter(CountDownLatch start) {
        try {
            start.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return relay.publishDue();
    }

    /** Publishes what's queued from earlier tests, so this test's figures start from a settled state. */
    private void drainOutbox() {
        await().atMost(Duration.ofSeconds(30)).until(() -> {
            relay.publishDue();
            return relay.unpublished() == 0;
        });
    }

    private String performance() throws Exception {
        return body(getAs(SUPERVISOR, "/api/reports/team-performance?market=SG").andExpect(status().isOk()));
    }

    private static long count(String report, String staffId, String field) {
        List<Number> values = JsonPath.read(report, "$.members[?(@.staffId == '%s')].%s".formatted(staffId, field));
        return values.isEmpty() ? 0 : values.getFirst().longValue();
    }

    /** Messages on the topic for these claims, read from the start with a fresh group. */
    private List<ClaimEventMessage> readTopic(List<String> claimIds, int expected) {
        try (var consumer = consumerFactory.createConsumer("events-reader-" + UUID.randomUUID(), "events-reader")) {
            consumer.subscribe(List.of(TOPIC));
            var found = new ArrayList<ClaimEventMessage>();
            var deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
            while (found.size() < expected && System.nanoTime() < deadline) {
                consumer.poll(Duration.ofMillis(500)).forEach(r -> {
                    if (claimIds.contains(r.key())) {
                        found.add(json.readValue(r.value(), ClaimEventMessage.class));
                    }
                });
            }
            // Give a duplicate the chance to show up.
            consumer.poll(Duration.ofSeconds(1)).forEach(r -> {
                if (claimIds.contains(r.key())) {
                    found.add(json.readValue(r.value(), ClaimEventMessage.class));
                }
            });
            return found;
        }
    }
}
