package com.claims.backend.dto.response;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Outstanding liability on a market's open claims, in the market's currency.
 *
 * <p>Each claim's estimate is {@code max(0, min(base, sum insured) - excess)}, where base is the
 * latest completed survey's assessed amount, else the claimed amount. A claim with neither is
 * counted in {@code notEstimated}, not as zero.
 *
 * @param total        sum of the estimates
 * @param bySubStatus  where the money is: sub-status code to count and amount
 * @param byBasis      ASSESSED, CLAIMED or NONE to count and amount
 * @param byClaimType  MOTOR or PROPERTY to count and amount
 * @param claims       each open claim's estimate, for the claims list
 */
public record ExposureResponse(String market, String currencyCode, BigDecimal total, long openClaims, long notEstimated,
                               Map<String, Bucket> bySubStatus, Map<String, Bucket> byBasis,
                               Map<String, Bucket> byClaimType, List<ClaimEstimate> claims) {

    public record Bucket(long count, BigDecimal amount) {
    }

    /** @param estimate null when the basis is NONE */
    public record ClaimEstimate(UUID claimId, String claimNumber, BigDecimal estimate, String basis) {
    }
}
