package com.claims.backend.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * The staff member's complete set of roles in the markets you manage. Grants in markets
 * you don't manage are left as they are.
 */
public record RoleGrantsRequest(@NotNull List<@Valid Grant> grants) {

    public record Grant(@NotBlank String marketCode, @NotBlank String roleCode) {
    }
}
