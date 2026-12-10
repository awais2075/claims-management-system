package com.claims.backend.service;

import com.claims.backend.dto.response.ExposureResponse;
import com.claims.backend.dto.response.ExposureResponse.Bucket;
import com.claims.backend.dto.response.ExposureResponse.ClaimEstimate;
import com.claims.backend.error.BusinessRuleException;
import com.claims.backend.error.NotFoundException;
import com.claims.backend.security.AccessService;
import com.claims.backend.security.Permissions;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Outstanding liability on open claims, for a market's supervisor. Computed live from the
 * claim tables (amounts aren't on the event stream).
 */
@Service
@Transactional(readOnly = true)
public class ExposureService {

    public static final String ASSESSED = "ASSESSED";
    public static final String CLAIMED = "CLAIMED";
    public static final String NONE = "NONE";

    private static final Logger log = LoggerFactory.getLogger(ExposureService.class);

    private final AccessService access;
    private final JdbcTemplate jdbc;

    public ExposureService(AccessService access, JdbcTemplate jdbc) {
        this.access = access;
        this.jdbc = jdbc;
    }

    public ExposureResponse forMarket(String market) {
        if (market == null || market.isBlank()) {
            throw new BusinessRuleException("FILTER_REQUIRED", "Give a market.");
        }
        var marketCode = market.trim().toUpperCase();
        if (!access.current().can(Permissions.CLAIM_REASSIGN, marketCode)) {
            throw new AccessDeniedException("You can't see liability exposure in " + marketCode);
        }
        var currency = jdbc.queryForList("SELECT currency_code FROM markets WHERE code = ?", String.class, marketCode)
            .stream().findFirst().orElseThrow(() -> new NotFoundException("No market " + marketCode)).trim();

        var rows = jdbc.query("""
            WITH latest_survey AS (
                SELECT DISTINCT ON (claim_id) claim_id, assessed_amount
                FROM claim_surveys
                WHERE completed_at IS NOT NULL AND assessed_amount IS NOT NULL
                ORDER BY claim_id, completed_at DESC
            )
            SELECT c.id, c.claim_number, c.claim_type, c.sub_status_code, c.currency_code,
                   c.claimed_amount, s.assessed_amount, p.sum_insured, p.deductible
            FROM claims c
            JOIN policies p ON p.id = c.policy_id
            LEFT JOIN latest_survey s ON s.claim_id = c.id
            WHERE c.market_code = ? AND c.closed_at IS NULL
            ORDER BY c.created_at""",
            (rs, i) -> new Row(rs.getObject("id", UUID.class), rs.getString("claim_number"), rs.getString("claim_type"),
                rs.getString("sub_status_code"), rs.getString("currency_code").trim(), rs.getBigDecimal("claimed_amount"),
                rs.getBigDecimal("assessed_amount"), rs.getBigDecimal("sum_insured"), rs.getBigDecimal("deductible")),
            marketCode);

        var total = BigDecimal.ZERO;
        long notEstimated = 0;
        var bySubStatus = new LinkedHashMap<String, Bucket>();
        var byBasis = new LinkedHashMap<String, Bucket>();
        var byClaimType = new LinkedHashMap<String, Bucket>();
        var claims = new ArrayList<ClaimEstimate>();
        for (var row : rows) {
            var claim = estimate(row);
            if (claim.estimate() != null && !row.currency().equals(currency)) {
                // Can't happen while claims copy the market's currency; never add two currencies together.
                log.warn("Claim {} is in {}, not the market's {}; left out of the exposure total",
                    row.claimNumber(), row.currency(), currency);
                claim = new ClaimEstimate(row.id(), row.claimNumber(), null, NONE);
            }
            claims.add(claim);
            var amount = claim.estimate() == null ? BigDecimal.ZERO : claim.estimate();
            if (claim.estimate() == null) {
                notEstimated++;
            }
            total = total.add(amount);
            add(bySubStatus, row.subStatus(), amount);
            add(byBasis, claim.basis(), amount);
            add(byClaimType, row.claimType(), amount);
        }
        return new ExposureResponse(marketCode, currency, total, rows.size(), notEstimated,
            bySubStatus, byBasis, byClaimType, claims);
    }

    /** max(0, min(base, sum insured) - excess); base is the assessed amount, else the claimed amount. */
    static ClaimEstimate estimate(Row row) {
        String basis;
        BigDecimal base;
        if (row.assessed() != null) {
            basis = ASSESSED;
            base = row.assessed();
        } else if (row.claimed() != null) {
            basis = CLAIMED;
            base = row.claimed();
        } else {
            return new ClaimEstimate(row.id(), row.claimNumber(), null, NONE);
        }
        var payable = base.min(row.sumInsured()).subtract(row.deductible()).max(BigDecimal.ZERO);
        return new ClaimEstimate(row.id(), row.claimNumber(), payable, basis);
    }

    private static void add(Map<String, Bucket> buckets, String key, BigDecimal amount) {
        buckets.merge(key, new Bucket(1, amount), (a, b) -> new Bucket(a.count() + b.count(), a.amount().add(b.amount())));
    }

    record Row(UUID id, String claimNumber, String claimType, String subStatus, String currency, BigDecimal claimed,
               BigDecimal assessed, BigDecimal sumInsured, BigDecimal deductible) {
    }
}
