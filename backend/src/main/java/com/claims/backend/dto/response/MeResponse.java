package com.claims.backend.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Who a token belongs to and until when it's valid. */
public record MeResponse(UUID id, String email, String fullName, String userType, String homeMarket,
                         List<String> roles, Instant tokenExpiresAt) {
}
