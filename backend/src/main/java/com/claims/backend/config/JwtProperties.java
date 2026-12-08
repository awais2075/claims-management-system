package com.claims.backend.config;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings for the access tokens the backend issues and checks (D26), from {@code claims.jwt}.
 *
 * @param issuer          written into each token and required when checking one
 * @param secret          HMAC-SHA256 signing key; at least 32 bytes. Set JWT_SECRET outside local development
 * @param accessTokenTtl  how long a token stays valid
 */
@ConfigurationProperties(prefix = "claims.jwt")
public record JwtProperties(String issuer, String secret, Duration accessTokenTtl) {

    public JwtProperties {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalArgumentException("claims.jwt.secret must be at least 32 bytes for HS256");
        }
        if (issuer == null || issuer.isBlank()) {
            issuer = "claims-backend";
        }
        if (accessTokenTtl == null) {
            accessTokenTtl = Duration.ofHours(1);
        }
    }
}
