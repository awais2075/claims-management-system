package com.claims.backend.dto.response;

import java.time.Instant;
import java.util.UUID;

public record NoteResponse(UUID id, String body, PersonRef author, Instant createdAt) {
}
