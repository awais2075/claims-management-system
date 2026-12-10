package com.claims.backend.dto.response;

import java.util.List;
import java.util.UUID;

/**
 * How each staff member in a market has worked over the last {@code days}, from the
 * {@code claims.events} read model (D27).
 *
 * @param eventsBehind claim events not yet published, so the figures may lag by that much
 */
public record TeamPerformanceResponse(String market, int days, long eventsBehind, List<Member> members) {

    /**
     * @param claimsTaken      claims picked up or given to them by a reassignment
     * @param handedOff        claims released or reassigned away from them
     * @param refusedOverLimit approvals they tried above their approval limit (a supervisor had to approve)
     * @param avgHoursToDecide from first taking a claim to approving or rejecting it; null if none decided
     */
    public record Member(UUID staffId, String fullName, long claimsTaken, long approved, long rejected,
                         long handedOff, long refusedOverLimit, Double avgHoursToDecide) {
    }
}
