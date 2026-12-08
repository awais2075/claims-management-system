package com.claims.backend.dto.request;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** The amount to settle the claim for, in the claim's currency; must be within your approval limit. */
public record ApprovalRequest(
        @NotNull @Positive @Digits(integer = 16, fraction = 2) BigDecimal approvedAmount,
        @Size(max = 2000) String note) {
}
