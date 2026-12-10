package com.claims.backend.workflow;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Business rules, who may see and do what, and the endpoints around the claim flow. */
class ClaimRulesAndAccessTest extends ApiTestSupport {

    @Autowired
    PasswordEncoder passwordEncoder;

    String pickedUpClaim() throws Exception {
        var id = submitSgMotorClaim();
        postAs("reviewer.sg@example.com", null, "/api/claims/{id}/pick-up", id).andExpect(status().isOk());
        return id;
    }

    @Test
    void approvalLimitsAreInTheMarketsCurrency() throws Exception {
        // SG: the reviewer's limit is 5,000 SGD.
        var sg = pickedUpClaim();
        postAs("reviewer.sg@example.com", "{\"toSubStatus\":\"PENDING_APPROVAL\"}", "/api/claims/{id}/transitions", sg)
            .andExpect(status().isOk());
        postAs("reviewer.sg@example.com", "{\"approvedAmount\":5500}", "/api/claims/{id}/approval", sg)
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("OVER_APPROVAL_LIMIT"))
            .andExpect(jsonPath("$.detail").value("5500 SGD is above your approval limit of 5000.00 SGD. A supervisor can approve it."));

        // ID: the same plain 5,000 used to mean Rp5,000; now it's Rp60,000,000.
        var id = submitIdMotorClaim();
        postAs("reviewer.id@example.com", null, "/api/claims/{id}/pick-up", id).andExpect(status().isOk());
        postAs("reviewer.id@example.com", "{\"toSubStatus\":\"PENDING_APPROVAL\"}", "/api/claims/{id}/transitions", id)
            .andExpect(status().isOk());
        postAs("reviewer.id@example.com", "{\"approvedAmount\":70000000}", "/api/claims/{id}/approval", id)
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.detail").value("70000000 IDR is above your approval limit of 60000000.00 IDR. A supervisor can approve it."));
        postAs("reviewer.id@example.com", "{\"approvedAmount\":8000000}", "/api/claims/{id}/approval", id)
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SETTLED"));
    }

    /** A new ID motor claim by claimant.id (policy POL-ID-M-0010, in IDR); returns its id. */
    String submitIdMotorClaim() throws Exception {
        var json = """
            {"policyId":"30000000-0000-0000-0000-000000000010","lossCause":"COLLISION","incidentAt":"%s",
             "incidentLocation":"Jalan Sudirman","description":"Rear-ended in traffic.","claimedAmount":9000000,
             "motor":{"driverName":"Budi Santoso","driverIsPolicyholder":true,"thirdPartyInvolved":true}}
            """.formatted(java.time.OffsetDateTime.now(java.time.ZoneOffset.ofHours(7)).minusDays(1).withNano(0));
        return JsonPath.read(body(postAs("claimant.id@example.com", json, "/api/claims")
            .andExpect(status().isCreated())), "$.id");
    }

    @Test
    void rejectionNeedsAReasonAndTheClaimantSeesIt() throws Exception {
        var id = pickedUpClaim();
        postAs("reviewer.sg@example.com", "{\"toSubStatus\":\"NOT_COVERED\"}", "/api/claims/{id}/transitions", id)
            .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("REASON_REQUIRED"));
        postAs("reviewer.sg@example.com", "{\"toSubStatus\":\"NOT_COVERED\",\"reason\":\"Racing is excluded\"}",
                "/api/claims/{id}/transitions", id)
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"));
        getAs("claimant.sg@example.com", "/api/claims/{id}", id)
            .andExpect(jsonPath("$.statusReason").value("Racing is excluded"));
        postAs("reviewer.sg@example.com", null, "/api/claims/{id}/pick-up", id)
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CLAIM_CLOSED"));
    }

    @Test
    void suspectedFraudIsNeverShownToTheClaimant() throws Exception {
        var id = pickedUpClaim();
        postAs("reviewer.sg@example.com", "{\"toSubStatus\":\"FRAUD_SUSPECTED\",\"reason\":\"Staged accident\"}",
            "/api/claims/{id}/transitions", id).andExpect(status().isOk());
        getAs("claimant.sg@example.com", "/api/claims/{id}", id)
            .andExpect(jsonPath("$.status").value("REJECTED"))
            .andExpect(jsonPath("$.statusReason").doesNotExist());
        getAs("claimant.sg@example.com", "/api/claims/{id}/timeline", id)
            .andExpect(jsonPath("$[*].message", not(hasItem("Staged accident"))));
    }

    @Test
    void movesThatNeedMoreInformationUseTheirOwnEndpoint() throws Exception {
        var id = pickedUpClaim();
        postAs("reviewer.sg@example.com", "{\"toSubStatus\":\"DOCUMENTS_REQUESTED\"}", "/api/claims/{id}/transitions", id)
            .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("USE_DEDICATED_ENDPOINT"));
        postAs("reviewer.sg@example.com", "{\"toSubStatus\":\"APPROVED\"}", "/api/claims/{id}/transitions", id)
            .andExpect(status().isUnprocessableContent());
        postAs("reviewer.sg@example.com", "{\"toSubStatus\":\"SURVEY_COMPLETED\"}", "/api/claims/{id}/transitions", id)
            .andExpect(status().isUnprocessableContent());
    }

    @Test
    void onlyThePersonWorkingOnItOrASupervisorCanMoveIt() throws Exception {
        var id = pickedUpClaim();
        postAs("reviewer.sgmy@example.com", "{\"toSubStatus\":\"PENDING_APPROVAL\"}", "/api/claims/{id}/transitions", id)
            .andExpect(status().isForbidden());
        postAs("supervisor.sg@example.com", "{\"toSubStatus\":\"PENDING_APPROVAL\"}", "/api/claims/{id}/transitions", id)
            .andExpect(status().isOk());
    }

    @Test
    void claimantWithdrawsAndCanNoLongerUpload() throws Exception {
        var id = pickedUpClaim();
        postAs("claimant.sg@example.com", "{\"reason\":\"Settled privately\"}", "/api/claims/{id}/withdrawal", id)
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("WITHDRAWN"))
            .andExpect(jsonPath("$.statusReason").value("Settled privately"));
        getAs("claimant.sg@example.com", "/api/claims/{id}/actions", id)
            .andExpect(jsonPath("$[*].action", not(hasItem("UPLOAD_DOCUMENT"))));
        postAs("reviewer.sg@example.com", "{\"reason\":\"x\"}", "/api/claims/{id}/withdrawal", id)
            .andExpect(status().isUnprocessableContent());
    }

    @Test
    void releaseSendsTheClaimBackToTheQueue() throws Exception {
        var id = pickedUpClaim();
        postAs("reviewer.sg@example.com", "{\"note\":\"Conflict of interest\"}", "/api/claims/{id}/release", id)
            .andExpect(status().isOk()).andExpect(jsonPath("$.assignees").isEmpty());
        getAs("reviewer.sgmy@example.com", "/api/claims?assignment=UNASSIGNED&market=SG&size=100")
            .andExpect(jsonPath("$.content[*].id", hasItem(id)));
        postAs("reviewer.sg@example.com", null, "/api/claims/{id}/release", id)
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_ASSIGNED"));
    }

    @Test
    void claimsAreOnlyVisibleToTheirClaimantAndStaffInTheirMarket() throws Exception {
        var id = submitSgMotorClaim();
        getAs("reviewer.my@example.com", "/api/claims/{id}", id).andExpect(status().isNotFound());
        getAs("claimant.my@example.com", "/api/claims/{id}", id).andExpect(status().isNotFound());
        getAs("reviewer.my@example.com", "/api/claims?size=100").andExpect(jsonPath("$.content[*].id", not(hasItem(id))));
        getAs("claimant.sg@example.com", "/api/claims?size=100").andExpect(jsonPath("$.content[*].id", hasItem(id)))
            .andExpect(jsonPath("$.content[0].subStatus").doesNotExist());
        getAs("reviewer.my@example.com", "/api/claims/{id}/pick-up", id).andExpect(status().isMethodNotAllowed());
    }

    @Test
    void listsOpenOrClosedClaims() throws Exception {
        var id = pickedUpClaim();
        getAs("supervisor.sg@example.com", "/api/claims?state=OPEN&size=100").andExpect(jsonPath("$.content[*].id", hasItem(id)));
        postAs("claimant.sg@example.com", "{\"reason\":\"No longer needed\"}", "/api/claims/{id}/withdrawal", id)
            .andExpect(status().isOk());
        getAs("supervisor.sg@example.com", "/api/claims?state=OPEN&size=100").andExpect(jsonPath("$.content[*].id", not(hasItem(id))));
        getAs("supervisor.sg@example.com", "/api/claims?state=CLOSED&size=100").andExpect(jsonPath("$.content[*].id", hasItem(id)));
        getAs("supervisor.sg@example.com", "/api/claims?state=SOMETIMES").andExpect(status().isUnprocessableContent());
    }

    @Test
    void notesAreForStaffOnly() throws Exception {
        var id = submitSgMotorClaim();
        postAs("reviewer.sg@example.com", "{\"body\":\"Called the workshop\"}", "/api/claims/{id}/notes", id)
            .andExpect(status().isCreated()).andExpect(jsonPath("$.author.fullName").value("Jia Hui Lim"));
        getAs("supervisor.sg@example.com", "/api/claims/{id}/notes", id).andExpect(jsonPath("$", hasSize(1)));
        getAs("claimant.sg@example.com", "/api/claims/{id}/notes", id).andExpect(status().isForbidden());
    }

    @Test
    void dashboardReferenceAndPolicies() throws Exception {
        getAs("claimant.sg@example.com", "/api/dashboard").andExpect(status().isOk())
            .andExpect(jsonPath("$.claimsByStatus").exists()).andExpect(jsonPath("$.waitingInQueue").doesNotExist());
        getAs("reviewer.sgmy@example.com", "/api/dashboard").andExpect(status().isOk())
            .andExpect(jsonPath("$.markets", hasSize(2))).andExpect(jsonPath("$.waitingInQueue").exists());

        getAs("claimant.sg@example.com", "/api/reference").andExpect(status().isOk())
            .andExpect(jsonPath("$.markets", hasSize(6)))
            .andExpect(jsonPath("$.claimTypes[?(@.code == 'MOTOR')].lossCauses[*].code", hasItem("COLLISION")))
            .andExpect(jsonPath("$.subStatuses").doesNotExist());
        getAs("reviewer.sg@example.com", "/api/reference")
            .andExpect(jsonPath("$.subStatuses", hasSize(15))).andExpect(jsonPath("$.rejectionReasons", hasSize(5)));

        getAs("claimant.sg@example.com", "/api/policies").andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(3)))
            .andExpect(jsonPath("$[*].vehicle.registrationNo", hasItem("SBA 1234 X")));
        getAs("claimant.my@example.com", "/api/policies/{id}", SG_MOTOR_POLICY).andExpect(status().isNotFound());
        getAs("reviewer.sg@example.com", "/api/staff?market=MY&role=REVIEWER").andExpect(status().isForbidden());
    }

    @Test
    void adminLocksAUserAndTheirTokenStopsWorking() throws Exception {
        var admin = "admin@example.com";
        var target = "reviewer.ph@example.com";
        String targetId = JsonPath.read(body(getAs(target, "/api/auth/me")), "$.id");
        getAs(admin, "/api/admin/users?type=STAFF&market=PH").andExpect(status().isOk())
            .andExpect(jsonPath("$.content[*].email", hasItem(target)));

        mvc.perform(put("/api/admin/users/{id}/status", targetId).header("Authorization", "Bearer " + token(admin))
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"LOCKED\",\"reason\":\"Security check\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("LOCKED"));
        getAs(target, "/api/claims").andExpect(status().isForbidden());

        mvc.perform(put("/api/admin/users/{id}/status", targetId).header("Authorization", "Bearer " + token(admin))
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"ACTIVE\",\"reason\":\"Cleared\"}"))
            .andExpect(status().isOk());
        getAs(target, "/api/claims").andExpect(status().isOk());

        mvc.perform(put("/api/admin/users/{id}/roles", targetId).header("Authorization", "Bearer " + token(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"grants\":[{\"marketCode\":\"PH\",\"roleCode\":\"REVIEWER\"},{\"marketCode\":\"PH\",\"roleCode\":\"SURVEYOR\"}]}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.grants", hasSize(2)));
        mvc.perform(put("/api/admin/users/{id}/roles", targetId).header("Authorization", "Bearer " + token(admin))
                .contentType(MediaType.APPLICATION_JSON).content("{\"grants\":[{\"marketCode\":\"PH\",\"roleCode\":\"REVIEWER\"}]}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.grants", hasSize(1)));
        getAs("reviewer.sg@example.com", "/api/admin/users").andExpect(status().isForbidden());
    }

    @Test
    void refreshAndChangePassword() throws Exception {
        var email = "pw." + UUID.randomUUID() + "@example.com";
        jdbc.update("""
            INSERT INTO users (user_type, email, password_hash, full_name, home_market, status, created_by, updated_by)
            VALUES ('CLAIMANT', ?, ?, 'Pat Lee', 'SG', 'ACTIVE', '00000000-0000-0000-0000-000000000001',
                    '00000000-0000-0000-0000-000000000001')""", email, passwordEncoder.encode(PASSWORD));

        postAs(email, null, "/api/auth/refresh").andExpect(status().isOk()).andExpect(jsonPath("$.accessToken").exists());
        postAs(email, "{\"currentPassword\":\"wrong\",\"newPassword\":\"A-new-passw0rd\"}", "/api/auth/change-password")
            .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("WRONG_CURRENT_PASSWORD"));
        postAs(email, "{\"currentPassword\":\"%s\",\"newPassword\":\"short\"}".formatted(PASSWORD), "/api/auth/change-password")
            .andExpect(status().isBadRequest());
        postAs(email, "{\"currentPassword\":\"%s\",\"newPassword\":\"A-new-passw0rd\"}".formatted(PASSWORD),
                "/api/auth/change-password")
            .andExpect(status().isNoContent());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"A-new-passw0rd\"}".formatted(email)))
            .andExpect(status().isOk());
    }

    @Test
    void theAngularAppMayCallTheApi() throws Exception {
        mvc.perform(options("/api/claims").header("Origin", "http://localhost:4200")
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "authorization,content-type"))
            .andExpect(status().isOk())
            .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:4200"));
        mvc.perform(options("/api/claims").header("Origin", "http://evil.example")
                .header("Access-Control-Request-Method", "POST"))
            .andExpect(status().isForbidden());
    }
}
