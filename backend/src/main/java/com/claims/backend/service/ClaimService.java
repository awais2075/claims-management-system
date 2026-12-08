package com.claims.backend.service;

import com.claims.backend.config.ClaimsProperties;
import com.claims.backend.dto.request.CreateClaimRequest;
import com.claims.backend.dto.response.ClaimResponse;
import com.claims.backend.error.BusinessRuleException;
import com.claims.backend.error.NotFoundException;
import com.claims.backend.model.Claim;
import com.claims.backend.model.ClaimEvent;
import com.claims.backend.model.MotorClaimDetails;
import com.claims.backend.model.Notification;
import com.claims.backend.model.Policy;
import com.claims.backend.model.PropertyClaimDetails;
import com.claims.backend.model.User;
import com.claims.backend.model.enums.ClaimEventType;
import com.claims.backend.model.enums.NotificationEvent;
import com.claims.backend.model.enums.NotificationStatus;
import com.claims.backend.model.enums.PolicyStatus;
import com.claims.backend.model.enums.UserStatus;
import com.claims.backend.model.enums.UserType;
import com.claims.backend.repository.ClaimEventRepository;
import com.claims.backend.repository.ClaimNumberGenerator;
import com.claims.backend.repository.ClaimRepository;
import com.claims.backend.repository.MotorClaimDetailsRepository;
import com.claims.backend.repository.NotificationRepository;
import com.claims.backend.repository.PolicyRepository;
import com.claims.backend.repository.PropertyClaimDetailsRepository;
import com.claims.backend.repository.UserRepository;
import com.claims.backend.security.CurrentUser;
import java.time.Clock;
import java.time.Instant;
import java.time.Year;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Creates claims: checks the policy and the request, then writes the claim and its first trail entry and email. */
@Service
public class ClaimService {

    static final String STATUS_SUBMITTED = "SUBMITTED";
    static final String SUB_STATUS_RECEIVED = "RECEIVED";
    static final String MOTOR = "MOTOR";

    private static final Logger log = LoggerFactory.getLogger(ClaimService.class);

    private final CurrentUser currentUser;
    private final UserRepository users;
    private final PolicyRepository policies;
    private final ClaimRepository claims;
    private final MotorClaimDetailsRepository motorDetails;
    private final PropertyClaimDetailsRepository propertyDetails;
    private final ClaimEventRepository events;
    private final NotificationRepository notifications;
    private final ClaimNumberGenerator claimNumbers;
    private final ClaimsProperties properties;
    private final Clock clock;

    public ClaimService(CurrentUser currentUser, UserRepository users, PolicyRepository policies, ClaimRepository claims,
                        MotorClaimDetailsRepository motorDetails, PropertyClaimDetailsRepository propertyDetails,
                        ClaimEventRepository events, NotificationRepository notifications,
                        ClaimNumberGenerator claimNumbers, ClaimsProperties properties, Clock clock) {
        this.currentUser = currentUser;
        this.users = users;
        this.policies = policies;
        this.claims = claims;
        this.motorDetails = motorDetails;
        this.propertyDetails = propertyDetails;
        this.events = events;
        this.notifications = notifications;
        this.claimNumbers = claimNumbers;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public ClaimResponse create(CreateClaimRequest request) {
        var claimant = activeClaimant();

        // Someone else's policy gets the same answer as a missing one, so policy ids can't be probed.
        var policy = policies.findById(request.policyId())
            .filter(p -> p.getPolicyholderId().equals(claimant.getId()))
            .orElseThrow(() -> new NotFoundException("Policy not found: " + request.policyId()));

        checkPolicyCoversIncident(policy, request);
        var type = properties.type(policy.getClaimType())
            .orElseThrow(() -> new IllegalStateException("No configuration for claim type " + policy.getClaimType()));
        checkLossCause(policy, type, request.lossCause());
        checkDetailsMatchType(policy, request);

        var now = clock.instant();
        var claimNumber = claimNumbers.next(policy.getMarketCode(), policy.getClaimType(), type.shortCode(),
            Year.now(clock).getValue(), claimant.getId());

        var claim = new Claim();
        claim.setClaimNumber(claimNumber);
        claim.setPolicyId(policy.getId());
        claim.setClaimantId(claimant.getId());
        claim.setMarketCode(policy.getMarketCode());
        claim.setClaimType(policy.getClaimType());
        claim.setLossCause(request.lossCause());
        claim.setIncidentAt(request.incidentAt().toInstant());
        claim.setIncidentLocation(request.incidentLocation());
        claim.setDescription(request.description());
        claim.setClaimedAmount(request.claimedAmount());
        claim.setCurrencyCode(policy.getCurrencyCode());
        claim.setStatusCode(STATUS_SUBMITTED);
        claim.setSubStatusCode(SUB_STATUS_RECEIVED);
        claims.save(claim);

        saveDetails(claim.getId(), request);
        recordSubmitted(claim.getId());
        queueSubmittedEmail(claim, claimant, now);

        log.info("Claim {} submitted on policy {} by user {}", claimNumber, policy.getPolicyNumber(), claimant.getId());
        return new ClaimResponse(claim.getId(), claimNumber, STATUS_SUBMITTED, claim.getClaimType(),
            claim.getMarketCode(), policy.getId(), policy.getPolicyNumber(), claim.getLossCause(),
            claim.getIncidentAt(), claim.getIncidentLocation(), claim.getClaimedAmount(), claim.getCurrencyCode(), now);
    }

    private User activeClaimant() {
        var user = users.findById(currentUser.requireId())
            .orElseThrow(() -> new AccessDeniedException("No portal account for this sign-in"));
        if (user.getUserType() != UserType.CLAIMANT || user.getStatus() != UserStatus.ACTIVE) {
            throw new AccessDeniedException("Only active claimant accounts can submit claims");
        }
        return user;
    }

    private void checkPolicyCoversIncident(Policy policy, CreateClaimRequest request) {
        if (policy.getStatus() != PolicyStatus.ACTIVE) {
            throw new BusinessRuleException("POLICY_NOT_ACTIVE",
                "Policy %s is %s, so it can't be claimed on.".formatted(policy.getPolicyNumber(),
                    policy.getStatus().name().toLowerCase()));
        }
        var incidentDate = request.incidentAt().toLocalDate();
        if (incidentDate.isBefore(policy.getStartDate()) || incidentDate.isAfter(policy.getEndDate())) {
            throw new BusinessRuleException("INCIDENT_OUTSIDE_COVER",
                "The incident date %s is outside the policy's cover, %s to %s.".formatted(incidentDate,
                    policy.getStartDate(), policy.getEndDate()));
        }
    }

    private void checkLossCause(Policy policy, ClaimsProperties.ClaimType type, String lossCause) {
        if (!type.lossCauses().containsKey(lossCause)) {
            var allowed = String.join(", ", type.lossCauses().keySet().stream().sorted().toList());
            throw new BusinessRuleException("INVALID_LOSS_CAUSE",
                "%s isn't a loss cause for %s claims. Allowed: %s.".formatted(lossCause,
                    policy.getClaimType().toLowerCase(), allowed));
        }
    }

    private void checkDetailsMatchType(Policy policy, CreateClaimRequest request) {
        var motor = MOTOR.equals(policy.getClaimType());
        var ok = motor
            ? request.motor() != null && request.property() == null
            : request.property() != null && request.motor() == null;
        if (!ok) {
            throw new BusinessRuleException("DETAILS_DONT_MATCH_POLICY",
                "Policy %s is a %s policy, so send %s details only.".formatted(policy.getPolicyNumber(),
                    policy.getClaimType().toLowerCase(), motor ? "motor" : "property"));
        }
    }

    private void saveDetails(UUID claimId, CreateClaimRequest request) {
        if (request.motor() != null) {
            var m = request.motor();
            var details = new MotorClaimDetails();
            details.setClaimId(claimId);
            details.setDriverName(m.driverName());
            details.setDriverLicenseNo(m.driverLicenseNo());
            details.setDriverIsPolicyholder(m.driverIsPolicyholder());
            details.setThirdPartyInvolved(m.thirdPartyInvolved());
            details.setThirdPartyDetails(m.thirdPartyDetails());
            details.setPoliceReportNo(m.policeReportNo());
            details.setPreferredWorkshop(m.preferredWorkshop());
            motorDetails.save(details);
        } else {
            var p = request.property();
            var details = new PropertyClaimDetails();
            details.setClaimId(claimId);
            details.setDamagedItems(p.damagedItems());
            details.setHabitable(p.habitable());
            details.setEmergencyRepairsDone(p.emergencyRepairsDone());
            propertyDetails.save(details);
        }
    }

    /** First entry in the append-only trail (D7). */
    private void recordSubmitted(UUID claimId) {
        var event = new ClaimEvent();
        event.setClaimId(claimId);
        event.setEventType(ClaimEventType.SUBMITTED);
        event.setToSubStatus(SUB_STATUS_RECEIVED);
        event.setVisibleToClaimant(true);
        events.save(event);
    }

    /** Queued in the outbox (D9); a sender job delivers it. */
    private void queueSubmittedEmail(Claim claim, User claimant, Instant now) {
        var email = new Notification();
        email.setClaimId(claim.getId());
        email.setRecipientId(claimant.getId());
        email.setRecipientEmail(claimant.getEmail());
        email.setEventCode(NotificationEvent.CLAIM_SUBMITTED);
        email.setSubject("We've received your claim " + claim.getClaimNumber());
        email.setStatus(NotificationStatus.PENDING);
        email.setAttempts((short) 0);
        email.setNextAttemptAt(now);
        notifications.save(email);
    }
}
