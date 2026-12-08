package com.claims.backend.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.UUID;

/** One period of someone working on a claim (D8). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AssignmentResponse(
        UUID id,
        String role,
        PersonRef assignee,
        String assignmentType,
        Instant startedAt,
        PersonRef assignedBy,
        Instant endedAt,
        String endReason,
        PersonRef endedBy,
        String note) {
}
