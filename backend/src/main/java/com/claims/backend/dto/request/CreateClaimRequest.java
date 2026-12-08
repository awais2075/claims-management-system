package com.claims.backend.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * A claimant's new claim. Send {@code motor} for a motor policy or {@code property} for a
 * property policy, not both.
 *
 * @param incidentAt when it happened, with the claimant's UTC offset; the offset decides
 *                   which calendar day is checked against the policy's cover dates
 */
public record CreateClaimRequest(
        @NotNull UUID policyId,
        @NotBlank String lossCause,
        @NotNull @PastOrPresent OffsetDateTime incidentAt,
        @NotBlank @Size(max = 500) String incidentLocation,
        @NotBlank @Size(max = 5000) String description,
        @Positive @Digits(integer = 16, fraction = 2) BigDecimal claimedAmount,
        @Valid MotorDetails motor,
        @Valid PropertyDetails property) {

    /** What happened in a motor incident. The vehicle itself comes from the policy. */
    public record MotorDetails(
            @NotBlank @Size(max = 200) String driverName,
            @Size(max = 50) String driverLicenseNo,
            @NotNull Boolean driverIsPolicyholder,
            @NotNull Boolean thirdPartyInvolved,
            @Size(max = 2000) String thirdPartyDetails,
            @Size(max = 100) String policeReportNo,
            @Size(max = 200) String preferredWorkshop) {
    }

    /** What happened in a property incident. The property itself comes from the policy. */
    public record PropertyDetails(
            @NotBlank @Size(max = 5000) String damagedItems,
            Boolean habitable,
            @NotNull Boolean emergencyRepairsDone) {
    }
}
