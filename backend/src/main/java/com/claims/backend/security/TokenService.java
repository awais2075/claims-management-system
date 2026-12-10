package com.claims.backend.security;

import com.claims.backend.config.JwtProperties;
import com.claims.backend.config.SecurityConfig;
import java.time.Clock;
import java.time.Instant;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

/** Issues signed access tokens (HS256) for people who have signed in (D26). */
@Component
public class TokenService {

    private final JwtEncoder encoder;
    private final JwtProperties properties;
    private final Clock clock;

    public TokenService(JwtEncoder encoder, JwtProperties properties, Clock clock) {
        this.encoder = encoder;
        this.properties = properties;
        this.clock = clock;
    }

    /** Claim: the user's token version when the token was issued. */
    public static final String VERSION_CLAIM = "ver";
    /** Claim: when the person signed in with their password, in epoch seconds; kept on refresh. */
    public static final String AUTH_TIME_CLAIM = "auth_time";

    /** A token for someone Spring Security has just signed in. */
    public Jwt issue(ClaimsUserDetails user) {
        return issue(user, clock.instant());
    }

    /** A token for someone who signed in with their password at {@code authTime}. */
    public Jwt issue(ClaimsUserDetails user, Instant authTime) {
        var now = clock.instant();
        var claims = JwtClaimsSet.builder()
            .issuer(properties.issuer())
            .subject(user.getId().toString())
            .issuedAt(now)
            .expiresAt(now.plus(properties.accessTokenTtl()))
            .claim("email", user.getEmail())
            .claim("name", user.getFullName())
            .claim("user_type", user.getUserType())
            .claim(SecurityConfig.ROLES_CLAIM, user.getRoles())
            .claim(VERSION_CLAIM, user.getTokenVersion())
            .claim(AUTH_TIME_CLAIM, authTime.getEpochSecond())
            .build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims));
    }
}
