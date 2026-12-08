package com.claims.backend.dto.response;

import java.util.UUID;

/** Who did something, as shown to staff. */
public record PersonRef(UUID id, String fullName) {
}
