package com.claims.backend.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record SurveyResponse(
        UUID id,
        PersonRef surveyor,
        Instant scheduledAt,
        String location,
        Instant completedAt,
        String findings,
        BigDecimal assessedAmount,
        UUID reportDocumentId) {
}
