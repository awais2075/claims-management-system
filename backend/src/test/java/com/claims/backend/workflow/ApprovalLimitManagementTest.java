package com.claims.backend.workflow;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

/** Approval limits set in the app (D29): staff read them, supervisors set reviewers' limits. */
class ApprovalLimitManagementTest extends ApiTestSupport {

    static final String TH_LIMIT = "/api/approval-limits/{market}/{role}";

    @Test
    void staffSeeTheLimitsInTheirMarketsAndTheirOwnLimit() throws Exception {
        getAs("reviewer.sg@example.com", "/api/approval-limits").andExpect(status().isOk())
            .andExpect(jsonPath("$.limits[*].marketCode", everyItem(is("SG"))))
            .andExpect(jsonPath("$.limits[?(@.roleCode == 'REVIEWER')].maxAmount", hasItem(5000.0)))
            .andExpect(jsonPath("$.limits[*].editable", everyItem(is(false))))
            .andExpect(jsonPath("$.mine[0].marketCode").value("SG"))
            .andExpect(jsonPath("$.mine[0].currencyCode").value("SGD"))
            .andExpect(jsonPath("$.mine[0].maxAmount").value(5000.0));

        // A reviewer in two markets sees both, each in its own currency.
        getAs("reviewer.sgmy@example.com", "/api/approval-limits").andExpect(status().isOk())
            .andExpect(jsonPath("$.mine[*].currencyCode", hasItem("MYR")))
            .andExpect(jsonPath("$.mine[*].currencyCode", hasItem("SGD")));

        // Supervisors have no limit; surveyors don't approve, so they have no "mine".
        getAs("supervisor.sg@example.com", "/api/approval-limits")
            .andExpect(jsonPath("$.mine[0].maxAmount").doesNotExist());
        getAs("surveyor.sg@example.com", "/api/approval-limits").andExpect(status().isOk())
            .andExpect(jsonPath("$.mine.length()").value(0));

        // Limits are internal: claimants can't see them.
        getAs("claimant.sg@example.com", "/api/approval-limits").andExpect(status().isForbidden());
    }

    @Test
    void supervisorSetsTheReviewerLimitAndItAppliesAtOnce() throws Exception {
        var supervisor = "supervisor.th@example.com";
        getAs(supervisor, "/api/approval-limits")
            .andExpect(jsonPath("$.limits[?(@.roleCode == 'REVIEWER')].editable", hasItem(true)))
            .andExpect(jsonPath("$.limits[?(@.roleCode == 'SUPERVISOR')].editable", hasItem(false)));
        try {
            putAs(supervisor, "{\"maxAmount\":150000,\"reason\":\"Repair costs went up\"}", TH_LIMIT, "TH", "REVIEWER")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.maxAmount").value(150000))
                .andExpect(jsonPath("$.currencyCode").value("THB"))
                .andExpect(jsonPath("$.updatedBy.fullName").value("Pimchanok Thong"));

            getAs("reviewer.th@example.com", "/api/approval-limits")
                .andExpect(jsonPath("$.mine[0].maxAmount").value(150000.0))
                .andExpect(jsonPath("$.changes[0].oldMaxAmount").value(130000.0))
                .andExpect(jsonPath("$.changes[0].newMaxAmount").value(150000.0))
                .andExpect(jsonPath("$.changes[0].reason").value("Repair costs went up"))
                .andExpect(jsonPath("$.changes[0].changedBy.fullName").value("Pimchanok Thong"));

            // 140,000 THB was above the old limit and is within the new one.
            var claim = submitThMotorClaim();
            var reviewer = "reviewer.th@example.com";
            postAs(reviewer, null, "/api/claims/{id}/pick-up", claim).andExpect(status().isOk());
            postAs(reviewer, "{\"toSubStatus\":\"PENDING_APPROVAL\"}", "/api/claims/{id}/transitions", claim)
                .andExpect(status().isOk());
            postAs(reviewer, "{\"approvedAmount\":140000}", "/api/claims/{id}/approval", claim)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SETTLED"));

            // Setting the same value again is refused, so the history only holds real changes.
            putAs(supervisor, "{\"maxAmount\":150000,\"reason\":\"Again\"}", TH_LIMIT, "TH", "REVIEWER")
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("NO_CHANGE"));
        } finally {
            putAs(supervisor, "{\"maxAmount\":130000,\"reason\":\"Back to the seeded figure\"}", TH_LIMIT, "TH", "REVIEWER")
                .andExpect(status().isOk());
        }
    }

    @Test
    void onlyASupervisorInTheMarketSetsLimitsAndOnlyForLowerRoles() throws Exception {
        var body = "{\"maxAmount\":200000,\"reason\":\"Test\"}";
        // Not their own rank: the supervisors' limit stays a governance decision.
        putAs("supervisor.th@example.com", body, TH_LIMIT, "TH", "SUPERVISOR").andExpect(status().isForbidden());
        // Not another market.
        putAs("supervisor.th@example.com", body, TH_LIMIT, "SG", "REVIEWER").andExpect(status().isForbidden());
        // Not a reviewer, and not an admin: managing users is kept apart from approving money.
        putAs("reviewer.th@example.com", body, TH_LIMIT, "TH", "REVIEWER").andExpect(status().isForbidden());
        putAs("admin@example.com", body, TH_LIMIT, "TH", "REVIEWER").andExpect(status().isForbidden());
        // Surveyors don't approve, so they have no limit to set.
        putAs("supervisor.th@example.com", body, TH_LIMIT, "TH", "SURVEYOR")
            .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("ROLE_DOES_NOT_APPROVE"));
        // A reason and a positive amount are required; "no limit" can't be set here.
        putAs("supervisor.th@example.com", "{\"maxAmount\":200000}", TH_LIMIT, "TH", "REVIEWER")
            .andExpect(status().isBadRequest());
        putAs("supervisor.th@example.com", "{\"maxAmount\":0,\"reason\":\"Test\"}", TH_LIMIT, "TH", "REVIEWER")
            .andExpect(status().isBadRequest());
        putAs("supervisor.th@example.com", "{\"maxAmount\":null,\"reason\":\"Test\"}", TH_LIMIT, "TH", "REVIEWER")
            .andExpect(status().isBadRequest());

        Integer recorded = jdbc.queryForObject(
            "SELECT count(*) FROM approval_limit_changes WHERE market_code = 'TH' AND reason = 'Test'", Integer.class);
        org.junit.jupiter.api.Assertions.assertEquals(0, recorded);
    }

    /** A new TH motor claim by claimant.th (policy POL-TH-M-0008, in THB); returns its id. */
    String submitThMotorClaim() throws Exception {
        var json = """
            {"policyId":"30000000-0000-0000-0000-000000000008","lossCause":"COLLISION","incidentAt":"%s",
             "incidentLocation":"Sukhumvit Road","description":"Side-swiped by a truck.","claimedAmount":145000,
             "motor":{"driverName":"Somchai Prasert","driverIsPolicyholder":true,"thirdPartyInvolved":true}}
            """.formatted(OffsetDateTime.now(ZoneOffset.ofHours(7)).minusDays(1).withNano(0));
        return JsonPath.read(body(postAs("claimant.th@example.com", json, "/api/claims")
            .andExpect(status().isCreated())), "$.id");
    }
}
