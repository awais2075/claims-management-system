package com.claims.backend.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A claim in a list. {@code subStatus} and {@code assignees} are for staff only and left out for claimants. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ClaimListItemResponse(
        UUID id,
        String claimNumber,
        String claimType,
        String marketCode,
        String status,
        String subStatus,
        String lossCause,
        BigDecimal claimedAmount,
        BigDecimal approvedAmount,
        String currencyCode,
        Instant incidentAt,
        Instant submittedAt,
        Instant closedAt,
        List<AssigneeResponse> assignees) {
}
