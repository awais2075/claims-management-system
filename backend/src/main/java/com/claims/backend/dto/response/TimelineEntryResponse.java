package com.claims.backend.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

/** One entry in the claimant's view of their claim's history. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TimelineEntryResponse(String type, Instant at, String title, String message) {
}
