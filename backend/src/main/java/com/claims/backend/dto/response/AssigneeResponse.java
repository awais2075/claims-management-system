package com.claims.backend.dto.response;

import java.time.Instant;
import java.util.UUID;

/** Someone currently working on a claim. */
public record AssigneeResponse(String role, UUID userId, String fullName, Instant since) {
}
