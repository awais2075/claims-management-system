package com.claims.backend.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Approval limits in the markets where you work (D28, D29).
 *
 * @param limits  each approving role's limit per market; maxAmount null means no limit
 * @param mine    your own limit in each market where you can approve; maxAmount null means no limit
 * @param changes the latest changes in those markets, newest first
 */
public record ApprovalLimitsResponse(List<Limit> limits, List<MyLimit> mine, List<Change> changes) {

    /**
     * @param editable whether you may change this limit (APPROVAL_LIMIT_MANAGE in the market,
     *                 and the role ranks below yours)
     */
    public record Limit(String roleCode, String roleName, String marketCode, String currencyCode,
                        BigDecimal maxAmount, boolean editable, Instant updatedAt, PersonRef updatedBy) {
    }

    public record MyLimit(String marketCode, String currencyCode, BigDecimal maxAmount) {
    }

    public record Change(String roleCode, String marketCode, String currencyCode, BigDecimal oldMaxAmount,
                         BigDecimal newMaxAmount, String reason, Instant changedAt, PersonRef changedBy) {
    }
}
