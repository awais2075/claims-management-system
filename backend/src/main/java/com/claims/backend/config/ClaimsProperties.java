package com.claims.backend.config;

import java.util.Map;
import java.util.Optional;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Claim types and their loss causes, from {@code claims.types} in application.yml (D23).
 *
 * @param types claim type code (MOTOR, PROPERTY) to its settings
 */
@ConfigurationProperties(prefix = "claims")
public record ClaimsProperties(Map<String, ClaimType> types) {

    public ClaimsProperties {
        types = types == null ? Map.of() : Map.copyOf(types);
    }

    public Optional<ClaimType> type(String code) {
        return Optional.ofNullable(types.get(code));
    }

    /**
     * @param shortCode  used in claim numbers, e.g. MOT in SG-MOT-2026-000123
     * @param lossCauses loss cause code to display name
     */
    public record ClaimType(String shortCode, Map<String, String> lossCauses) {

        public ClaimType {
            lossCauses = lossCauses == null ? Map.of() : Map.copyOf(lossCauses);
        }
    }
}
