package com.claims.backend.service;

import com.claims.backend.config.ClaimsProperties;
import com.claims.backend.dto.response.AssigneeResponse;
import com.claims.backend.dto.response.ClaimDetailResponse;
import com.claims.backend.dto.response.ClaimListItemResponse;
import com.claims.backend.dto.response.PersonRef;
import com.claims.backend.dto.response.PolicyResponse;
import com.claims.backend.dto.response.TimelineEntryResponse;
import com.claims.backend.model.Claim;
import com.claims.backend.model.ClaimAssignment;
import com.claims.backend.model.ClaimEvent;
import com.claims.backend.model.ClaimSubStatus;
import com.claims.backend.model.Policy;
import com.claims.backend.model.User;
import com.claims.backend.model.enums.ClaimEventType;
import com.claims.backend.repository.ClaimAssignmentRepository;
import com.claims.backend.repository.ClaimEventRepository;
import com.claims.backend.repository.ClaimStatusRepository;
import com.claims.backend.repository.ClaimSubStatusRepository;
import com.claims.backend.repository.MotorClaimDetailsRepository;
import com.claims.backend.repository.PolicyMotorVehicleRepository;
import com.claims.backend.repository.PolicyPropertyRepository;
import com.claims.backend.repository.PolicyRepository;
import com.claims.backend.repository.PropertyClaimDetailsRepository;
import com.claims.backend.repository.UserRepository;
import com.claims.backend.security.Actor;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Turns claims into API responses. Claimants never get the internal sub-status, who is
 * working on the claim, staff names or why a claim was flagged as suspected fraud (D5).
 */
@Component
public class ClaimViews {

    private final UserRepository users;
    private final PolicyRepository policies;
    private final PolicyMotorVehicleRepository vehicles;
    private final PolicyPropertyRepository properties;
    private final MotorClaimDetailsRepository motorDetails;
    private final PropertyClaimDetailsRepository propertyDetails;
    private final ClaimAssignmentRepository assignments;
    private final ClaimEventRepository events;
    private final ClaimStatusRepository statuses;
    private final ClaimSubStatusRepository subStatuses;
    private final ClaimsProperties claimsProperties;
    private final ClaimLifecycle lifecycle;

    public ClaimViews(UserRepository users, PolicyRepository policies, PolicyMotorVehicleRepository vehicles,
                      PolicyPropertyRepository properties, MotorClaimDetailsRepository motorDetails,
                      PropertyClaimDetailsRepository propertyDetails, ClaimAssignmentRepository assignments,
                      ClaimEventRepository events, ClaimStatusRepository statuses, ClaimSubStatusRepository subStatuses,
                      ClaimsProperties claimsProperties, ClaimLifecycle lifecycle) {
        this.users = users;
        this.policies = policies;
        this.vehicles = vehicles;
        this.properties = properties;
        this.motorDetails = motorDetails;
        this.propertyDetails = propertyDetails;
        this.assignments = assignments;
        this.events = events;
        this.statuses = statuses;
        this.subStatuses = subStatuses;
        this.claimsProperties = claimsProperties;
        this.lifecycle = lifecycle;
    }

    public List<ClaimListItemResponse> listItems(List<Claim> page, Actor actor) {
        Map<UUID, List<AssigneeResponse>> assigneesByClaim = Map.of();
        if (actor.isStaff() && !page.isEmpty()) {
            var active = assignments.findByClaimIdInAndEndedAtIsNull(page.stream().map(Claim::getId).toList());
            var people = people(active.stream().map(ClaimAssignment::getAssigneeId).toList());
            assigneesByClaim = active.stream().collect(Collectors.groupingBy(ClaimAssignment::getClaimId,
                Collectors.mapping(a -> assignee(a, people), Collectors.toList())));
        }
        var result = new java.util.ArrayList<ClaimListItemResponse>();
        for (var c : page) {
            result.add(new ClaimListItemResponse(c.getId(), c.getClaimNumber(), c.getClaimType(), c.getMarketCode(),
                c.getStatusCode(), actor.isStaff() ? c.getSubStatusCode() : null, c.getLossCause(),
                c.getClaimedAmount(), c.getApprovedAmount(), c.getCurrencyCode(), c.getIncidentAt(),
                c.getCreatedAt(), c.getClosedAt(),
                actor.isStaff() ? assigneesByClaim.getOrDefault(c.getId(), List.of()) : null));
        }
        return result;
    }

    public ClaimDetailResponse detail(Claim c, Actor actor) {
        var staff = actor.isStaff();
        var sub = subStatuses.findById(c.getSubStatusCode()).orElseThrow();
        var statusName = statuses.findById(c.getStatusCode()).map(s -> s.getName()).orElse(c.getStatusCode());
        var lossCauseName = claimsProperties.type(c.getClaimType())
            .map(t -> t.lossCauses().get(c.getLossCause())).orElse(c.getLossCause());
        var policy = policy(policies.findById(c.getPolicyId()).orElseThrow());

        ClaimDetailResponse.MotorDetails motor = motorDetails.findById(c.getId())
            .map(m -> new ClaimDetailResponse.MotorDetails(m.getDriverName(), m.getDriverLicenseNo(),
                m.isDriverIsPolicyholder(), m.isThirdPartyInvolved(), m.getThirdPartyDetails(),
                m.getPoliceReportNo(), m.getPreferredWorkshop()))
            .orElse(null);
        ClaimDetailResponse.PropertyDetails property = propertyDetails.findById(c.getId())
            .map(p -> new ClaimDetailResponse.PropertyDetails(p.getDamagedItems(), p.getHabitable(),
                p.isEmergencyRepairsDone()))
            .orElse(null);

        ClaimDetailResponse.Contact claimant = null;
        List<AssigneeResponse> assignees = null;
        PersonRef approvedBy = null;
        if (staff) {
            var claimantUser = users.findById(c.getClaimantId()).orElseThrow();
            claimant = new ClaimDetailResponse.Contact(claimantUser.getId(), claimantUser.getFullName(),
                claimantUser.getEmail(), claimantUser.getPhone());
            var active = assignments.findByClaimIdAndEndedAtIsNull(c.getId());
            var people = people(active.stream().map(ClaimAssignment::getAssigneeId).toList());
            assignees = active.stream().map(a -> assignee(a, people)).toList();
            approvedBy = c.getApprovedBy() == null ? null : person(c.getApprovedBy());
        }

        return new ClaimDetailResponse(c.getId(), c.getClaimNumber(), c.getClaimType(), c.getMarketCode(),
            c.getStatusCode(), statusName, staff ? sub.getCode() : null, staff ? sub.getName() : null,
            c.getLossCause(), lossCauseName, c.getIncidentAt(), c.getIncidentLocation(), c.getDescription(),
            c.getClaimedAmount(), c.getApprovedAmount(), c.getApprovedAt(), approvedBy, c.getCurrencyCode(),
            c.getCreatedAt(), c.getClosedAt(), staff ? null : statusReason(c), documentRequest(c), policy,
            motor, property, claimant, assignees, c.getVersion());
    }

    /** What the claimant sees of their claim's history: only entries marked for them, in plain words. */
    public List<TimelineEntryResponse> timeline(Claim claim) {
        var subStatusById = subStatuses.findAll().stream().collect(Collectors.toMap(ClaimSubStatus::getCode, Function.identity()));
        var statusNames = statuses.findAll().stream().collect(Collectors.toMap(s -> s.getCode(), s -> s.getName()));
        return events.findByClaimIdAndVisibleToClaimantTrueOrderByCreatedAtAscIdAsc(claim.getId()).stream()
            .map(e -> timelineEntry(e, claim, subStatusById, statusNames))
            .toList();
    }

    private TimelineEntryResponse timelineEntry(ClaimEvent e, Claim claim, Map<String, ClaimSubStatus> subStatusById,
                                                Map<String, String> statusNames) {
        var details = lifecycle.fromJson(e.getDetails());
        var type = e.getEventType().name();
        return switch (e.getEventType()) {
            case SUBMITTED -> new TimelineEntryResponse(type, e.getCreatedAt(), "Claim submitted", null);
            case STATUS_CHANGED -> {
                var target = subStatusById.get(e.getToSubStatus());
                var status = target == null ? null : target.getStatusCode();
                var title = "Status changed to " + statusNames.getOrDefault(status, status);
                var showReason = ("REJECTED".equals(status) && !ClaimLifecycle.FRAUD_SUSPECTED.equals(e.getToSubStatus()))
                    || "WITHDRAWN".equals(status);
                yield new TimelineEntryResponse(type, e.getCreatedAt(), title, showReason ? e.getReason() : null);
            }
            case DOCUMENT_REQUESTED -> new TimelineEntryResponse(type, e.getCreatedAt(), "More documents needed",
                details == null ? null : (String) details.get("message"));
            case DOCUMENT_UPLOADED -> new TimelineEntryResponse(type, e.getCreatedAt(), "Document uploaded",
                details == null ? null : (String) details.get("fileName"));
            case SURVEY_SCHEDULED -> new TimelineEntryResponse(type, e.getCreatedAt(), "Survey visit scheduled",
                details == null ? null : "%s at %s".formatted(details.get("scheduledAt"), details.get("location")));
            case SURVEY_COMPLETED -> new TimelineEntryResponse(type, e.getCreatedAt(), "Survey completed", null);
            case CLAIM_APPROVED -> new TimelineEntryResponse(type, e.getCreatedAt(), "Claim approved",
                details == null ? null : "%s %s".formatted(details.get("approvedAmount"), claim.getCurrencyCode()));
            default -> new TimelineEntryResponse(type, e.getCreatedAt(), type, null);
        };
    }

    /** Why a closed claim ended as it did, for the claimant; never for suspected fraud. */
    private String statusReason(Claim c) {
        var rejected = "REJECTED".equals(c.getStatusCode()) && !ClaimLifecycle.FRAUD_SUSPECTED.equals(c.getSubStatusCode());
        if (!rejected && !"WITHDRAWN".equals(c.getStatusCode())) {
            return null;
        }
        return events.findFirstByClaimIdAndEventTypeOrderByCreatedAtDescIdDesc(c.getId(), ClaimEventType.STATUS_CHANGED)
            .map(ClaimEvent::getReason).orElse(null);
    }

    /** The latest request text while the claim waits for documents. */
    private String documentRequest(Claim c) {
        if (!ClaimLifecycle.DOCUMENTS_REQUESTED.equals(c.getSubStatusCode())) {
            return null;
        }
        return events.findFirstByClaimIdAndEventTypeOrderByCreatedAtDescIdDesc(c.getId(), ClaimEventType.DOCUMENT_REQUESTED)
            .map(e -> lifecycle.fromJson(e.getDetails()))
            .map(d -> (String) d.get("message"))
            .orElse(null);
    }

    public PolicyResponse policy(Policy p) {
        var vehicle = vehicles.findById(p.getId())
            .map(v -> new PolicyResponse.Vehicle(v.getRegistrationNo(), v.getMake(), v.getModel(), v.getYear()))
            .orElse(null);
        var property = properties.findById(p.getId())
            .map(pp -> new PolicyResponse.Property(pp.getPropertyType().name(), pp.getAddressLine1(),
                pp.getAddressLine2(), pp.getCity(), pp.getStateProvince(), pp.getPostalCode(), pp.getOwnership().name()))
            .orElse(null);
        return new PolicyResponse(p.getId(), p.getPolicyNumber(), p.getClaimType(), p.getMarketCode(),
            p.getStatus().name(), p.getStartDate(), p.getEndDate(), p.getSumInsured(), p.getDeductible(),
            p.getCurrencyCode(), vehicle, property);
    }

    public Map<UUID, User> people(Collection<UUID> ids) {
        var wanted = new HashSet<UUID>(ids);
        wanted.remove(null);
        return wanted.isEmpty() ? Map.of()
            : users.findAllById(wanted).stream().collect(Collectors.toMap(User::getId, Function.identity()));
    }

    public PersonRef person(UUID id) {
        return id == null ? null : users.findById(id).map(u -> new PersonRef(u.getId(), u.getFullName())).orElse(null);
    }

    public static PersonRef ref(UUID id, Map<UUID, User> people) {
        if (id == null) {
            return null;
        }
        var user = people.get(id);
        return new PersonRef(id, user == null ? null : user.getFullName());
    }

    private static AssigneeResponse assignee(ClaimAssignment a, Map<UUID, User> people) {
        var user = people.get(a.getAssigneeId());
        return new AssigneeResponse(a.getAssignmentRole(), a.getAssigneeId(), user == null ? null : user.getFullName(),
            a.getCreatedAt());
    }

    static Comparator<ClaimAssignment> byRole() {
        return Comparator.comparing(ClaimAssignment::getAssignmentRole);
    }
}
