package com.claims.backend.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.claims.backend.observability.BacklogMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** Request ids and access/event logs, and the business metrics. */
@ExtendWith(OutputCaptureExtension.class)
class ObservabilityTest extends ApiTestSupport {

    @Autowired
    MeterRegistry registry;

    @Autowired
    BacklogMetrics backlog;

    @Test
    void everyRequestGetsAnIdThatIsLoggedWithTheUser(CapturedOutput output) throws Exception {
        var token = token("reviewer.sg@example.com");
        mvc.perform(get("/api/claims").header("Authorization", "Bearer " + token).header("X-Request-Id", "trace-abc-12345"))
            .andExpect(status().isOk()).andExpect(header().string("X-Request-Id", "trace-abc-12345"));
        // An unsafe id from the caller is replaced, never logged.
        var replaced = mvc.perform(get("/api/claims").header("Authorization", "Bearer " + token)
                .header("X-Request-Id", "bad id\nforged log line"))
            .andReturn().getResponse().getHeader("X-Request-Id");
        assertThat(replaced).hasSize(36).doesNotContain("forged");

        var reviewerId = "20000000-0000-0000-0000-000000000001";
        assertThat(output.getOut()).containsPattern("\\[trace-abc-12345 " + reviewerId + "\\] .*GET /api/claims 200 \\d+ms")
            .doesNotContain("forged log line");
        // Without a token: still logged, with no user.
        mvc.perform(get("/api/claims").header("X-Request-Id", "anon-request-1")).andExpect(status().isUnauthorized());
        assertThat(output.getOut()).containsPattern("\\[anon-request-1 \\] .*GET /api/claims 401");
    }

    @Test
    void claimWorkIsCountedAndLogged(CapturedOutput output) throws Exception {
        var submitted = count("claims.events", "type", "SUBMITTED");
        var moves = count("claims.transitions", "to", "UNDER_REVIEW");
        var signIns = count("auth.signins", "outcome", "SUCCESS");

        var id = submitSgMotorClaim();
        postAs("reviewer.sg@example.com", null, "/api/claims/{id}/pick-up", id).andExpect(status().isOk());
        postAs("claimant.sg@example.com", "{\"reason\":\"Changed my mind\"}", "/api/claims/{id}/withdrawal", id)
            .andExpect(status().isOk());
        // A refused move is not counted.
        var refusedMoves = count("claims.transitions", "to", "PENDING_APPROVAL");
        postAs("reviewer.sg@example.com", "{\"toSubStatus\":\"PENDING_APPROVAL\"}", "/api/claims/{id}/transitions", id)
            .andExpect(status().is4xxClientError());

        assertThat(count("claims.events", "type", "SUBMITTED")).isEqualTo(submitted + 1);
        assertThat(count("claims.transitions", "to", "UNDER_REVIEW")).isEqualTo(moves + 1);
        assertThat(count("claims.transitions", "to", "PENDING_APPROVAL")).isEqualTo(refusedMoves);
        assertThat(count("auth.signins", "outcome", "SUCCESS")).isGreaterThanOrEqualTo(signIns);
        assertThat(registry.find("claims.time.to.close").tag("outcome", "WITHDRAWN").timer()).isNotNull()
            .satisfies(t -> assertThat(t.count()).isPositive());

        var number = jdbc.queryForObject("SELECT claim_number FROM claims WHERE id = ?::uuid", String.class, id);
        assertThat(output.getOut()).contains("Claim " + number + " SUBMITTED")
            .contains("Claim " + number + " STATUS_CHANGED RECEIVED -> UNDER_REVIEW");
    }

    @Test
    void backlogGaugesCountOpenClaimsAndTheOutbox() throws Exception {
        submitSgMotorClaim();
        backlog.refresh();
        var received = registry.find("claims.open").tags("market", "SG", "stage", "RECEIVED").gauge();
        assertThat(received).isNotNull();
        assertThat(received.value()).isPositive();
        assertThat(registry.find("claims.open").tags("market", "PH", "stage", "PENDING_APPROVAL").gauge())
            .as("empty stages show 0 rather than disappearing").isNotNull();
        assertThat(registry.find("claims.waiting").tag("market", "SG").gauge().value()).isPositive();
        assertThat(registry.find("claims.open.oldest.age").tag("market", "SG").gauge().value()).isGreaterThanOrEqualTo(0);
        assertThat(registry.find("notifications.outbox").tag("status", "PENDING").gauge()).isNotNull();
    }

    private double count(String name, String tag, String value) {
        return registry.find(name).tag(tag, value).counters().stream().mapToDouble(c -> c.count()).sum();
    }
}
