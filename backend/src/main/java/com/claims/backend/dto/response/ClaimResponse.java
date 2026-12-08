package com.claims.backend.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * A claim as the claimant sees it. Only the claimant-facing status is shown, never the
 * internal sub-status (D5).
 */
public record ClaimResponse(
        UUID id,
        String claimNumber,
        String status,
        String claimType,
        String marketCode,
        UUID policyId,
        String policyNumber,
        String lossCause,
        Instant incidentAt,
        String incidentLocation,
        BigDecimal claimedAmount,
        String currencyCode,
        Instant submittedAt) {
}
