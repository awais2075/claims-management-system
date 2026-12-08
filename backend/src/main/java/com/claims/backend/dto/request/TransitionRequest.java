package com.claims.backend.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Moves a claim to another sub-status, e.g. UNDER_REVIEW to PENDING_APPROVAL, or a
 * rejection such as NOT_COVERED (which needs a reason). Moves that need more information
 * have their own endpoints: document requests, approval, surveys and withdrawal.
 */
public record TransitionRequest(@NotBlank String toSubStatus, @Size(max = 2000) String reason) {
}
