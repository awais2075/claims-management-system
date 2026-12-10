package com.claims.backend.service;

import com.claims.backend.dto.response.TeamPerformanceResponse;
import com.claims.backend.dto.response.TeamPerformanceResponse.Member;
import com.claims.backend.error.BusinessRuleException;
import com.claims.backend.model.User;
import com.claims.backend.repository.UserRepository;
import com.claims.backend.security.AccessService;
import com.claims.backend.security.Permissions;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.Comparator;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Team performance for a supervisor, read from {@code team_activity}, the read model the
 * {@code claims.events} consumer builds (D27).
 */
@Service
@Transactional(readOnly = true)
public class TeamPerformanceService {

    static final int DEFAULT_DAYS = 30;
    static final int MAX_DAYS = 365;

    private final AccessService access;
    private final UserRepository users;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public TeamPerformanceService(AccessService access, UserRepository users, JdbcTemplate jdbc, Clock clock) {
        this.access = access;
        this.users = users;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public TeamPerformanceResponse forMarket(String market, Integer days) {
        if (market == null || market.isBlank()) {
            throw new BusinessRuleException("FILTER_REQUIRED", "Give a market.");
        }
        var marketCode = market.trim().toUpperCase();
        if (!access.current().can(Permissions.CLAIM_REASSIGN, marketCode)) {
            throw new AccessDeniedException("You can't see team performance in " + marketCode);
        }
        var window = days == null ? DEFAULT_DAYS : days;
        if (window < 1 || window > MAX_DAYS) {
            throw new BusinessRuleException("INVALID_DAYS", "days must be between 1 and " + MAX_DAYS + ".");
        }
        var since = Timestamp.from(clock.instant().minus(Duration.ofDays(window)));

        // Decision time: from the person's first STARTED on that claim (even before the window) to their decision.
        var rows = jdbc.query("""
            WITH starts AS (
                SELECT staff_id, claim_id, min(occurred_at) AS started_at
                FROM team_activity
                WHERE market_code = ? AND activity = 'STARTED'
                GROUP BY staff_id, claim_id
            )
            SELECT f.staff_id,
                   count(DISTINCT f.claim_id) FILTER (WHERE f.activity = 'STARTED') AS taken,
                   count(*) FILTER (WHERE f.activity = 'APPROVED')                  AS approved,
                   count(*) FILTER (WHERE f.activity = 'REJECTED')                  AS rejected,
                   count(*) FILTER (WHERE f.activity = 'HANDED_OFF')                AS handed_off,
                   count(*) FILTER (WHERE f.activity = 'REFUSED_OVER_LIMIT')        AS refused,
                   (avg(extract(epoch FROM f.occurred_at - s.started_at))
                       FILTER (WHERE f.activity IN ('APPROVED', 'REJECTED')))::float8 AS avg_seconds
            FROM team_activity f
            LEFT JOIN starts s
                   ON s.staff_id = f.staff_id AND s.claim_id = f.claim_id AND f.activity IN ('APPROVED', 'REJECTED')
            WHERE f.market_code = ? AND f.occurred_at >= ?
            GROUP BY f.staff_id""",
            (rs, i) -> new Row(rs.getObject("staff_id", UUID.class), rs.getLong("taken"), rs.getLong("approved"),
                rs.getLong("rejected"), rs.getLong("handed_off"), rs.getLong("refused"), (Double) rs.getObject("avg_seconds", Double.class)),
            marketCode, marketCode, since);

        var names = users.findAllById(rows.stream().map(Row::staffId).toList()).stream()
            .collect(Collectors.toMap(User::getId, Function.identity()));
        var members = rows.stream()
            .map(r -> new Member(r.staffId(), names.containsKey(r.staffId()) ? names.get(r.staffId()).getFullName() : null,
                r.taken(), r.approved(), r.rejected(), r.handedOff(), r.refusedOverLimit(),
                r.avgSeconds() == null ? null : Math.round(r.avgSeconds() / 360.0) / 10.0))
            .sorted(Comparator.comparingLong((Member m) -> m.approved() + m.rejected()).reversed()
                .thenComparing(Member::fullName, Comparator.nullsLast(Comparator.naturalOrder())))
            .toList();

        var behind = jdbc.queryForObject("""
            SELECT count(*) FROM claim_event_outbox o JOIN claims c ON c.id = o.claim_id
            WHERE o.published_at IS NULL AND c.market_code = ?""", Long.class, marketCode);
        return new TeamPerformanceResponse(marketCode, window, behind == null ? 0 : behind, members);
    }

    private record Row(UUID staffId, long taken, long approved, long rejected, long handedOff, long refusedOverLimit,
                       Double avgSeconds) {
    }
}
