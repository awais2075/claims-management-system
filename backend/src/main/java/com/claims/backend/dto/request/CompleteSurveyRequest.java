package com.claims.backend.dto.request;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * @param reportDocumentId optional: a document already uploaded to the claim, e.g. the SURVEY_REPORT
 */
public record CompleteSurveyRequest(
        @NotBlank @Size(max = 5000) String findings,
        @NotNull @PositiveOrZero @Digits(integer = 16, fraction = 2) BigDecimal assessedAmount,
        UUID reportDocumentId) {
}
