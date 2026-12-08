package com.claims.backend.service;

import com.claims.backend.error.BusinessRuleException;
import com.claims.backend.model.Claim;
import com.claims.backend.model.ClaimAssignment;
import com.claims.backend.model.ClaimEvent;
import com.claims.backend.model.ClaimStatusTransition;
import com.claims.backend.model.ClaimStatusTransitionId;
import com.claims.backend.model.Notification;
import com.claims.backend.model.enums.AssignmentEndReason;
import com.claims.backend.model.enums.ClaimEventType;
import com.claims.backend.model.enums.NotificationEvent;
import com.claims.backend.model.enums.NotificationStatus;
import com.claims.backend.observability.ClaimMetrics;
import com.claims.backend.repository.ClaimAssignmentRepository;
import com.claims.backend.repository.ClaimEventRepository;
import com.claims.backend.repository.ClaimRepository;
import com.claims.backend.repository.ClaimSubStatusRepository;
import com.claims.backend.repository.ClaimStatusTransitionRepository;
import com.claims.backend.repository.NotificationRepository;
import com.claims.backend.repository.UserRepository;
import com.claims.backend.security.Actor;
import com.claims.backend.security.Permissions;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * The claim workflow's rules in one place (D5 to D9): which status moves are allowed
 * ({@code claim_status_transitions}), who may make them, and what each move writes: the
 * new status, the trail entry, the email, and closing the claim at the end.
 */
@Component
public class ClaimLifecycle {

    public static final String RECEIVED = "RECEIVED";
    public static final String UNDER_REVIEW = "UNDER_REVIEW";
    public static final String DOCUMENTS_REQUESTED = "DOCUMENTS_REQUESTED";
    public static final String SURVEY_REQUIRED = "SURVEY_REQUIRED";
    public static final String SURVEY_SCHEDULED = "SURVEY_SCHEDULED";
    public static final String SURVEY_COMPLETED = "SURVEY_COMPLETED";
    public static final String PENDING_APPROVAL = "PENDING_APPROVAL";
    public static final String APPROVED = "APPROVED";
    public static final String WITHDRAWN_BY_CLAIMANT = "WITHDRAWN_BY_CLAIMANT";
    public static final String FRAUD_SUSPECTED = "FRAUD_SUSPECTED";

    public static final String REVIEWER = "REVIEWER";
    public static final String SURVEYOR = "SURVEYOR";
    public static final String SUPERVISOR = "SUPERVISOR";

    private static final Set<String> SURVEY_STAGE = Set.of(SURVEY_REQUIRED, SURVEY_SCHEDULED, SURVEY_COMPLETED);

    private final ClaimStatusTransitionRepository transitions;
    private final ClaimSubStatusRepository subStatuses;
    private final ClaimAssignmentRepository assignments;
    private final ClaimEventRepository events;
    private final NotificationRepository notifications;
    private final UserRepository users;
    private final ClaimRepository claims;
    private final ClaimMetrics metrics;
    private final JsonMapper json;
    private final Clock clock;

    public ClaimLifecycle(ClaimStatusTransitionRepository transitions, ClaimSubStatusRepository subStatuses,
                          ClaimAssignmentRepository assignments, ClaimEventRepository events,
                          NotificationRepository notifications, UserRepository users, ClaimRepository claims,
                          ClaimMetrics metrics, JsonMapper json, Clock clock) {
        this.transitions = transitions;
        this.subStatuses = subStatuses;
        this.assignments = assignments;
        this.events = events;
        this.notifications = notifications;
        this.users = users;
        this.claims = claims;
        this.metrics = metrics;
        this.json = json;
        this.clock = clock;
    }

    /** The role a claim needs next: a surveyor during the survey stage, otherwise a reviewer. */
    public static String stageRole(String subStatus) {
        return SURVEY_STAGE.contains(subStatus) ? SURVEYOR : REVIEWER;
    }

    public static boolean isSurveyStage(String subStatus) {
        return SURVEY_STAGE.contains(subStatus);
    }

    /** The configured move from the claim's current sub-status, or 422 if there's none. */
    public ClaimStatusTransition transition(Claim claim, String toSubStatus) {
        return transitions.findById(new ClaimStatusTransitionId(claim.getSubStatusCode(), toSubStatus))
            .orElseThrow(() -> new BusinessRuleException("TRANSITION_NOT_ALLOWED",
                "A claim can't move from %s to %s.".formatted(claim.getSubStatusCode(), toSubStatus)));
    }

    public List<ClaimStatusTransition> transitionsFrom(Claim claim) {
        return transitions.findByFromSubStatus(claim.getSubStatusCode());
    }

    /**
     * Whether this person may make the move. Claimant moves (no permission, e.g. withdraw)
     * are for the claim's own claimant. Staff moves need the permission in the claim's
     * market, and the person must be working on the claim, unless they supervise the market
     * (CLAIM_REASSIGN).
     */
    public boolean mayMake(ClaimStatusTransition transition, Claim claim, Actor actor, List<ClaimAssignment> active) {
        var permission = transition.getRequiredPermission();
        if (permission == null) {
            return actor.isClaimant() && claim.getClaimantId().equals(actor.id());
        }
        if (!actor.isStaff() || !actor.can(permission, claim.getMarketCode())) {
            return false;
        }
        return isAssigned(actor, active) || actor.can(Permissions.CLAIM_REASSIGN, claim.getMarketCode());
    }

    public void checkMayMake(ClaimStatusTransition transition, Claim claim, Actor actor) {
        if (!mayMake(transition, claim, actor, assignments.findByClaimIdAndEndedAtIsNull(claim.getId()))) {
            throw new AccessDeniedException("You can't move this claim to " + transition.getToSubStatus());
        }
    }

    public static boolean isAssigned(Actor actor, List<ClaimAssignment> active) {
        return active.stream().anyMatch(a -> a.getAssigneeId().equals(actor.id()));
    }

    /**
     * Moves the claim: new sub-status and status, a STATUS_CHANGED trail entry (shown to the
     * claimant when their status changes), the transition's email, and on a final status the
     * claim is closed and everyone working on it is released.
     */
    public void move(Claim claim, ClaimStatusTransition transition, String reason, Map<String, Object> details) {
        if (transition.isRequiresReason() && (reason == null || reason.isBlank())) {
            throw new BusinessRuleException("REASON_REQUIRED",
                "Moving a claim to %s needs a reason.".formatted(transition.getToSubStatus()));
        }
        var target = subStatuses.findById(transition.getToSubStatus()).orElseThrow();
        var fromSubStatus = claim.getSubStatusCode();
        var fromStatus = claim.getStatusCode();
        claim.setSubStatusCode(target.getCode());
        claim.setStatusCode(target.getStatusCode());

        record(claim.getId(), ClaimEventType.STATUS_CHANGED, e -> {
            e.setFromSubStatus(fromSubStatus);
            e.setToSubStatus(target.getCode());
            e.setReason(blankToNull(reason));
            e.setDetails(toJson(details));
            e.setVisibleToClaimant(!fromStatus.equals(target.getStatusCode()));
        });

        metrics.transition(claim, fromSubStatus, target.getCode());
        if (target.isTerminal()) {
            claim.setClosedAt(clock.instant());
            endAll(claim.getId(), AssignmentEndReason.COMPLETED);
            metrics.closed(claim);
        } else if (isSurveyStage(fromSubStatus) && !isSurveyStage(target.getCode())) {
            // The survey is done: the surveyor's part of the claim ends.
            endRole(claim.getId(), SURVEYOR, AssignmentEndReason.COMPLETED);
        }
        if (transition.getNotificationEvent() != null) {
            queueEmail(claim, transition.getNotificationEvent());
        }
    }

    public void endAll(UUID claimId, AssignmentEndReason reason) {
        var now = clock.instant();
        for (var assignment : assignments.findByClaimIdAndEndedAtIsNull(claimId)) {
            assignment.setEndedAt(now);
            assignment.setEndReason(reason);
        }
    }

    public void endRole(UUID claimId, String role, AssignmentEndReason reason) {
        var now = clock.instant();
        for (var assignment : assignments.findByClaimIdAndEndedAtIsNull(claimId)) {
            if (assignment.getAssignmentRole().equals(role)) {
                assignment.setEndedAt(now);
                assignment.setEndReason(reason);
            }
        }
    }

    /** Appends to the claim's trail (D7). Who and when are the audit columns. */
    public ClaimEvent record(UUID claimId, ClaimEventType type, Consumer<ClaimEvent> fill) {
        var event = new ClaimEvent();
        event.setClaimId(claimId);
        event.setEventType(type);
        fill.accept(event);
        var saved = events.save(event);
        // The claim is already loaded in this transaction, so this is no extra query.
        claims.findById(claimId).ifPresent(claim -> metrics.claimEvent(claim, saved));
        return saved;
    }

    /** Queues an email to the claimant in the outbox (D9); the sender job delivers it. */
    public void queueEmail(Claim claim, NotificationEvent eventCode) {
        var claimant = users.findById(claim.getClaimantId()).orElseThrow();
        var email = new Notification();
        email.setClaimId(claim.getId());
        email.setRecipientId(claimant.getId());
        email.setRecipientEmail(claimant.getEmail());
        email.setEventCode(eventCode);
        email.setSubject(subject(eventCode, claim.getClaimNumber()));
        email.setStatus(NotificationStatus.PENDING);
        email.setAttempts((short) 0);
        email.setNextAttemptAt(clock.instant());
        notifications.save(email);
    }

    static String subject(NotificationEvent eventCode, String claimNumber) {
        return switch (eventCode) {
            case CLAIM_SUBMITTED -> "We've received your claim " + claimNumber;
            case DOCUMENTS_REQUIRED -> "We need more documents for claim " + claimNumber;
            case CLAIM_SETTLED -> "Your claim " + claimNumber + " has been settled";
            case CLAIM_REJECTED -> "An update on your claim " + claimNumber;
        };
    }

    public String toJson(Map<String, Object> details) {
        return details == null || details.isEmpty() ? null : json.writeValueAsString(details);
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> fromJson(String details) {
        return details == null ? null : json.readValue(details, Map.class);
    }

    static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }
}
