package com.claims.backend.dto.request;

/**
 * @param role the role to work the claim as (REVIEWER, SURVEYOR or SUPERVISOR). Optional:
 *             defaults to the role the claim needs next, if you hold it in the claim's market
 */
public record PickUpRequest(String role) {
}
