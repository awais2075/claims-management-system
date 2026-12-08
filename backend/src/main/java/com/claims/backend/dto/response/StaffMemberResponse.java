package com.claims.backend.dto.response;

import java.util.UUID;

/** Someone who can be given a claim, with how many claims they're working on now. */
public record StaffMemberResponse(UUID id, String fullName, String email, String employeeCode, long activeClaims) {
}
