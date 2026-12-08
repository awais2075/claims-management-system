package com.claims.backend.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A user as admins see them. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record UserResponse(
        UUID id,
        String userType,
        String email,
        String fullName,
        String phone,
        String homeMarket,
        String employeeCode,
        String status,
        Instant lastLoginAt,
        List<Grant> grants) {

    public record Grant(String marketCode, String roleCode) {
    }
}
