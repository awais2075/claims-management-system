package com.claims.backend.service;

import static com.claims.backend.repository.ClaimSpecifications.assignedTo;
import static com.claims.backend.repository.ClaimSpecifications.claimNumberContains;
import static com.claims.backend.repository.ClaimSpecifications.equalTo;
import static com.claims.backend.repository.ClaimSpecifications.inMarkets;
import static com.claims.backend.repository.ClaimSpecifications.ofClaimant;
import static com.claims.backend.repository.ClaimSpecifications.open;
import static com.claims.backend.repository.ClaimSpecifications.waitingForPickUp;

import com.claims.backend.dto.response.ActionResponse;
import com.claims.backend.dto.response.AssignmentResponse;
import com.claims.backend.dto.response.ClaimDetailResponse;
import com.claims.backend.dto.response.ClaimListItemResponse;
import com.claims.backend.dto.response.DashboardResponse;
import com.claims.backend.dto.response.EventResponse;
import com.claims.backend.dto.response.PageResponse;
import com.claims.backend.dto.response.TimelineEntryResponse;
import com.claims.backend.error.BusinessRuleException;
import com.claims.backend.model.Claim;
import com.claims.backend.model.ClaimAssignment;
import com.claims.backend.model.ClaimEvent;
import com.claims.backend.repository.ClaimAssignmentRepository;
import com.claims.backend.repository.ClaimEventRepository;
import com.claims.backend.repository.ClaimRepository;
import com.claims.backend.repository.ClaimSubStatusRepository;
import com.claims.backend.security.AccessService;
import com.claims.backend.security.Actor;
import com.claims.backend.security.Permissions;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read-only views of claims, shaped for the frontend's screens. */
@Service
@Transactional(readOnly = true)
public class ClaimQueryService {

    /**
     * Filters for the claim list. Claimants only use status. {@code assignment} is MINE
     * (claims you're working on), UNASSIGNED (waiting to be picked up) or empty for all.
     * {@code state} is OPEN (not yet closed), CLOSED or empty for both.
     */
    public record ClaimFilter(String status, String subStatus, String market, String claimType, String assignment,
                              String q, String sort, String state) {
    }

    private static final Set<String> STAFF_ROLES = Set.of(ClaimLifecycle.REVIEWER, ClaimLifecycle.SURVEYOR,
        ClaimLifecycle.SUPERVISOR);

    private final AccessService access;
    private final ClaimAccess claimAccess;
    private final ClaimRepository claims;
    private final ClaimAssignmentRepository assignments;
    private final ClaimEventRepository events;
    private final ClaimSubStatusRepository subStatuses;
    private final ClaimLifecycle lifecycle;
    private final ClaimViews views;

    public ClaimQueryService(AccessService access, ClaimAccess claimAccess, ClaimRepository claims,
                             ClaimAssignmentRepository assignments, ClaimEventRepository events,
                             ClaimSubStatusRepository subStatuses, ClaimLifecycle lifecycle, ClaimViews views) {
        this.access = access;
        this.claimAccess = claimAccess;
        this.claims = claims;
        this.assignments = assignments;
        this.events = events;
        this.subStatuses = subStatuses;
        this.lifecycle = lifecycle;
        this.views = views;
    }

    public PageResponse<ClaimListItemResponse> list(ClaimFilter filter, int page, int size) {
        var actor = access.current();
        Specification<Claim> spec;
        if (actor.isClaimant()) {
            spec = Specification.allOf(ofClaimant(actor.id()), equalTo("statusCode", filter.status()), state(filter.state()));
        } else {
            var markets = actor.marketsWith(Permissions.CLAIM_VIEW);
            if (filter.market() != null && !filter.market().isBlank()) {
                markets.retainAll(Set.of(filter.market().trim().toUpperCase()));
            }
            var parts = new ArrayList<Specification<Claim>>(List.of(inMarkets(markets),
                equalTo("statusCode", filter.status()), equalTo("subStatusCode", filter.subStatus()),
                equalTo("claimType", filter.claimType()), claimNumberContains(filter.q()), state(filter.state())));
            var assignment = filter.assignment() == null ? "" : filter.assignment().trim().toUpperCase();
            switch (assignment) {
                case "" , "ALL" -> { }
                case "MINE" -> parts.add(assignedTo(actor.id()));
                case "UNASSIGNED" -> parts.add(waitingForPickUp());
                default -> throw new BusinessRuleException("INVALID_FILTER", "assignment must be MINE, UNASSIGNED or ALL.");
            }
            spec = Specification.allOf(parts);
        }
        var direction = "oldest".equalsIgnoreCase(filter.sort()) ? Sort.Direction.ASC : Sort.Direction.DESC;
        var pageable = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 100), Sort.by(direction, "createdAt"));
        var result = claims.findAll(spec, pageable);
        return PageResponse.of(result, views.listItems(result.getContent(), actor));
    }

    private static Specification<Claim> state(String state) {
        var value = state == null ? "" : state.trim().toUpperCase();
        return switch (value) {
            case "", "ALL" -> Specification.unrestricted();
            case "OPEN" -> open();
            case "CLOSED" -> (root, query, cb) -> cb.isNotNull(root.get("closedAt"));
            default -> throw new BusinessRuleException("INVALID_FILTER", "state must be OPEN, CLOSED or ALL.");
        };
    }

    public ClaimDetailResponse get(UUID claimId) {
        var actor = access.current();
        return views.detail(claimAccess.viewable(claimId, actor), actor);
    }

    /** The claimant-safe history of the claim; staff can read it too, to see what the claimant sees. */
    public List<TimelineEntryResponse> timeline(UUID claimId) {
        var actor = access.current();
        return views.timeline(claimAccess.viewable(claimId, actor));
    }

    /** The full trail, for staff only (D7). */
    public List<EventResponse> events(UUID claimId) {
        var actor = requireStaff();
        var claim = claimAccess.viewable(claimId, actor);
        var trail = events.findByClaimIdOrderByCreatedAtAscIdAsc(claim.getId());
        var people = views.people(trail.stream()
            .flatMap(e -> Stream.of(e.getCreatedBy(), e.getFromAssigneeId(), e.getToAssigneeId())).toList());
        return trail.stream().map(e -> new EventResponse(e.getId(), e.getEventType().name(), e.getCreatedAt(),
            ClaimViews.ref(e.getCreatedBy(), people), actorType(e, people), e.getFromSubStatus(), e.getToSubStatus(),
            ClaimViews.ref(e.getFromAssigneeId(), people), ClaimViews.ref(e.getToAssigneeId(), people), e.getReason(),
            lifecycle.fromJson(e.getDetails()), e.isVisibleToClaimant())).toList();
    }

    private static String actorType(ClaimEvent e, java.util.Map<UUID, com.claims.backend.model.User> people) {
        var user = people.get(e.getCreatedBy());
        return user == null ? null : user.getUserType().name();
    }

    /** Everyone who has worked on the claim, and when (D8). Staff only. */
    public List<AssignmentResponse> assignments(UUID claimId) {
        var actor = requireStaff();
        var claim = claimAccess.viewable(claimId, actor);
        var history = assignments.findByClaimIdOrderByCreatedAtAsc(claim.getId());
        var people = views.people(history.stream()
            .flatMap(a -> Stream.of(a.getAssigneeId(), a.getCreatedBy(), a.getUpdatedBy())).toList());
        return history.stream().map(a -> new AssignmentResponse(a.getId(), a.getAssignmentRole(),
            ClaimViews.ref(a.getAssigneeId(), people), a.getAssignmentType().name(), a.getCreatedAt(),
            ClaimViews.ref(a.getCreatedBy(), people), a.getEndedAt(),
            a.getEndReason() == null ? null : a.getEndReason().name(),
            a.getEndedAt() == null ? null : ClaimViews.ref(a.getUpdatedBy(), people), a.getNote())).toList();
    }

    public DashboardResponse dashboard() {
        var actor = access.current();
        var byStatus = new LinkedHashMap<String, Long>();
        if (actor.isClaimant()) {
            claims.countByStatusForClaimant(actor.id()).forEach(c -> byStatus.put(c.getStatus(), c.getTotal()));
            return new DashboardResponse(byStatus, null, null, null);
        }
        var markets = actor.marketsWith(Permissions.CLAIM_VIEW);
        if (!markets.isEmpty()) {
            claims.countByStatusInMarkets(markets).forEach(c -> byStatus.put(c.getStatus(), c.getTotal()));
        }
        var mine = (long) assignments.findByAssigneeIdAndEndedAtIsNull(actor.id()).size();
        var queue = claims.count(Specification.allOf(inMarkets(actor.marketsWith(Permissions.CLAIM_PICK_UP)),
            waitingForPickUp()));
        return new DashboardResponse(byStatus, mine, queue, markets);
    }

    /** What the signed-in person can do to this claim now, so the frontend shows only working buttons. */
    public List<ActionResponse> actions(UUID claimId) {
        var actor = access.current();
        var claim = claimAccess.viewable(claimId, actor);
        var open = claim.getClosedAt() == null;
        var active = assignments.findByClaimIdAndEndedAtIsNull(claim.getId());
        var result = new ArrayList<ActionResponse>();

        if (actor.isStaff() && open) {
            var market = claim.getMarketCode();
            var taken = active.stream().map(ClaimAssignment::getAssignmentRole).toList();
            if (actor.can(Permissions.CLAIM_PICK_UP, market)) {
                var roles = actor.rolesIn(market).stream()
                    .filter(STAFF_ROLES::contains).filter(r -> !taken.contains(r)).sorted().toList();
                if (!roles.isEmpty()) {
                    result.add(new ActionResponse("PICK_UP", null, null, roles));
                }
            }
            var mine = active.stream().filter(a -> a.getAssigneeId().equals(actor.id()))
                .map(ClaimAssignment::getAssignmentRole).sorted().toList();
            if (!mine.isEmpty()) {
                result.add(new ActionResponse("RELEASE", null, null, mine));
            }
            if (actor.can(Permissions.CLAIM_REASSIGN, market)) {
                result.add(new ActionResponse("REASSIGN", null, true, STAFF_ROLES.stream().sorted().toList()));
            }
        }
        var targetStatus = new java.util.HashMap<String, String>();
        subStatuses.findAll().forEach(s -> targetStatus.put(s.getCode(), s.getStatusCode()));
        for (var t : lifecycle.transitionsFrom(claim)) {
            if (lifecycle.mayMake(t, claim, actor, active)) {
                result.add(new ActionResponse(actionFor(t.getToSubStatus(), targetStatus.get(t.getToSubStatus())),
                    t.getToSubStatus(), t.isRequiresReason(), null));
            }
        }
        if (open) {
            result.add(ActionResponse.simple("UPLOAD_DOCUMENT"));
        }
        if (actor.isStaff()) {
            result.add(ActionResponse.simple("ADD_NOTE"));
        }
        return result;
    }

    /** Which endpoint makes a move: special moves have their own, the rest use /transitions. */
    static String actionFor(String toSubStatus, String toStatus) {
        return switch (toSubStatus) {
            case ClaimLifecycle.APPROVED -> "APPROVE";
            case ClaimLifecycle.DOCUMENTS_REQUESTED -> "REQUEST_DOCUMENTS";
            case ClaimLifecycle.SURVEY_SCHEDULED -> "SCHEDULE_SURVEY";
            case ClaimLifecycle.SURVEY_COMPLETED -> "COMPLETE_SURVEY";
            case ClaimLifecycle.WITHDRAWN_BY_CLAIMANT -> "WITHDRAW";
            default -> "REJECTED".equals(toStatus) ? "REJECT" : "MOVE";
        };
    }

    private Actor requireStaff() {
        var actor = access.current();
        if (!actor.isStaff()) {
            throw new AccessDeniedException("Staff only");
        }
        return actor;
    }
}
