package com.claims.backend.dto.request;

import jakarta.validation.constraints.Size;

/**
 * @param role which of your assignments to release; optional when you hold only one on the claim
 */
public record ReleaseRequest(String role, @Size(max = 2000) String note) {
}
