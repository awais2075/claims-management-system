package com.claims.backend.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Outstanding liability on open claims (GET /api/reports/exposure). */
class ExposureTest extends ApiTestSupport {

    static final String SUPERVISOR = "supervisor.sg@example.com";
    static final String REVIEWER = "reviewer.sg@example.com";
    static final String SURVEYOR_ID = "20000000-0000-0000-0000-000000000002";

    @Test
    void openClaimsAreEstimatedInTheMarketsCurrency() throws Exception {
        var before = exposure();

        // Claimed 8,500 on a policy with 60,000 cover and 600 excess: 7,900.
        var id = submitSgMotorClaim();
        var after = exposure();
        assertThat(JsonPath.<String>read(after, "$.currencyCode")).isEqualTo("SGD");
        assertThat(estimate(after, id)).isEqualByComparingTo("7900.00");
        assertThat(JsonPath.<List<String>>read(after, "$.claims[?(@.claimId == '%s')].basis".formatted(id))).containsExactly("CLAIMED");
        assertThat(amount(after, "$.total").subtract(amount(before, "$.total"))).isEqualByComparingTo("7900.00");
        assertThat(count(after, "$.openClaims") - count(before, "$.openClaims")).isEqualTo(1);
        assertThat(count(after, "$.byBasis.CLAIMED.count") - count(before, "$.byBasis.CLAIMED.count")).isEqualTo(1);
        assertThat(count(after, "$.bySubStatus.RECEIVED.count") - count(before, "$.bySubStatus.RECEIVED.count")).isEqualTo(1);

        // A completed survey assessed at 3,000 replaces the claimed amount: 2,400.
        jdbc.update("""
            INSERT INTO claim_surveys (claim_id, surveyor_id, completed_at, findings, assessed_amount, created_by, updated_by)
            VALUES (?::uuid, ?::uuid, now(), 'Bumper only', 3000, ?::uuid, ?::uuid)""", id, SURVEYOR_ID, SURVEYOR_ID, SURVEYOR_ID);
        var assessed = exposure();
        assertThat(estimate(assessed, id)).isEqualByComparingTo("2400.00");
        assertThat(JsonPath.<List<String>>read(assessed, "$.claims[?(@.claimId == '%s')].basis".formatted(id))).containsExactly("ASSESSED");

        // Closed claims are no longer outstanding.
        postAs(REVIEWER, null, "/api/claims/{id}/pick-up", id).andExpect(status().isOk());
        postAs(REVIEWER, "{\"toSubStatus\":\"NOT_COVERED\",\"reason\":\"Racing is excluded\"}", "/api/claims/{id}/transitions", id)
            .andExpect(status().isOk());
        var closed = exposure();
        assertThat(JsonPath.<List<Object>>read(closed, "$.claims[?(@.claimId == '%s')]".formatted(id))).isEmpty();
        assertThat(amount(closed, "$.total")).isEqualByComparingTo(amount(before, "$.total"));
    }

    @Test
    void onlyTheMarketsSupervisorSeesExposure() throws Exception {
        getAs(REVIEWER, "/api/reports/exposure?market=SG").andExpect(status().isForbidden());
        getAs(SUPERVISOR, "/api/reports/exposure?market=MY").andExpect(status().isForbidden());
        getAs(SUPERVISOR, "/api/reports/exposure?market=SG").andExpect(status().isOk())
            .andExpect(jsonPath("$.market").value("SG"));
    }

    private String exposure() throws Exception {
        return body(getAs(SUPERVISOR, "/api/reports/exposure?market=SG").andExpect(status().isOk()));
    }

    private static BigDecimal estimate(String report, String claimId) {
        List<Number> values = JsonPath.read(report, "$.claims[?(@.claimId == '%s')].estimate".formatted(claimId));
        assertThat(values).hasSize(1);
        return new BigDecimal(values.getFirst().toString());
    }

    private static BigDecimal amount(String report, String path) {
        return new BigDecimal(JsonPath.<Number>read(report, path).toString());
    }

    private static long count(String report, String path) {
        try {
            return JsonPath.<Number>read(report, path).longValue();
        } catch (com.jayway.jsonpath.PathNotFoundException e) {
            return 0;
        }
    }
}
