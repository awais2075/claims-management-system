package com.claims.backend.service;

import com.claims.backend.dto.request.ApprovalRequest;
import com.claims.backend.observability.ClaimMetrics;
import com.claims.backend.dto.request.DocumentRequestRequest;
import com.claims.backend.dto.request.PickUpRequest;
import com.claims.backend.dto.request.ReassignRequest;
import com.claims.backend.dto.request.ReleaseRequest;
import com.claims.backend.dto.request.TransitionRequest;
import com.claims.backend.dto.request.WithdrawalRequest;
import com.claims.backend.dto.response.ClaimDetailResponse;
import com.claims.backend.error.BusinessRuleException;
import com.claims.backend.error.ConflictException;
import com.claims.backend.model.ApprovalLimit;
import com.claims.backend.model.ApprovalLimitId;
import com.claims.backend.model.Claim;
import com.claims.backend.model.ClaimAssignment;
import com.claims.backend.model.RolePermissionId;
import com.claims.backend.model.StaffMarketRoleId;
import com.claims.backend.model.enums.AssignmentEndReason;
import com.claims.backend.model.enums.AssignmentType;
import com.claims.backend.model.enums.ClaimEventType;
import com.claims.backend.model.enums.UserStatus;
import com.claims.backend.model.enums.UserType;
import com.claims.backend.repository.ApprovalLimitRepository;
import com.claims.backend.repository.ClaimAssignmentRepository;
import com.claims.backend.repository.PolicyRepository;
import com.claims.backend.repository.RolePermissionRepository;
import com.claims.backend.repository.StaffMarketRoleRepository;
import com.claims.backend.repository.UserRepository;
import com.claims.backend.security.AccessService;
import com.claims.backend.security.Actor;
import com.claims.backend.security.Permissions;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Everything staff and claimants do to move a claim along (D6 to D8, D16). Each action
 * locks the claim row, checks who may act, and writes the change and its trail entry in
 * one transaction. Each returns the claim as it now stands.
 */
@Service
public class ClaimWorkflowService {

    /** Approval refused because the amount is above the approver's limit; the refusal is still recorded. */
    public record ApprovalOutcome(ClaimDetailResponse claim, BusinessRuleException refusal) {
    }

    private static final Logger log = LoggerFactory.getLogger(ClaimWorkflowService.class);

    private static final Set<String> WORK_ROLES = Set.of(ClaimLifecycle.REVIEWER, ClaimLifecycle.SURVEYOR,
        ClaimLifecycle.SUPERVISOR);

    /** Moves that need more than a reason, and so have their own endpoints. */
    private static final Map<String, String> DEDICATED = Map.of(
        ClaimLifecycle.APPROVED, "POST /api/claims/{id}/approval",
        ClaimLifecycle.DOCUMENTS_REQUESTED, "POST /api/claims/{id}/document-requests",
        ClaimLifecycle.SURVEY_SCHEDULED, "POST /api/claims/{id}/surveys",
        ClaimLifecycle.SURVEY_COMPLETED, "POST /api/claims/{id}/surveys/{surveyId}/completion",
        ClaimLifecycle.WITHDRAWN_BY_CLAIMANT, "POST /api/claims/{id}/withdrawal");

    private final AccessService access;
    private final ClaimAccess claimAccess;
    private final ClaimLifecycle lifecycle;
    private final ClaimViews views;
    private final ClaimAssignmentRepository assignments;
    private final UserRepository users;
    private final StaffMarketRoleRepository staffRoles;
    private final RolePermissionRepository rolePermissions;
    private final ApprovalLimitRepository approvalLimits;
    private final PolicyRepository policies;
    private final ClaimMetrics metrics;
    private final Clock clock;

    public ClaimWorkflowService(AccessService access, ClaimAccess claimAccess, ClaimLifecycle lifecycle,
                                ClaimViews views, ClaimAssignmentRepository assignments, UserRepository users,
                                StaffMarketRoleRepository staffRoles, RolePermissionRepository rolePermissions,
                                ApprovalLimitRepository approvalLimits, PolicyRepository policies, ClaimMetrics metrics,
                                Clock clock) {
        this.access = access;
        this.metrics = metrics;
        this.claimAccess = claimAccess;
        this.lifecycle = lifecycle;
        this.views = views;
        this.assignments = assignments;
        this.users = users;
        this.staffRoles = staffRoles;
        this.rolePermissions = rolePermissions;
        this.approvalLimits = approvalLimits;
        this.policies = policies;
        this.clock = clock;
    }

    /**
     * Staff take a claim from the queue (D8). Only one person per role at a time; a claim
     * that was just received goes to UNDER_REVIEW.
     */
    @Transactional
    public ClaimDetailResponse pickUp(UUID claimId, PickUpRequest request) {
        var actor = access.current();
        var claim = claimAccess.forUpdate(claimId, actor);
        requireOpen(claim);
        if (!actor.can(Permissions.CLAIM_PICK_UP, claim.getMarketCode())) {
            throw new AccessDeniedException("You can't pick up claims in " + claim.getMarketCode());
        }
        var role = pickUpRole(claim, actor, request == null ? null : request.role());
        var holder = activeHolder(claim.getId(), role);
        if (holder.isPresent()) {
            throw new ConflictException("ALREADY_ASSIGNED",
                "Someone is already working on this claim as %s.".formatted(role.toLowerCase()));
        }

        var assignment = new ClaimAssignment();
        assignment.setClaimId(claim.getId());
        assignment.setAssigneeId(actor.id());
        assignment.setAssignmentRole(role);
        assignment.setAssignmentType(AssignmentType.PICKED_UP);
        assignments.save(assignment);
        lifecycle.record(claim.getId(), ClaimEventType.PICKED_UP, e -> {
            e.setToAssigneeId(actor.id());
            e.setDetails(lifecycle.toJson(Map.of("role", role)));
        });
        startReviewIfReceived(claim);
        log.info("Claim {} picked up by {} as {}", claim.getClaimNumber(), actor.id(), role);
        return views.detail(claim, actor);
    }

    /** The assignee gives their part of the claim back to the queue. */
    @Transactional
    public ClaimDetailResponse release(UUID claimId, ReleaseRequest request) {
        var actor = access.current();
        var claim = claimAccess.forUpdate(claimId, actor);
        requireOpen(claim);
        if (!actor.can(Permissions.CLAIM_RELEASE, claim.getMarketCode())) {
            throw new AccessDeniedException("You can't release claims in " + claim.getMarketCode());
        }
        var role = request == null || request.role() == null ? null : request.role().trim().toUpperCase();
        var mine = assignments.findByClaimIdAndEndedAtIsNull(claim.getId()).stream()
            .filter(a -> a.getAssigneeId().equals(actor.id()))
            .filter(a -> role == null || a.getAssignmentRole().equals(role))
            .toList();
        if (mine.isEmpty()) {
            throw new ConflictException("NOT_ASSIGNED", "You aren't working on this claim" + (role == null ? "." : " as " + role + "."));
        }
        if (mine.size() > 1) {
            throw new BusinessRuleException("ROLE_REQUIRED", "You hold several roles on this claim; say which to release.");
        }
        var assignment = mine.getFirst();
        assignment.setEndedAt(clock.instant());
        assignment.setEndReason(AssignmentEndReason.RELEASED);
        lifecycle.record(claim.getId(), ClaimEventType.RELEASED, e -> {
            e.setFromAssigneeId(actor.id());
            e.setReason(ClaimLifecycle.blankToNull(request == null ? null : request.note()));
            e.setDetails(lifecycle.toJson(Map.of("role", assignment.getAssignmentRole())));
        });
        return views.detail(claim, actor);
    }

    /** A supervisor gives a role's work on the claim to someone else, with a reason (D8). */
    @Transactional
    public ClaimDetailResponse reassign(UUID claimId, ReassignRequest request) {
        var actor = access.current();
        var claim = claimAccess.forUpdate(claimId, actor);
        requireOpen(claim);
        if (!actor.can(Permissions.CLAIM_REASSIGN, claim.getMarketCode())) {
            throw new AccessDeniedException("You can't reassign claims in " + claim.getMarketCode());
        }
        var role = request.role().trim().toUpperCase();
        if (!WORK_ROLES.contains(role)) {
            throw new BusinessRuleException("INVALID_ROLE", "Role must be REVIEWER, SURVEYOR or SUPERVISOR.");
        }
        var assignee = users.findById(request.assigneeId())
            .filter(u -> u.getUserType() == UserType.STAFF && u.getStatus() == UserStatus.ACTIVE)
            .filter(u -> staffRoles.existsById(new StaffMarketRoleId(u.getId(), claim.getMarketCode(), role)))
            .orElseThrow(() -> new BusinessRuleException("ASSIGNEE_NOT_ELIGIBLE",
                "That person isn't an active %s in %s.".formatted(role.toLowerCase(), claim.getMarketCode())));

        var current = activeHolder(claim.getId(), role);
        if (current.isPresent() && current.get().getAssigneeId().equals(assignee.getId())) {
            throw new ConflictException("ALREADY_ASSIGNED", "They're already working on this claim as " + role.toLowerCase() + ".");
        }
        current.ifPresent(old -> {
            old.setEndedAt(clock.instant());
            old.setEndReason(AssignmentEndReason.REASSIGNED);
            // Saved first: one active person per role is enforced by a unique index.
            assignments.saveAndFlush(old);
        });

        var assignment = new ClaimAssignment();
        assignment.setClaimId(claim.getId());
        assignment.setAssigneeId(assignee.getId());
        assignment.setAssignmentRole(role);
        assignment.setAssignmentType(current.isPresent() ? AssignmentType.REASSIGNED : AssignmentType.ASSIGNED);
        assignment.setNote(request.reason().trim());
        assignments.save(assignment);

        lifecycle.record(claim.getId(), ClaimEventType.REASSIGNED, e -> {
            e.setFromAssigneeId(current.map(ClaimAssignment::getAssigneeId).orElse(null));
            e.setToAssigneeId(assignee.getId());
            e.setReason(request.reason().trim());
            e.setDetails(lifecycle.toJson(Map.of("role", role)));
        });
        startReviewIfReceived(claim);
        return views.detail(claim, actor);
    }

    /** A plain status move, e.g. to PENDING_APPROVAL, back to UNDER_REVIEW, or a rejection with a reason. */
    @Transactional
    public ClaimDetailResponse transition(UUID claimId, TransitionRequest request) {
        var actor = access.current();
        var claim = claimAccess.forUpdate(claimId, actor);
        var to = request.toSubStatus().trim().toUpperCase();
        if (DEDICATED.containsKey(to)) {
            throw new BusinessRuleException("USE_DEDICATED_ENDPOINT",
                "Moving to %s needs more information: use %s.".formatted(to, DEDICATED.get(to)));
        }
        var transition = lifecycle.transition(claim, to);
        lifecycle.checkMayMake(transition, claim, actor);
        lifecycle.move(claim, transition, request.reason(), null);
        return views.detail(claim, actor);
    }

    /** Ask the claimant for documents: the request is emailed and shown on their claim (D24). */
    @Transactional
    public ClaimDetailResponse requestDocuments(UUID claimId, DocumentRequestRequest request) {
        var actor = access.current();
        var claim = claimAccess.forUpdate(claimId, actor);
        var transition = lifecycle.transition(claim, ClaimLifecycle.DOCUMENTS_REQUESTED);
        lifecycle.checkMayMake(transition, claim, actor);
        var message = request.message().trim();
        lifecycle.record(claim.getId(), ClaimEventType.DOCUMENT_REQUESTED, e -> {
            e.setDetails(lifecycle.toJson(Map.of("message", message)));
            e.setVisibleToClaimant(true);
        });
        lifecycle.move(claim, transition, null, null);
        return views.detail(claim, actor);
    }

    /**
     * Approve and settle the claim (D16, D18). The amount must be within the approver's
     * limit in the claim's market (the highest of their roles there). Above it, the
     * refusal is recorded in the trail and the claim stays in PENDING_APPROVAL.
     */
    @Transactional
    public ApprovalOutcome approve(UUID claimId, ApprovalRequest request) {
        var actor = access.current();
        var claim = claimAccess.forUpdate(claimId, actor);
        var transition = lifecycle.transition(claim, ClaimLifecycle.APPROVED);
        lifecycle.checkMayMake(transition, claim, actor);

        var amount = request.approvedAmount();
        var policy = policies.findById(claim.getPolicyId()).orElseThrow();
        if (amount.compareTo(policy.getSumInsured()) > 0) {
            throw new BusinessRuleException("ABOVE_SUM_INSURED",
                "%s %s is more than the policy's sum insured, %s.".formatted(amount, claim.getCurrencyCode(), policy.getSumInsured()));
        }
        var limit = approvalLimit(actor, claim);
        if (limit.isPresent() && amount.compareTo(limit.get()) > 0) {
            lifecycle.record(claim.getId(), ClaimEventType.APPROVAL_REFUSED_OVER_LIMIT, e -> {
                e.setReason("Amount above the approver's limit");
                e.setDetails(lifecycle.toJson(Map.of("approvedAmount", amount, "limit", limit.get(),
                    "currencyCode", claim.getCurrencyCode())));
            });
            return new ApprovalOutcome(views.detail(claim, actor), new BusinessRuleException("OVER_APPROVAL_LIMIT",
                "%s %s is above your approval limit of %s %s. A supervisor can approve it.".formatted(
                    amount, claim.getCurrencyCode(), limit.get(), claim.getCurrencyCode())));
        }

        claim.setApprovedAmount(amount);
        claim.setApprovedBy(actor.id());
        claim.setApprovedAt(clock.instant());
        var details = new LinkedHashMap<String, Object>();
        details.put("approvedAmount", amount);
        details.put("currencyCode", claim.getCurrencyCode());
        details.put("limitApplied", limit.map(Object.class::cast).orElse("none"));
        lifecycle.record(claim.getId(), ClaimEventType.CLAIM_APPROVED, e -> {
            e.setReason(ClaimLifecycle.blankToNull(request.note()));
            e.setDetails(lifecycle.toJson(details));
            e.setVisibleToClaimant(true);
        });
        lifecycle.move(claim, transition, null, null);
        metrics.approved(claim, amount);
        log.info("Claim {} approved for {} {} by {}", claim.getClaimNumber(), amount, claim.getCurrencyCode(), actor.id());
        return new ApprovalOutcome(views.detail(claim, actor), null);
    }

    /** The claimant withdraws their own claim while it's still open. */
    @Transactional
    public ClaimDetailResponse withdraw(UUID claimId, WithdrawalRequest request) {
        var actor = access.current();
        var claim = claimAccess.forUpdate(claimId, actor);
        var transition = lifecycle.transition(claim, ClaimLifecycle.WITHDRAWN_BY_CLAIMANT);
        lifecycle.checkMayMake(transition, claim, actor);
        lifecycle.move(claim, transition, request == null ? null : request.reason(), null);
        return views.detail(claim, actor);
    }

    /**
     * The highest limit among the person's approving roles in the claim's market, in the
     * market's currency (D28); empty means no limit. A role with CLAIM_APPROVE but no limit
     * row for the market, or a limit in another currency than the claim's, approves nothing.
     */
    Optional<BigDecimal> approvalLimit(Actor actor, Claim claim) {
        var market = claim.getMarketCode();
        BigDecimal highest = BigDecimal.ZERO;
        for (var role : actor.rolesIn(market)) {
            if (!rolePermissions.existsById(new RolePermissionId(role, Permissions.CLAIM_APPROVE))) {
                continue;
            }
            var limit = approvalLimits.findById(new ApprovalLimitId(role, market))
                .filter(l -> {
                    var sameCurrency = l.getCurrencyCode().equals(claim.getCurrencyCode());
                    if (!sameCurrency) {
                        log.warn("Approval limit for {} in {} is in {}, but claim {} is in {}; not applied",
                            role, market, l.getCurrencyCode(), claim.getClaimNumber(), claim.getCurrencyCode());
                    }
                    return sameCurrency;
                });
            if (limit.isPresent() && limit.get().getMaxAmount() == null) {
                return Optional.empty();
            }
            var max = limit.map(ApprovalLimit::getMaxAmount).orElse(BigDecimal.ZERO);
            if (max.compareTo(highest) > 0) {
                highest = max;
            }
        }
        return Optional.of(highest);
    }

    private String pickUpRole(Claim claim, Actor actor, String requested) {
        var held = actor.rolesIn(claim.getMarketCode());
        if (requested != null && !requested.isBlank()) {
            var role = requested.trim().toUpperCase();
            if (!WORK_ROLES.contains(role) || !held.contains(role)) {
                throw new AccessDeniedException("You aren't a %s in %s.".formatted(role.toLowerCase(), claim.getMarketCode()));
            }
            return role;
        }
        var needed = ClaimLifecycle.stageRole(claim.getSubStatusCode());
        if (held.contains(needed)) {
            return needed;
        }
        if (held.contains(ClaimLifecycle.SUPERVISOR)) {
            return ClaimLifecycle.SUPERVISOR;
        }
        return held.stream().filter(WORK_ROLES::contains).sorted().findFirst()
            .orElseThrow(() -> new AccessDeniedException("You have no role that works on claims in " + claim.getMarketCode()));
    }

    private Optional<ClaimAssignment> activeHolder(UUID claimId, String role) {
        return assignments.findByClaimIdAndEndedAtIsNull(claimId).stream()
            .filter(a -> a.getAssignmentRole().equals(role)).findFirst();
    }

    private void startReviewIfReceived(Claim claim) {
        if (ClaimLifecycle.RECEIVED.equals(claim.getSubStatusCode())) {
            lifecycle.move(claim, lifecycle.transition(claim, ClaimLifecycle.UNDER_REVIEW), null, null);
        }
    }

    private static void requireOpen(Claim claim) {
        if (claim.getClosedAt() != null) {
            throw new ConflictException("CLAIM_CLOSED", "Claim %s is closed.".formatted(claim.getClaimNumber()));
        }
    }
}
