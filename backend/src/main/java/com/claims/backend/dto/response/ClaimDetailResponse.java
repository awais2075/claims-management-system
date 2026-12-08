package com.claims.backend.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One claim in full. Fields marked staff-only are left out for claimants: the internal
 * sub-status, who is working on it, who approved it and the claimant's contact details.
 *
 * @param statusReason      claimant-facing: why it was rejected or withdrawn (never shown for suspected fraud)
 * @param documentRequest   claimant-facing: what to upload, while the claim is waiting for documents
 * @param version           changes whenever the claim does; reload when it differs from what you showed
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ClaimDetailResponse(
        UUID id,
        String claimNumber,
        String claimType,
        String marketCode,
        String status,
        String statusName,
        String subStatus,
        String subStatusName,
        String lossCause,
        String lossCauseName,
        Instant incidentAt,
        String incidentLocation,
        String description,
        BigDecimal claimedAmount,
        BigDecimal approvedAmount,
        Instant approvedAt,
        PersonRef approvedBy,
        String currencyCode,
        Instant submittedAt,
        Instant closedAt,
        String statusReason,
        String documentRequest,
        PolicyResponse policy,
        MotorDetails motor,
        PropertyDetails property,
        Contact claimant,
        List<AssigneeResponse> assignees,
        int version) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record MotorDetails(String driverName, String driverLicenseNo, boolean driverIsPolicyholder,
                               boolean thirdPartyInvolved, String thirdPartyDetails, String policeReportNo,
                               String preferredWorkshop) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PropertyDetails(String damagedItems, Boolean habitable, boolean emergencyRepairsDone) {
    }

    public record Contact(UUID id, String fullName, String email, String phone) {
    }
}
