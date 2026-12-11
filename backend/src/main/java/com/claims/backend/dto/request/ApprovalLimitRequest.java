package com.claims.backend.dto.request;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * A new approval limit, in the market's currency, and why it changed. "No limit" can't be
 * set here: it would give the role the same authority as the person setting it.
 */
public record ApprovalLimitRequest(
        @NotNull @Positive @Digits(integer = 16, fraction = 2) BigDecimal maxAmount,
        @NotBlank @Size(max = 2000) String reason) {
}
