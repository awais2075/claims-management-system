package com.claims.backend.security;

import com.claims.backend.config.JwtProperties;
import com.claims.backend.config.SecurityConfig;
import com.claims.backend.model.User;
import java.time.Clock;
import java.util.List;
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

    /**
     * @param roles CLAIMANT for claimants; {MARKET}_{ROLE} such as SG_REVIEWER for staff
     */
    public Jwt issue(User user, List<String> roles) {
        var now = clock.instant();
        var claims = JwtClaimsSet.builder()
            .issuer(properties.issuer())
            .subject(user.getId().toString())
            .issuedAt(now)
            .expiresAt(now.plus(properties.accessTokenTtl()))
            .claim("email", user.getEmail())
            .claim("name", user.getFullName())
            .claim("user_type", user.getUserType().name())
            .claim(SecurityConfig.ROLES_CLAIM, roles)
            .build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims));
    }
}
