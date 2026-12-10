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
 * @param allowDevSecret  whether the published development key may be used. Off by default, so
 *                        a deployment that forgets JWT_SECRET doesn't start; the Maven run goals
 *                        and the tests turn it on
 * @param maxSession      how long after signing in a token may still be refreshed; then the
 *                        person signs in again (F7, review 2026-12-11)
 */
@ConfigurationProperties(prefix = "claims.jwt")
public record JwtProperties(String issuer, String secret, Duration accessTokenTtl, boolean allowDevSecret,
                            Duration maxSession) {

    /** The key in application.yml. It's in the repository, so anyone can sign tokens with it. */
    public static final String DEV_SECRET = "local-dev-only-secret-change-me-0123456789";

    public JwtProperties {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalArgumentException("claims.jwt.secret must be at least 32 bytes for HS256");
        }
        if (DEV_SECRET.equals(secret) && !allowDevSecret) {
            throw new IllegalStateException("JWT_SECRET isn't set: the default key is published in the repository, so "
                + "anyone could sign tokens. Set JWT_SECRET (32+ bytes), or JWT_ALLOW_DEV_SECRET=true for local development.");
        }
        if (issuer == null || issuer.isBlank()) {
            issuer = "claims-backend";
        }
        if (accessTokenTtl == null) {
            accessTokenTtl = Duration.ofHours(1);
        }
        if (maxSession == null) {
            maxSession = Duration.ofHours(12);
        }
    }
}
