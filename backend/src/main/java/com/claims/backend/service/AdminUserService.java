package com.claims.backend.service;

import com.claims.backend.dto.request.RoleGrantsRequest;
import com.claims.backend.dto.request.UserStatusRequest;
import com.claims.backend.dto.response.PageResponse;
import com.claims.backend.dto.response.UserResponse;
import com.claims.backend.error.BusinessRuleException;
import com.claims.backend.error.NotFoundException;
import com.claims.backend.model.Claim;
import com.claims.backend.model.StaffMarketRole;
import com.claims.backend.model.User;
import com.claims.backend.model.enums.AssignmentEndReason;
import com.claims.backend.model.enums.ClaimEventType;
import com.claims.backend.model.enums.UserStatus;
import com.claims.backend.model.enums.UserType;
import com.claims.backend.repository.ClaimAssignmentRepository;
import com.claims.backend.repository.ClaimRepository;
import com.claims.backend.repository.MarketRepository;
import com.claims.backend.repository.RoleRepository;
import com.claims.backend.repository.StaffMarketRoleRepository;
import com.claims.backend.repository.UserRepository;
import com.claims.backend.security.AccessService;
import com.claims.backend.security.Actor;
import com.claims.backend.security.Permissions;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * User management for admins (USER_MANAGE, D3), limited to the markets they manage.
 * Accounts are pre-seeded (D19), so this covers status and staff roles, not sign-up.
 */
@Service
public class AdminUserService {

    private static final Logger log = LoggerFactory.getLogger(AdminUserService.class);

    private final AccessService access;
    private final UserRepository users;
    private final StaffMarketRoleRepository staffRoles;
    private final RoleRepository roles;
    private final MarketRepository markets;
    private final ClaimAssignmentRepository assignments;
    private final ClaimRepository claims;
    private final ClaimLifecycle lifecycle;
    private final Clock clock;

    public AdminUserService(AccessService access, UserRepository users, StaffMarketRoleRepository staffRoles,
                            RoleRepository roles, MarketRepository markets, ClaimAssignmentRepository assignments,
                            ClaimRepository claims, ClaimLifecycle lifecycle, Clock clock) {
        this.access = access;
        this.users = users;
        this.staffRoles = staffRoles;
        this.roles = roles;
        this.markets = markets;
        this.assignments = assignments;
        this.claims = claims;
        this.lifecycle = lifecycle;
        this.clock = clock;
    }

    /** Users whose home market you manage, filtered by type, status and a name or email search. */
    @Transactional(readOnly = true)
    public PageResponse<UserResponse> list(String type, String status, String market, String q, int page, int size) {
        var managed = managedMarkets(access.current());
        var specs = new ArrayList<Specification<User>>();
        specs.add((root, query, cb) -> root.get("homeMarket").in(managed));
        specs.add((root, query, cb) -> cb.notEqual(root.get("userType"), UserType.SYSTEM));
        if (type != null && !type.isBlank()) {
            specs.add((root, query, cb) -> cb.equal(root.get("userType"), parse(UserType.class, type)));
        }
        if (status != null && !status.isBlank()) {
            specs.add((root, query, cb) -> cb.equal(root.get("status"), parse(UserStatus.class, status)));
        }
        if (market != null && !market.isBlank()) {
            specs.add((root, query, cb) -> cb.equal(root.get("homeMarket"), market.trim().toUpperCase()));
        }
        if (q != null && !q.isBlank()) {
            var like = "%" + q.trim().toLowerCase() + "%";
            specs.add((root, query, cb) -> cb.or(cb.like(cb.lower(root.get("fullName")), like),
                cb.like(cb.lower(root.get("email")), like)));
        }
        var result = users.findAll(Specification.allOf(specs),
            PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 100), Sort.by("fullName")));
        return PageResponse.of(result, result.getContent().stream().map(this::toResponse).toList());
    }

    @Transactional(readOnly = true)
    public UserResponse get(UUID userId) {
        return toResponse(managedUser(access.current(), userId));
    }

    /**
     * Activate, deactivate or lock an account. A deactivated or locked staff member's claims
     * go back to the queue, and their token stops working at once.
     */
    @Transactional
    public UserResponse setStatus(UUID userId, UserStatusRequest request) {
        var actor = access.current();
        var user = managedUser(actor, userId);
        if (user.getId().equals(actor.id())) {
            throw new BusinessRuleException("CANNOT_CHANGE_SELF", "You can't change your own account's status.");
        }
        user.setStatus(request.status());
        if (request.status() != UserStatus.ACTIVE) {
            for (var assignment : assignments.findByAssigneeIdAndEndedAtIsNull(user.getId())) {
                assignment.setEndedAt(clock.instant());
                assignment.setEndReason(AssignmentEndReason.USER_DEACTIVATED);
                lifecycle.record(assignment.getClaimId(), ClaimEventType.RELEASED, e -> {
                    e.setFromAssigneeId(user.getId());
                    e.setReason("Account " + request.status().name().toLowerCase() + ": " + request.reason().trim());
                    e.setDetails(lifecycle.toJson(Map.of("role", assignment.getAssignmentRole())));
                });
            }
        }
        log.info("User {} set to {} by {}", user.getId(), request.status(), actor.id());
        return toResponse(user);
    }

    /**
     * Replaces the staff member's roles in the markets you manage. Claims they were working on
     * in a role they lose go back to the queue.
     */
    @Transactional
    public UserResponse setRoles(UUID userId, RoleGrantsRequest request) {
        var actor = access.current();
        var user = managedUser(actor, userId);
        // Granting yourself a role (e.g. SUPERVISOR, with no approval limit) would mix managing
        // users with approving money; another admin must do it. Same rule as setStatus.
        if (user.getId().equals(actor.id())) {
            throw new BusinessRuleException("CANNOT_CHANGE_SELF", "You can't change your own roles.");
        }
        if (user.getUserType() != UserType.STAFF) {
            throw new BusinessRuleException("NOT_STAFF", "Only staff members hold roles.");
        }
        var managed = managedMarkets(actor);
        var wanted = new HashSet<String>();
        for (var grant : request.grants()) {
            var market = grant.marketCode().trim().toUpperCase();
            var role = grant.roleCode().trim().toUpperCase();
            if (!managed.contains(market)) {
                throw new AccessDeniedException("You don't manage users in " + market);
            }
            if (!markets.existsById(market) || !roles.existsById(role)) {
                throw new BusinessRuleException("UNKNOWN_GRANT", "Unknown market or role: %s %s.".formatted(market, role));
            }
            wanted.add(market + "_" + role);
        }

        var removed = new ArrayList<StaffMarketRole>();
        var existing = new HashSet<String>();
        for (var grant : staffRoles.findByUserId(user.getId())) {
            var key = grant.getMarketCode() + "_" + grant.getRoleCode();
            existing.add(key);
            if (managed.contains(grant.getMarketCode()) && !wanted.contains(key)) {
                removed.add(grant);
            }
        }
        staffRoles.deleteAll(removed);
        for (var key : wanted) {
            if (!existing.contains(key)) {
                var grant = new StaffMarketRole();
                grant.setUserId(user.getId());
                grant.setMarketCode(key.substring(0, 2));
                grant.setRoleCode(key.substring(3));
                staffRoles.save(grant);
            }
        }
        releaseLostRoles(user, removed);
        log.info("Roles of user {} set to {} by {}", user.getId(), wanted, actor.id());
        return toResponse(user);
    }

    private void releaseLostRoles(User user, List<StaffMarketRole> removed) {
        if (removed.isEmpty()) {
            return;
        }
        var lost = new HashSet<String>();
        removed.forEach(r -> lost.add(r.getMarketCode() + "_" + r.getRoleCode()));
        var claimMarkets = new java.util.HashMap<UUID, String>();
        for (var assignment : assignments.findByAssigneeIdAndEndedAtIsNull(user.getId())) {
            var market = claimMarkets.computeIfAbsent(assignment.getClaimId(),
                id -> claims.findById(id).map(Claim::getMarketCode).orElse(""));
            if (lost.contains(market + "_" + assignment.getAssignmentRole())) {
                assignment.setEndedAt(clock.instant());
                assignment.setEndReason(AssignmentEndReason.RELEASED);
                lifecycle.record(assignment.getClaimId(), ClaimEventType.RELEASED, e -> {
                    e.setFromAssigneeId(user.getId());
                    e.setReason("Role removed by an admin");
                    e.setDetails(lifecycle.toJson(Map.of("role", assignment.getAssignmentRole())));
                });
            }
        }
    }

    private Set<String> managedMarkets(Actor actor) {
        var managed = actor.marketsWith(Permissions.USER_MANAGE);
        if (managed.isEmpty()) {
            throw new AccessDeniedException("Admins only");
        }
        return managed;
    }

    /** A user whose home market you manage; anyone else looks missing. */
    private User managedUser(Actor actor, UUID userId) {
        var managed = managedMarkets(actor);
        return users.findById(userId)
            .filter(u -> u.getUserType() != UserType.SYSTEM && managed.contains(u.getHomeMarket()))
            .orElseThrow(() -> new NotFoundException("User not found: " + userId));
    }

    private UserResponse toResponse(User u) {
        var grants = staffRoles.findByUserId(u.getId()).stream()
            .map(g -> new UserResponse.Grant(g.getMarketCode(), g.getRoleCode()))
            .sorted(Comparator.comparing(UserResponse.Grant::marketCode).thenComparing(UserResponse.Grant::roleCode))
            .toList();
        return new UserResponse(u.getId(), u.getUserType().name(), u.getEmail(), u.getFullName(), u.getPhone(),
            u.getHomeMarket(), u.getEmployeeCode(), u.getStatus().name(), u.getLastLoginAt(),
            u.getUserType() == UserType.STAFF ? grants : null);
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String value) {
        try {
            return Enum.valueOf(type, value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BusinessRuleException("INVALID_FILTER", "Unknown %s: %s".formatted(type.getSimpleName(), value));
        }
    }
}
