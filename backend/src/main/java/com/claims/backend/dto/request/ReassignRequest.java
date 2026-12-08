package com.claims.backend.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** A supervisor hands the claim's REVIEWER, SURVEYOR or SUPERVISOR work to someone else. */
public record ReassignRequest(
        @NotBlank String role,
        @NotNull UUID assigneeId,
        @NotBlank @Size(max = 2000) String reason) {
}
