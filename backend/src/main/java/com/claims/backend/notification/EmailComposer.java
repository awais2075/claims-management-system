package com.claims.backend.notification;

import com.claims.backend.model.Claim;
import com.claims.backend.model.Notification;
import com.claims.backend.model.enums.ClaimEventType;
import com.claims.backend.repository.ClaimEventRepository;
import com.claims.backend.repository.UserRepository;
import com.claims.backend.service.ClaimLifecycle;
import org.springframework.stereotype.Component;

/** The wording of each email (D22), in English. The subject is set when the email is queued. */
@Component
public class EmailComposer {

    private final UserRepository users;
    private final ClaimEventRepository events;
    private final ClaimLifecycle lifecycle;

    public EmailComposer(UserRepository users, ClaimEventRepository events, ClaimLifecycle lifecycle) {
        this.users = users;
        this.events = events;
        this.lifecycle = lifecycle;
    }

    public String body(Notification notification, Claim claim) {
        var name = users.findById(notification.getRecipientId()).map(u -> u.getFullName()).orElse("there");
        var number = claim.getClaimNumber();
        var text = switch (notification.getEventCode()) {
            case CLAIM_SUBMITTED -> """
                We've received your claim %s. We'll review it and let you know if we need anything else.
                You can follow its progress in the claims portal.""".formatted(number);
            case DOCUMENTS_REQUIRED -> """
                We need more documents to continue with your claim %s:

                %s

                Please upload them in the claims portal.""".formatted(number, latestRequest(claim));
            case CLAIM_SETTLED -> """
                Good news: your claim %s has been approved for %s %s.""".formatted(number,
                claim.getApprovedAmount(), claim.getCurrencyCode());
            case CLAIM_REJECTED -> {
                var reason = ClaimLifecycle.FRAUD_SUSPECTED.equals(claim.getSubStatusCode()) ? null
                    : events.findFirstByClaimIdAndEventTypeOrderByCreatedAtDescIdDesc(claim.getId(), ClaimEventType.STATUS_CHANGED)
                        .map(e -> e.getReason()).orElse(null);
                yield "We're sorry: we can't accept your claim %s.%s\nIf you have questions, reply to this email."
                    .formatted(number, reason == null ? "" : "\n\nReason: " + reason);
            }
        };
        return "Dear %s,\n\n%s\n\nClaims team".formatted(name, text);
    }

    private String latestRequest(Claim claim) {
        return events.findFirstByClaimIdAndEventTypeOrderByCreatedAtDescIdDesc(claim.getId(), ClaimEventType.DOCUMENT_REQUESTED)
            .map(e -> lifecycle.fromJson(e.getDetails()))
            .map(d -> String.valueOf(d.get("message")))
            .orElse("See the claims portal for details.");
    }}
