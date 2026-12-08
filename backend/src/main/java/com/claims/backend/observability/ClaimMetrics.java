package com.claims.backend.observability;

import com.claims.backend.model.Claim;
import com.claims.backend.model.ClaimEvent;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.math.BigDecimal;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Business metrics and the claim event log. Everything is recorded after the transaction
 * commits, so a refused or rolled-back action is never counted.
 *
 * <p>Tags are codes from configuration (market, claim type, status, event type), never ids,
 * names or amounts, so the number of series stays small and no personal data leaves the app.
 */
@Component
public class ClaimMetrics {

    /** One line per claim trail event: a readable audit log next to the database trail. */
    private static final Logger events = LoggerFactory.getLogger("com.claims.backend.events");

    private final MeterRegistry registry;

    public ClaimMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    /** Every claim trail entry (D7): submitted, picked up, documents, surveys, approvals, emails. */
    public void claimEvent(Claim claim, ClaimEvent event) {
        AfterCommit.run(() -> {
            Counter.builder("claims.events")
                .description("Claim trail events, by type")
                .tag("type", event.getEventType().name())
                .tag("market", claim.getMarketCode())
                .tag("claim_type", claim.getClaimType())
                .register(registry)
                .increment();
            events.atInfo()
                .addKeyValue("claim.number", claim.getClaimNumber())
                .addKeyValue("claim.event", event.getEventType().name())
                .log("Claim {} {}{}", claim.getClaimNumber(), event.getEventType(), describe(event));
        });
    }

    /** A status move along claim_status_transitions. */
    public void transition(Claim claim, String fromSubStatus, String toSubStatus) {
        AfterCommit.run(() -> Counter.builder("claims.transitions")
            .description("Claim status moves")
            .tag("market", claim.getMarketCode())
            .tag("from", fromSubStatus)
            .tag("to", toSubStatus)
            .register(registry)
            .increment());
    }

    /** A claim reached a final status: how long it took from submission, by outcome. */
    public void closed(Claim claim) {
        AfterCommit.run(() -> {
            if (claim.getCreatedAt() == null || claim.getClosedAt() == null) {
                return;
            }
            Timer.builder("claims.time.to.close")
                .description("Time from submission to a final status")
                .tag("market", claim.getMarketCode())
                .tag("claim_type", claim.getClaimType())
                .tag("outcome", claim.getStatusCode())
                .publishPercentileHistogram()
                .minimumExpectedValue(Duration.ofMinutes(1))
                .maximumExpectedValue(Duration.ofDays(180))
                .register(registry)
                .record(Duration.between(claim.getCreatedAt(), claim.getClosedAt()));
        });
    }

    /** Settled amounts, per market and currency (amounts in different currencies never mix). */
    public void approved(Claim claim, BigDecimal amount) {
        AfterCommit.run(() -> DistributionSummary.builder("claims.approved.amount")
            .description("Approved claim amounts")
            .tag("market", claim.getMarketCode())
            .tag("currency", claim.getCurrencyCode())
            .register(registry)
            .record(amount.doubleValue()));
    }

    public void documentUploaded(String documentType, long sizeBytes) {
        AfterCommit.run(() -> DistributionSummary.builder("claims.documents.size")
            .description("Uploaded document sizes")
            .baseUnit("bytes")
            .tag("type", documentType)
            .register(registry)
            .record(sizeBytes));
    }

    /** Password sign-ins: outcome SUCCESS or REFUSED, with the reason (e.g. BadCredentialsException). */
    public void signIn(String outcome, String reason) {
        registry.counter("auth.signins", "outcome", outcome, "reason", reason).increment();
    }

    public void tokenRefused() {
        registry.counter("auth.tokens.refused").increment();
    }

    /** Email delivery attempts: SENT, RETRY or FAILED. */
    public void email(String eventCode, String outcome) {
        AfterCommit.run(() -> registry.counter("notifications.delivery", "event", eventCode, "outcome", outcome).increment());
    }

    private static String describe(ClaimEvent event) {
        var text = new StringBuilder();
        if (event.getFromSubStatus() != null || event.getToSubStatus() != null) {
            text.append(' ').append(event.getFromSubStatus() == null ? "" : event.getFromSubStatus() + " -> ")
                .append(event.getToSubStatus() == null ? "" : event.getToSubStatus());
        }
        if (event.getFromAssigneeId() != null || event.getToAssigneeId() != null) {
            text.append(" assignee ").append(event.getFromAssigneeId() == null ? "" : event.getFromAssigneeId() + " -> ")
                .append(event.getToAssigneeId() == null ? "" : event.getToAssigneeId());
        }
        return text.toString();
    }
}
