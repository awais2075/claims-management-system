package com.claims.backend.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** What the claimant needs to upload, e.g. "Please upload the police report." Sent to them by email. */
public record DocumentRequestRequest(@NotBlank @Size(max = 2000) String message) {
}
