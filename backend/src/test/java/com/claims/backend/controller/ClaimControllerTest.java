package com.claims.backend.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.claims.backend.TestcontainersConfiguration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * POST /api/claims against a real PostgreSQL with the seeded accounts and policies
 * (db/seed/V3). Tokens are faked here: their subject is the seeded users.id.
 * Real sign-in tokens are tested in AuthControllerTest.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ClaimControllerTest {

    // Seeded in V3__sample_accounts.sql
    static final String SG_CLAIMANT = "10000000-0000-0000-0000-000000000001";
    static final String SG_REVIEWER = "20000000-0000-0000-0000-000000000001";
    static final String SG_MOTOR_POLICY = "30000000-0000-0000-0000-000000000001";
    static final String SG_PROPERTY_POLICY = "30000000-0000-0000-0000-000000000002";
    static final String SG_LAPSED_POLICY = "30000000-0000-0000-0000-000000000003";
    static final String MY_MOTOR_POLICY = "30000000-0000-0000-0000-000000000004";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    static RequestPostProcessor signedInAs(String userId, String role) {
        return jwt().jwt(j -> j.subject(userId)).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    /** Yesterday in Singapore: inside the seeded policies' cover. */
    static String yesterday() {
        return OffsetDateTime.now(ZoneOffset.ofHours(8)).minusDays(1).withNano(0).toString();
    }

    static String motorClaim(String policyId, String lossCause) {
        return """
            {
              "policyId": "%s",
              "lossCause": "%s",
              "incidentAt": "%s",
              "incidentLocation": "PIE towards Changi, near exit 9",
              "description": "Rear-ended in slow traffic.",
              "claimedAmount": 2450.50,
              "motor": {
                "driverName": "Wei Ling Tan",
                "driverIsPolicyholder": true,
                "thirdPartyInvolved": true,
                "thirdPartyDetails": "Grey van, SGX 1234 A",
                "policeReportNo": "SPF-2026-1201"
              }
            }
            """.formatted(policyId, lossCause, yesterday());
    }

    @Test
    void claimantSubmitsMotorClaim() throws Exception {
        var body = mvc.perform(post("/api/claims").with(signedInAs(SG_CLAIMANT, "CLAIMANT"))
                .contentType(MediaType.APPLICATION_JSON).content(motorClaim(SG_MOTOR_POLICY, "COLLISION")))
            .andExpect(status().isCreated())
            .andExpect(header().string("Location", org.hamcrest.Matchers.startsWith("/api/claims/")))
            .andExpect(jsonPath("$.claimNumber").value(org.hamcrest.Matchers.matchesPattern("SG-MOT-\\d{4}-\\d{6}")))
            .andExpect(jsonPath("$.status").value("SUBMITTED"))
            .andExpect(jsonPath("$.currencyCode").value("SGD"))
            .andExpect(jsonPath("$.policyNumber").value("POL-SG-M-0001"))
            .andReturn().getResponse().getContentAsString();

        var id = UUID.fromString(body.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1"));
        var claim = jdbc.queryForMap(
            "SELECT status_code, sub_status_code, created_by, claim_type FROM claims WHERE id = ?", id);
        assertThat(claim).containsEntry("status_code", "SUBMITTED").containsEntry("sub_status_code", "RECEIVED")
            .containsEntry("claim_type", "MOTOR");
        assertThat(claim.get("created_by")).hasToString(SG_CLAIMANT);   // audited as the claimant, not SYSTEM
        assertThat(jdbc.queryForObject("SELECT count(*) FROM motor_claim_details WHERE claim_id = ?", Integer.class, id))
            .isOne();
        assertThat(jdbc.queryForList("SELECT event_type FROM claim_events WHERE claim_id = ?", String.class, id))
            .containsExactly("SUBMITTED");
        // The email job may already have sent it.
        var email = jdbc.queryForMap("SELECT event_code, status, recipient_email FROM notifications WHERE claim_id = ?", id);
        assertThat(email).containsEntry("event_code", "CLAIM_SUBMITTED").containsEntry("recipient_email", "claimant.sg@example.com");
        assertThat(email.get("status")).isIn("PENDING", "PUBLISHED", "SENT");
    }

    @Test
    void claimNumbersCountUp() throws Exception {
        var numbers = new ArrayList<String>();
        for (var i = 0; i < 2; i++) {
            var body = mvc.perform(post("/api/claims").with(signedInAs(SG_CLAIMANT, "CLAIMANT"))
                    .contentType(MediaType.APPLICATION_JSON).content(motorClaim(SG_MOTOR_POLICY, "WINDSCREEN")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
            numbers.add(body.replaceAll(".*\"claimNumber\":\"([^\"]+)\".*", "$1"));
        }
        var first = Integer.parseInt(numbers.get(0).substring(numbers.get(0).lastIndexOf('-') + 1));
        var second = Integer.parseInt(numbers.get(1).substring(numbers.get(1).lastIndexOf('-') + 1));
        assertThat(second).isEqualTo(first + 1);
    }

    @Test
    void claimantSubmitsPropertyClaim() throws Exception {
        var json = """
            {
              "policyId": "%s",
              "lossCause": "WATER_DAMAGE",
              "incidentAt": "%s",
              "incidentLocation": "Kitchen",
              "description": "Burst pipe under the sink.",
              "property": { "damagedItems": "Cabinets, flooring", "habitable": true, "emergencyRepairsDone": true }
            }
            """.formatted(SG_PROPERTY_POLICY, yesterday());
        mvc.perform(post("/api/claims").with(signedInAs(SG_CLAIMANT, "CLAIMANT"))
                .contentType(MediaType.APPLICATION_JSON).content(json))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.claimNumber").value(org.hamcrest.Matchers.matchesPattern("SG-PRP-\\d{4}-\\d{6}")))
            .andExpect(jsonPath("$.claimedAmount").doesNotExist());
    }

    @Test
    void lapsedPolicyIsRefused() throws Exception {
        mvc.perform(post("/api/claims").with(signedInAs(SG_CLAIMANT, "CLAIMANT"))
                .contentType(MediaType.APPLICATION_JSON).content(motorClaim(SG_LAPSED_POLICY, "COLLISION")))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("POLICY_NOT_ACTIVE"));
    }

    @Test
    void someoneElsesPolicyLooksMissing() throws Exception {
        mvc.perform(post("/api/claims").with(signedInAs(SG_CLAIMANT, "CLAIMANT"))
                .contentType(MediaType.APPLICATION_JSON).content(motorClaim(MY_MOTOR_POLICY, "COLLISION")))
            .andExpect(status().isNotFound());
    }

    @Test
    void lossCauseMustSuitTheClaimType() throws Exception {
        mvc.perform(post("/api/claims").with(signedInAs(SG_CLAIMANT, "CLAIMANT"))
                .contentType(MediaType.APPLICATION_JSON).content(motorClaim(SG_MOTOR_POLICY, "EARTHQUAKE")))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("INVALID_LOSS_CAUSE"));
    }

    @Test
    void detailsMustMatchThePolicyType() throws Exception {
        mvc.perform(post("/api/claims").with(signedInAs(SG_CLAIMANT, "CLAIMANT"))
                .contentType(MediaType.APPLICATION_JSON).content(motorClaim(SG_PROPERTY_POLICY, "FIRE")))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("DETAILS_DONT_MATCH_POLICY"));
    }

    @Test
    void incidentOutsideCoverIsRefused() throws Exception {
        var json = motorClaim(SG_MOTOR_POLICY, "COLLISION").replace(yesterday(), "2026-06-30T23:30:00+08:00");
        mvc.perform(post("/api/claims").with(signedInAs(SG_CLAIMANT, "CLAIMANT"))
                .contentType(MediaType.APPLICATION_JSON).content(json))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("INCIDENT_OUTSIDE_COVER"));
    }

    @Test
    void missingFieldsAreListed() throws Exception {
        mvc.perform(post("/api/claims").with(signedInAs(SG_CLAIMANT, "CLAIMANT"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"policyId\": \"" + SG_MOTOR_POLICY + "\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors.lossCause").exists())
            .andExpect(jsonPath("$.errors.incidentAt").exists())
            .andExpect(jsonPath("$.errors.description").exists());
    }

    @Test
    void staffCannotSubmitClaims() throws Exception {
        mvc.perform(post("/api/claims").with(signedInAs(SG_REVIEWER, "SG_REVIEWER"))
                .contentType(MediaType.APPLICATION_JSON).content(motorClaim(SG_MOTOR_POLICY, "COLLISION")))
            .andExpect(status().isForbidden());
    }

    @Test
    void signInIsRequired() throws Exception {
        mvc.perform(post("/api/claims")
                .contentType(MediaType.APPLICATION_JSON).content(motorClaim(SG_MOTOR_POLICY, "COLLISION")))
            .andExpect(status().isUnauthorized());
    }
}
