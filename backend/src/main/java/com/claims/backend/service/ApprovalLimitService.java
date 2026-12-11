package com.claims.backend.service;

import com.claims.backend.dto.request.ApprovalLimitRequest;
import com.claims.backend.dto.response.ApprovalLimitsResponse;
import com.claims.backend.error.BusinessRuleException;
import com.claims.backend.model.ApprovalLimit;
import com.claims.backend.model.ApprovalLimitChange;
import com.claims.backend.model.ApprovalLimitId;
import com.claims.backend.model.Market;
import com.claims.backend.model.Role;
import com.claims.backend.model.RolePermissionId;
import com.claims.backend.model.User;
import com.claims.backend.repository.ApprovalLimitChangeRepository;
import com.claims.backend.repository.ApprovalLimitRepository;
import com.claims.backend.repository.MarketRepository;
import com.claims.backend.repository.RolePermissionRepository;
import com.claims.backend.repository.RoleRepository;
import com.claims.backend.repository.UserRepository;
import com.claims.backend.security.AccessService;
import com.claims.backend.security.Actor;
import com.claims.backend.security.Permissions;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Approval limits per role and market, in the market's currency (D28), and who may change
 * them (D29). Staff see the limits in their own markets. Someone with APPROVAL_LIMIT_MANAGE
 * in a market (supervisors) sets the limits of roles ranked below their own there: today,
 * reviewers. Nobody sets the limit of their own rank, so the top level stays a migration.
 */
@Service
public class ApprovalLimitService {

    private static final Logger log = LoggerFactory.getLogger(ApprovalLimitService.class);

    private final AccessService access;
    private final ApprovalLimitRepository limits;
    private final ApprovalLimitChangeRepository changes;
    private final RoleRepository roles;
    private final RolePermissionRepository rolePermissions;
    private final MarketRepository markets;
    private final UserRepository users;

    public ApprovalLimitService(AccessService access, ApprovalLimitRepository limits,
                                ApprovalLimitChangeRepository changes, RoleRepository roles,
                                RolePermissionRepository rolePermissions, MarketRepository markets,
                                UserRepository users) {
        this.access = access;
        this.limits = limits;
        this.changes = changes;
        this.roles = roles;
        this.rolePermissions = rolePermissions;
        this.markets = markets;
        this.users = users;
    }

    /** The limits, your own limit and the latest changes, in the markets where you hold a role. */
    @Transactional(readOnly = true)
    public ApprovalLimitsResponse list() {
        var actor = access.current();
        var mine = new TreeSet<>(actor.rolesByMarket().keySet());
        if (!actor.isStaff() || mine.isEmpty()) {
            throw new AccessDeniedException("Staff only");
        }
        var roleByCode = roles.findAll().stream().collect(Collectors.toMap(Role::getCode, Function.identity()));
        var rows = limits.findByMarketCodeIn(mine);
        var history = changes.findTop50ByMarketCodeInOrderByCreatedAtDesc(mine);

        var peopleIds = new HashSet<UUID>();
        rows.forEach(l -> peopleIds.add(l.getUpdatedBy()));
        history.forEach(c -> peopleIds.add(c.getCreatedBy()));
        var people = users.findAllById(peopleIds).stream().collect(Collectors.toMap(User::getId, Function.identity()));

        var limitList = rows.stream()
            .sorted(Comparator.comparing(ApprovalLimit::getMarketCode)
                .thenComparing(l -> rank(roleByCode.get(l.getRoleCode()))))
            .map(l -> new ApprovalLimitsResponse.Limit(l.getRoleCode(), name(roleByCode.get(l.getRoleCode()), l.getRoleCode()),
                l.getMarketCode(), l.getCurrencyCode(), l.getMaxAmount(),
                mayChange(actor, roleByCode.get(l.getRoleCode()), l.getMarketCode(), roleByCode),
                l.getUpdatedAt(), ClaimViews.ref(l.getUpdatedBy(), people)))
            .toList();

        var currencies = markets.findAllById(mine).stream()
            .collect(Collectors.toMap(Market::getCode, Market::getCurrencyCode));
        var myLimits = mine.stream()
            .filter(m -> actor.can(Permissions.CLAIM_APPROVE, m) && currencies.containsKey(m))
            .map(m -> new ApprovalLimitsResponse.MyLimit(m, currencies.get(m),
                limitIn(actor, m, currencies.get(m)).orElse(null)))
            .toList();

        var changeList = history.stream()
            .map(c -> new ApprovalLimitsResponse.Change(c.getRoleCode(), c.getMarketCode(), c.getCurrencyCode(),
                c.getOldMaxAmount(), c.getNewMaxAmount(), c.getReason(), c.getCreatedAt(),
                ClaimViews.ref(c.getCreatedBy(), people)))
            .toList();
        return new ApprovalLimitsResponse(limitList, myLimits, changeList);
    }

    /**
     * Sets a role's limit in a market, in the market's currency, and records the change.
     * Only for roles ranked below yours there, and never above your own limit.
     */
    @Transactional
    public ApprovalLimitsResponse.Limit set(String marketCode, String roleCode, ApprovalLimitRequest request) {
        var actor = access.current();
        var market = marketCode.trim().toUpperCase();
        var role = roleCode.trim().toUpperCase();
        if (!actor.can(Permissions.APPROVAL_LIMIT_MANAGE, market)) {
            throw new AccessDeniedException("You can't set approval limits in " + market);
        }
        var roleByCode = roles.findAll().stream().collect(Collectors.toMap(Role::getCode, Function.identity()));
        var target = roleByCode.get(role);
        if (target == null) {
            throw new BusinessRuleException("UNKNOWN_ROLE", "Unknown role: %s.".formatted(role));
        }
        if (target.getAuthorityRank() == null
                || !rolePermissions.existsById(new RolePermissionId(role, Permissions.CLAIM_APPROVE))) {
            throw new BusinessRuleException("ROLE_DOES_NOT_APPROVE", "The %s role doesn't approve claims, so it has no limit."
                .formatted(target.getName().toLowerCase()));
        }
        if (!mayChange(actor, target, market, roleByCode)) {
            throw new AccessDeniedException("You can only set limits for roles ranked below yours");
        }
        var currency = markets.findById(market).map(Market::getCurrencyCode).orElseThrow();
        var amount = request.maxAmount();
        var own = limitIn(actor, market, currency);
        if (own.isPresent() && amount.compareTo(own.get()) > 0) {
            throw new BusinessRuleException("ABOVE_YOUR_LIMIT", "%s %s is above your own approval limit of %s %s."
                .formatted(amount, currency, own.get(), currency));
        }

        var limit = limits.findForUpdate(role, market).orElseGet(() -> {
            var created = new ApprovalLimit();
            created.setRoleCode(role);
            created.setMarketCode(market);
            created.setCurrencyCode(currency);
            return created;
        });
        var old = limit.getMaxAmount();
        if (old != null && old.compareTo(amount) == 0) {
            throw new BusinessRuleException("NO_CHANGE", "The %s limit in %s is already %s %s."
                .formatted(target.getName().toLowerCase(), market, amount, currency));
        }
        limit.setMaxAmount(amount);
        limits.saveAndFlush(limit);

        var change = new ApprovalLimitChange();
        change.setRoleCode(role);
        change.setMarketCode(market);
        change.setCurrencyCode(currency);
        change.setOldMaxAmount(old);
        change.setNewMaxAmount(amount);
        change.setReason(request.reason().trim());
        changes.save(change);
        log.info("Approval limit for {} in {} changed from {} to {} {} by {}", role, market,
            old == null ? "none" : old, amount, currency, actor.id());

        var people = users.findAllById(Set.of(actor.id())).stream()
            .collect(Collectors.toMap(User::getId, Function.identity()));
        return new ApprovalLimitsResponse.Limit(role, target.getName(), market, currency, amount, true,
            limit.getUpdatedAt(), ClaimViews.ref(actor.id(), people));
    }

    /**
     * The highest limit among the person's approving roles in a market, in the given currency
     * (D28); empty means no limit. A role with CLAIM_APPROVE but no limit row for the market,
     * or a limit in another currency, approves nothing.
     */
    @Transactional(readOnly = true)
    public Optional<BigDecimal> limitIn(Actor actor, String market, String currency) {
        BigDecimal highest = BigDecimal.ZERO;
        for (var role : actor.rolesIn(market)) {
            if (!rolePermissions.existsById(new RolePermissionId(role, Permissions.CLAIM_APPROVE))) {
                continue;
            }
            var limit = limits.findById(new ApprovalLimitId(role, market))
                .filter(l -> {
                    var sameCurrency = l.getCurrencyCode().equals(currency);
                    if (!sameCurrency) {
                        log.warn("Approval limit for {} in {} is in {}, not {}; not applied",
                            role, market, l.getCurrencyCode(), currency);
                    }
                    return sameCurrency;
                });
            if (limit.isPresent() && limit.get().getMaxAmount() == null) {
                return Optional.empty();
            }
            var max = limit.map(ApprovalLimit::getMaxAmount).orElse(BigDecimal.ZERO);
            if (max.compareTo(highest) > 0) {
                highest = max;
            }
        }
        return Optional.of(highest);
    }

    /** APPROVAL_LIMIT_MANAGE in the market, and the role ranks below the highest role you hold there. */
    private static boolean mayChange(Actor actor, Role target, String market, Map<String, Role> roleByCode) {
        if (target == null || target.getAuthorityRank() == null || !actor.can(Permissions.APPROVAL_LIMIT_MANAGE, market)) {
            return false;
        }
        var myRank = actor.rolesIn(market).stream()
            .map(roleByCode::get)
            .mapToInt(ApprovalLimitService::rank)
            .max().orElse(0);
        return target.getAuthorityRank() < myRank;
    }

    private static int rank(Role role) {
        return role == null || role.getAuthorityRank() == null ? 0 : role.getAuthorityRank();
    }

    private static String name(Role role, String code) {
        return role == null ? code : role.getName();
    }
}
