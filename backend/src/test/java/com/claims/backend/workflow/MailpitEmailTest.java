package com.claims.backend.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.claims.backend.notification.NotificationRelay;
import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

/**
 * Emails sent through a real SMTP server: Mailpit, the same image as docker-compose.
 * The claimant gets the "received" email when they claim, the request when documents are
 * needed, and the decision when it's approved.
 */
class MailpitEmailTest extends ApiTestSupport {

    static final GenericContainer<?> MAILPIT = new GenericContainer<>(DockerImageName.parse("axllent/mailpit:v1.34.1"))
        .withExposedPorts(1025, 8025)
        .waitingFor(Wait.forHttp("/readyz").forPort(8025));

    static {
        MAILPIT.start();
    }

    @DynamicPropertySource
    static void smtp(DynamicPropertyRegistry registry) {
        registry.add("claims.notifications.sender", () -> "smtp");
        registry.add("spring.mail.host", MAILPIT::getHost);
        registry.add("spring.mail.port", () -> MAILPIT.getMappedPort(1025));
    }

    @Autowired
    NotificationRelay relay;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void claimantReceivesTheReceiptAndTheDecisionByEmail() throws Exception {
        var claimId = submitSgMotorClaim();
        String claimNumber = JsonPath.read(body(getAs("claimant.sg@example.com", "/api/claims/{id}", claimId)), "$.claimNumber");

        relay.publishDue();
        var received = awaitEmail("We've received your claim " + claimNumber);
        assertThat(JsonPath.<String>read(received, "$.From.Address")).isEqualTo("claims@example.com");
        assertThat(JsonPath.<String>read(received, "$.From.Name")).isEqualTo("Claims team");
        assertThat(JsonPath.<List<String>>read(received, "$.To[*].Address")).containsExactly("claimant.sg@example.com");
        assertThat(JsonPath.<String>read(received, "$.Text")).contains("Dear Wei Ling Tan", "We've received your claim " + claimNumber);

        // The decision: a reviewer approves within their limit, and the claimant is told.
        var reviewer = "reviewer.sg@example.com";
        postAs(reviewer, null, "/api/claims/{id}/pick-up", claimId).andExpect(status().isOk());
        postAs(reviewer, "{\"toSubStatus\":\"PENDING_APPROVAL\"}", "/api/claims/{id}/transitions", claimId)
            .andExpect(status().isOk());
        postAs(reviewer, "{\"approvedAmount\":3200}", "/api/claims/{id}/approval", claimId).andExpect(status().isOk());

        relay.publishDue();
        var decision = awaitEmail("Your claim " + claimNumber + " has been settled");
        assertThat(JsonPath.<String>read(decision, "$.Text")).contains("has been approved for 3200.00 SGD");

        await().atMost(Duration.ofSeconds(20)).until(() -> jdbc.queryForList(
            "SELECT status FROM notifications WHERE claim_id = ?::uuid", String.class, claimId).stream()
            .allMatch("SENT"::equals));
    }

    @Test
    void claimantIsAskedForDocumentsByEmail() throws Exception {
        var claimId = submitSgMotorClaim();
        String claimNumber = JsonPath.read(body(getAs("claimant.sg@example.com", "/api/claims/{id}", claimId)), "$.claimNumber");
        postAs("reviewer.sg@example.com", null, "/api/claims/{id}/pick-up", claimId).andExpect(status().isOk());
        postAs("reviewer.sg@example.com", "{\"message\":\"Please upload the police report and two photos of the damage.\"}",
            "/api/claims/{id}/document-requests", claimId).andExpect(status().isOk());

        relay.publishDue();
        var request = awaitEmail("We need more documents for claim " + claimNumber);
        assertThat(JsonPath.<List<String>>read(request, "$.To[*].Address")).containsExactly("claimant.sg@example.com");
        assertThat(JsonPath.<String>read(request, "$.Text"))
            .contains("Please upload the police report and two photos of the damage.", "upload them in the claims portal");
    }

    /** Waits for the email with this subject to reach Mailpit, and returns it in full (JSON). */
    private String awaitEmail(String subject) throws Exception {
        var query = URLEncoder.encode("subject:\"" + subject + "\"", StandardCharsets.UTF_8);
        var id = await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(300))
            .until(() -> {
                List<String> ids = JsonPath.read(mailpit("/api/v1/search?query=" + query), "$.messages[*].ID");
                return ids.isEmpty() ? null : ids.getFirst();
            }, java.util.Objects::nonNull);
        return mailpit("/api/v1/message/" + id);
    }

    private String mailpit(String path) throws Exception {
        var uri = URI.create("http://%s:%d%s".formatted(MAILPIT.getHost(), MAILPIT.getMappedPort(8025), path));
        var response = http.send(HttpRequest.newBuilder(uri).GET().build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as("Mailpit %s", Map.of("path", path)).isEqualTo(200);
        return response.body();
    }
}
