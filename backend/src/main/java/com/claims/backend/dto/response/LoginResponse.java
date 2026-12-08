package com.claims.backend.dto.response;

import java.time.Instant;

/** Send {@code accessToken} as {@code Authorization: Bearer <accessToken>} on every API call. */
public record LoginResponse(String accessToken, String tokenType, long expiresIn, Instant expiresAt, MeResponse user) {
}
