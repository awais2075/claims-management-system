package com.claims.backend.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record DocumentResponse(
        UUID id,
        String documentType,
        String fileName,
        String contentType,
        long sizeBytes,
        String checksumSha256,
        Instant uploadedAt,
        PersonRef uploadedBy) {
}
