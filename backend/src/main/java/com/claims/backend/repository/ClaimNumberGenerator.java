package com.claims.backend.repository;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Issues the next claim number per market, claim type and year from
 * {@code claim_number_sequences}.
 *
 * <p>One atomic upsert: concurrent submissions wait on the row lock, so numbers are
 * never duplicated. It runs inside the caller's transaction, so a failed submission
 * rolls the counter back and leaves no gap.
 */
@Component
public class ClaimNumberGenerator {

    private static final String NEXT_VALUE = """
        INSERT INTO claim_number_sequences (market_code, claim_type, year, last_value, created_by, updated_by)
        VALUES (?, ?, ?, 1, ?, ?)
        ON CONFLICT (market_code, claim_type, year)
        DO UPDATE SET last_value = claim_number_sequences.last_value + 1,
                      updated_at = now(),
                      updated_by = EXCLUDED.updated_by
        RETURNING last_value
        """;

    private final JdbcTemplate jdbc;

    public ClaimNumberGenerator(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** e.g. SG-MOT-2026-000123 */
    public String next(String marketCode, String claimType, String shortCode, int year, UUID userId) {
        var value = jdbc.queryForObject(NEXT_VALUE, Integer.class,
            marketCode, claimType, (short) year, userId, userId);
        return "%s-%s-%d-%06d".formatted(marketCode, shortCode, year, value);
    }
}
