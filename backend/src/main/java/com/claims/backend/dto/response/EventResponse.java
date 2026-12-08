package com.claims.backend.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** One entry in a claim's full trail, for staff (D7). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record EventResponse(
        UUID id,
        String type,
        Instant at,
        PersonRef actor,
        String actorType,
        String fromSubStatus,
        String toSubStatus,
        PersonRef fromAssignee,
        PersonRef toAssignee,
        String reason,
        Map<String, Object> details,
        boolean visibleToClaimant) {
}
