package com.claims.backend.security;

import com.claims.backend.model.enums.UserType;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * The signed-in person for one request, with their roles and permissions in each market
 * (D2, D3), loaded from the database so changes apply straight away.
 */
public record Actor(UUID id, UserType type, Map<String, Set<String>> rolesByMarket,
                    Map<String, Set<String>> permissionsByMarket) {

    public boolean isClaimant() {
        return type == UserType.CLAIMANT;
    }

    public boolean isStaff() {
        return type == UserType.STAFF;
    }

    /** Whether they hold the permission in that market through any of their roles there. */
    public boolean can(String permission, String marketCode) {
        return permissionsByMarket.getOrDefault(marketCode, Set.of()).contains(permission);
    }

    /** The markets where they hold the permission. */
    public Set<String> marketsWith(String permission) {
        var markets = new TreeSet<String>();
        permissionsByMarket.forEach((market, permissions) -> {
            if (permissions.contains(permission)) {
                markets.add(market);
            }
        });
        return markets;
    }

    public Set<String> rolesIn(String marketCode) {
        return rolesByMarket.getOrDefault(marketCode, Set.of());
    }
}
