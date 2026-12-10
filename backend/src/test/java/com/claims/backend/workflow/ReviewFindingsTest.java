package com.claims.backend.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.claims.backend.config.JwtProperties;
import com.claims.backend.model.Notification;
import com.claims.backend.repository.NotificationRepository;
import com.claims.backend.security.ClaimsUserDetailsService;
import com.claims.backend.security.TokenService;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * One test per finding of the API and frontend review (docs/review-2026-12-11.md): each
 * checks the behaviour the fix guarantees. F5 and F6 also have unit tests
 * (ApiExceptionHandlerTest, DocumentContentTest).
 */
class ReviewFindingsTest extends ApiTestSupport {

    static final String SYSTEM = "00000000-0000-0000-0000-000000000001";
    static final String ADMIN_ID = "20000000-0000-0000-0000-000000000019";
    static final String CLAIMANT_SG = "10000000-0000-0000-0000-000000000001";

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    TokenService tokenService;

    @Autowired
    ClaimsUserDetailsService userDetails;

    @Autowired
    NotificationRepository notifications;

    @Autowired
    TransactionTemplate transaction;

    /** F1: the published development key is refused unless explicitly allowed. */
    @Test
    void theDevelopmentKeyIsRefusedUnlessAllowed() {
        assertThatThrownBy(() -> new JwtProperties(null, JwtProperties.DEV_SECRET, null, false, null))
            .isInstanceOf(IllegalStateException.class).hasMessageContaining("JWT_SECRET");
        new JwtProperties(null, JwtProperties.DEV_SECRET, null, true, null);
        new JwtProperties(null, "a-real-deployment-secret-of-32-bytes-or-more", null, false, null);
    }

    /** F2: an admin can't grant themselves a role (e.g. SUPERVISOR, with no approval limit). */
    @Test
    void anAdminCantChangeTheirOwnRoles() throws Exception {
        mvc.perform(put("/api/admin/users/{id}/roles", ADMIN_ID)
                .header("Authorization", "Bearer " + token("admin@example.com"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"grants\":[{\"marketCode\":\"SG\",\"roleCode\":\"ADMIN\"},{\"marketCode\":\"SG\",\"roleCode\":\"SUPERVISOR\"}]}"))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("CANNOT_CHANGE_SELF"));
        assertThat(jdbc.queryForObject(
            "SELECT count(*) FROM staff_market_roles WHERE user_id = ?::uuid AND role_code = 'SUPERVISOR'", Integer.class, ADMIN_ID))
            .isZero();
    }

    /** F3: a staff document's name isn't shown in the claimant's timeline; staff still see it. */
    @Test
    void staffUploadsAreNotListedToTheClaimant() throws Exception {
        var id = submitSgMotorClaim();
        postAs("reviewer.sg@example.com", null, "/api/claims/{id}/pick-up", id).andExpect(status().isOk());
        mvc.perform(multipart("/api/claims/{id}/documents", id)
                .file(new MockMultipartFile("file", "internal-fraud-check.pdf", "application/pdf",
                    "%PDF-1.7 test".getBytes(StandardCharsets.US_ASCII)))
                .param("documentType", "OTHER")
                .header("Authorization", "Bearer " + token("reviewer.sg@example.com")))
            .andExpect(status().isCreated());

        getAs("claimant.sg@example.com", "/api/claims/{id}/timeline", id)
            .andExpect(jsonPath("$[*].message", not(hasItem("internal-fraud-check.pdf"))));
        getAs("reviewer.sg@example.com", "/api/claims/{id}/events", id)
            .andExpect(jsonPath("$[*].details.fileName", hasItem("internal-fraud-check.pdf")));
    }

    /**
     * F4: metrics need the scrape token or a sign-in. Spring Boot tests don't start the
     * Prometheus registry, so a request let through gets 404; the point is it isn't 401.
     */
    @Test
    void metricsNeedTheScrapeTokenOrASignIn() throws Exception {
        mvc.perform(get("/actuator/prometheus")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/prometheus").header("Authorization", basic("prometheus", "wrong-token")))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/prometheus").header("Authorization", basic("prometheus", "test-scrape-token")))
            .andExpect(letThrough());
        getAs("supervisor.sg@example.com", "/actuator/prometheus").andExpect(letThrough());
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    /** F6: a file whose bytes don't match its stated type is refused. */
    @Test
    void aTextFileIsNotAcceptedAsAPicture() throws Exception {
        var id = submitSgMotorClaim();
        mvc.perform(multipart("/api/claims/{id}/documents", id)
                .file(new MockMultipartFile("file", "fake.png", "image/png",
                    "not really a picture".getBytes(StandardCharsets.US_ASCII)))
                .param("documentType", "PHOTO")
                .header("Authorization", "Bearer " + token("claimant.sg@example.com")))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("FILE_CONTENT_MISMATCH"));
    }

    /** F7: a password change withdraws earlier tokens, and refresh stops after the maximum session. */
    @Test
    void aPasswordChangeWithdrawsEarlierTokens() throws Exception {
        var email = "tokens." + UUID.randomUUID() + "@example.com";
        jdbc.update("""
            INSERT INTO users (user_type, email, password_hash, full_name, home_market, status, created_by, updated_by)
            VALUES ('CLAIMANT', ?, ?, 'Sam Ong', 'SG', 'ACTIVE', ?::uuid, ?::uuid)""",
            email, passwordEncoder.encode(PASSWORD), SYSTEM, SYSTEM);
        var oldToken = token(email);
        getAs(email, "/api/auth/me").andExpect(status().isOk());

        postAs(email, "{\"currentPassword\":\"%s\",\"newPassword\":\"A-new-passw0rd\"}".formatted(PASSWORD),
                "/api/auth/change-password")
            .andExpect(status().isNoContent());

        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + oldToken))
            .andExpect(status().isUnauthorized());

        // A token from a sign-in 13 hours ago is valid, but can't be refreshed (limit 12 h).
        var user = userDetails.loadUserByUsername(email);
        var stale = tokenService.issue((com.claims.backend.security.ClaimsUserDetails) user,
            Instant.now().minus(Duration.ofHours(13))).getTokenValue();
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + stale)).andExpect(status().isOk());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/auth/refresh")
                .header("Authorization", "Bearer " + stale))
            .andExpect(status().isUnauthorized());
    }

    /** F8: while a claim's earlier email is being sent, its later emails wait, so they stay in order. */
    @Test
    void aClaimsLaterEmailWaitsForTheEarlierOne() throws Exception {
        var claimId = UUID.fromString(submitSgMotorClaim());
        // Emails from the claim submission above: let them go first, then queue two of our own.
        jdbc.update("UPDATE notifications SET status = 'SENT' WHERE claim_id = ? AND status = 'PENDING'", claimId);
        var first = queueEmail(claimId, "First");
        var second = queueEmail(claimId, "Second");
        // Due before anything else in the outbox, so without the fix the second would be taken next.
        jdbc.update("UPDATE notifications SET next_attempt_at = '2000-01-01' WHERE id IN (?, ?)", first, second);

        var locked = new CompletableFuture<UUID>();
        var release = new CountDownLatch(1);
        var holder = CompletableFuture.runAsync(() -> transaction.executeWithoutResult(status -> {
            locked.complete(jdbc.queryForObject(
                "SELECT id FROM notifications WHERE id = ? FOR UPDATE", UUID.class, first));
            try {
                release.await(20, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));
        try {
            assertThat(locked.get(10, TimeUnit.SECONDS)).isEqualTo(first);
            // Another instance skips the locked first email, and must not take the second either.
            var other = CompletableFuture.supplyAsync(() -> transaction.execute(status ->
                    notifications.lockNextDue(Instant.now()).map(Notification::getId).orElse(null)))
                .get(5, TimeUnit.SECONDS);
            assertThat(other).isNotEqualTo(second).isNotEqualTo(first);
        } finally {
            release.countDown();
            holder.get(20, TimeUnit.SECONDS);
        }
    }

    private UUID queueEmail(UUID claimId, String subject) {
        return jdbc.queryForObject("""
            INSERT INTO notifications (claim_id, recipient_id, recipient_email, event_code, subject, created_by, updated_by)
            VALUES (?, ?::uuid, 'claimant.sg@example.com', 'CLAIM_SUBMITTED', ?, ?::uuid, ?::uuid) RETURNING id""",
            UUID.class, claimId, CLAIMANT_SG, subject, SYSTEM, SYSTEM);
    }

    private static ResultMatcher letThrough() {
        return result -> assertThat(result.getResponse().getStatus()).isNotIn(401, 403);
    }

    private static String basic(String user, String password) {
        return "Basic " + Base64.getEncoder().encodeToString((user + ":" + password).getBytes(StandardCharsets.UTF_8));
    }
}
