package com.claims.backend.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.claims.backend.notification.NotificationRelay;
import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;

/**
 * One claim through the whole flow of the design's example (db-design.md section 5),
 * with real sign-ins for each person.
 */
class ClaimLifecycleFlowTest extends ApiTestSupport {

    static final String CLAIMANT = "claimant.sg@example.com";
    static final String REVIEWER = "reviewer.sg@example.com";
    static final String REVIEWER_2 = "reviewer.sgmy@example.com";
    static final String SURVEYOR = "surveyor.sg@example.com";
    static final String SUPERVISOR = "supervisor.sg@example.com";

    @Autowired
    NotificationRelay notificationRelay;

    @Test
    void claimGoesFromSubmissionToSettlement() throws Exception {
        // 1. Submitted: waiting in the SG reviewers' queue.
        var id = submitSgMotorClaim();
        getAs(REVIEWER, "/api/claims?assignment=UNASSIGNED&size=100")
            .andExpect(status().isOk()).andExpect(jsonPath("$.content[*].id", hasItem(id)));
        getAs(REVIEWER, "/api/claims/{id}/actions", id)
            .andExpect(jsonPath("$[?(@.action == 'PICK_UP')].roles[0]").value(hasItem("REVIEWER")));

        // 2. Reviewer picks it up; a second reviewer can't.
        postAs(REVIEWER, null, "/api/claims/{id}/pick-up", id)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.subStatus").value("UNDER_REVIEW"))
            .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
            .andExpect(jsonPath("$.assignees[0].role").value("REVIEWER"));
        postAs(REVIEWER_2, null, "/api/claims/{id}/pick-up", id)
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ALREADY_ASSIGNED"));
        getAs(REVIEWER, "/api/claims?assignment=MINE&size=100").andExpect(jsonPath("$.content[*].id", hasItem(id)));

        // 3. Documents requested: the claimant sees what to upload, but not the internal sub-status.
        postAs(REVIEWER, "{\"message\":\"Please upload the police report.\"}", "/api/claims/{id}/document-requests", id)
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACTION_REQUIRED"));
        getAs(CLAIMANT, "/api/claims/{id}", id)
            .andExpect(jsonPath("$.status").value("ACTION_REQUIRED"))
            .andExpect(jsonPath("$.documentRequest").value("Please upload the police report."))
            .andExpect(jsonPath("$.subStatus").doesNotExist())
            .andExpect(jsonPath("$.assignees").doesNotExist());

        // 4. Claimant uploads it and can download it again; the reviewer confirms receipt.
        var bytes = "%PDF-1.4 police report".getBytes();
        var upload = body(mvc.perform(multipart("/api/claims/{id}/documents", id)
                .file(new MockMultipartFile("file", "police report.pdf", "application/pdf", bytes))
                .param("documentType", "POLICE_REPORT")
                .header("Authorization", "Bearer " + token(CLAIMANT)))
            .andExpect(status().isCreated()));
        String documentId = JsonPath.read(upload, "$.id");
        getAs(CLAIMANT, "/api/claims/{id}/documents/{doc}/content", id, documentId)
            .andExpect(status().isOk()).andExpect(content().bytes(bytes));
        postAs(REVIEWER, "{\"toSubStatus\":\"DOCUMENTS_RECEIVED\"}", "/api/claims/{id}/transitions", id)
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("IN_PROGRESS"));

        // 5. Survey: the reviewer sends it, a surveyor picks it up, visits and records 8,000.
        postAs(REVIEWER, "{\"toSubStatus\":\"SURVEY_REQUIRED\"}", "/api/claims/{id}/transitions", id)
            .andExpect(status().isOk());
        getAs(SURVEYOR, "/api/claims?assignment=UNASSIGNED&size=100").andExpect(jsonPath("$.content[*].id", hasItem(id)));
        postAs(SURVEYOR, null, "/api/claims/{id}/pick-up", id)
            .andExpect(status().isOk()).andExpect(jsonPath("$.assignees[*].role", hasItems("REVIEWER", "SURVEYOR")));
        var visit = OffsetDateTime.now(ZoneOffset.ofHours(8)).plusDays(2).withNano(0);
        String surveyId = JsonPath.read(body(postAs(SURVEYOR,
                "{\"scheduledAt\":\"%s\",\"location\":\"Workshop, 10 Ubi Road\"}".formatted(visit),
                "/api/claims/{id}/surveys", id).andExpect(status().isCreated())), "$.id");
        postAs(SURVEYOR, "{\"findings\":\"Rear bumper and boot lid need replacing.\",\"assessedAmount\":8000,"
                + "\"reportDocumentId\":\"" + documentId + "\"}", "/api/claims/{id}/surveys/{s}/completion", id, surveyId)
            .andExpect(status().isOk()).andExpect(jsonPath("$.assessedAmount").value(8000));
        postAs(SURVEYOR, "{\"toSubStatus\":\"PENDING_APPROVAL\"}", "/api/claims/{id}/transitions", id)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.subStatus").value("PENDING_APPROVAL"))
            .andExpect(jsonPath("$.assignees[*].role", not(hasItem("SURVEYOR"))));

        // 6. The reviewer's limit is 5,000: refused, and the refusal is in the trail.
        postAs(REVIEWER, "{\"approvedAmount\":8000}", "/api/claims/{id}/approval", id)
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("OVER_APPROVAL_LIMIT"));
        getAs(REVIEWER, "/api/claims/{id}", id).andExpect(jsonPath("$.subStatus").value("PENDING_APPROVAL"));

        // 7. The supervisor reassigns the review, then approves (no limit).
        String reviewer2Id = JsonPath.read(body(getAs(REVIEWER_2, "/api/auth/me")), "$.id");
        getAs(SUPERVISOR, "/api/staff?market=SG&role=REVIEWER")
            .andExpect(status().isOk()).andExpect(jsonPath("$[*].id", hasItem(reviewer2Id)));
        postAs(SUPERVISOR, "{\"role\":\"REVIEWER\",\"assigneeId\":\"%s\",\"reason\":\"Jia Hui is on leave\"}"
                .formatted(reviewer2Id), "/api/claims/{id}/reassignment", id)
            .andExpect(status().isOk()).andExpect(jsonPath("$.assignees[0].userId").value(reviewer2Id));
        postAs(SUPERVISOR, "{\"approvedAmount\":8000,\"note\":\"Matches the survey\"}", "/api/claims/{id}/approval", id)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("SETTLED"))
            .andExpect(jsonPath("$.approvedAmount").value(8000))
            .andExpect(jsonPath("$.closedAt").exists())
            .andExpect(jsonPath("$.assignees").isEmpty());

        // 8. The trail and assignment history tell the whole story; the claimant gets their own view.
        var events = body(getAs(SUPERVISOR, "/api/claims/{id}/events", id).andExpect(status().isOk()));
        List<String> types = JsonPath.read(events, "$[*].type");
        assertThat(types).contains("SUBMITTED", "PICKED_UP", "DOCUMENT_REQUESTED", "DOCUMENT_UPLOADED",
            "SURVEY_SCHEDULED", "SURVEY_COMPLETED", "APPROVAL_REFUSED_OVER_LIMIT", "REASSIGNED", "CLAIM_APPROVED");
        var history = body(getAs(SUPERVISOR, "/api/claims/{id}/assignments", id));
        assertThat(JsonPath.<List<String>>read(history, "$[*].endReason"))
            .containsExactly("REASSIGNED", "COMPLETED", "COMPLETED");
        getAs(CLAIMANT, "/api/claims/{id}/timeline", id)
            .andExpect(status().isOk()).andExpect(jsonPath("$[*].title", hasItems("Claim submitted", "Claim approved")));
        getAs(CLAIMANT, "/api/claims/{id}/events", id).andExpect(status().isForbidden());

        // 9. Three emails were queued and the sender delivers them.
        // Published to Kafka, then sent by the consumer.
        notificationRelay.publishDue();
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(jdbc.queryForList(
                "SELECT event_code || ':' || status FROM notifications WHERE claim_id = ? ORDER BY created_at",
                String.class, UUID.fromString(id)))
            .containsExactly("CLAIM_SUBMITTED:SENT", "DOCUMENTS_REQUIRED:SENT", "CLAIM_SETTLED:SENT"));
    }
}
