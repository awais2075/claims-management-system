package com.claims.backend.security;

import com.claims.backend.model.enums.UserStatus;
import com.claims.backend.repository.RolePermissionRepository;
import com.claims.backend.repository.StaffMarketRoleRepository;
import com.claims.backend.repository.UserRepository;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Builds the {@link Actor} for the current request. */
@Service
public class AccessService {

    private final CurrentUser currentUser;
    private final UserRepository users;
    private final StaffMarketRoleRepository staffRoles;
    private final RolePermissionRepository rolePermissions;

    public AccessService(CurrentUser currentUser, UserRepository users, StaffMarketRoleRepository staffRoles,
                         RolePermissionRepository rolePermissions) {
        this.currentUser = currentUser;
        this.users = users;
        this.staffRoles = staffRoles;
        this.rolePermissions = rolePermissions;
    }

    /**
     * The signed-in person. A token stays valid for its whole life, so an account that has
     * been deactivated or locked since sign-in is refused here.
     */
    @Transactional(readOnly = true)
    public Actor current() {
        var user = users.findById(currentUser.requireId())
            .filter(u -> u.getStatus() == UserStatus.ACTIVE)
            .orElseThrow(() -> new AccessDeniedException("This account is no longer active"));

        var permissionsByRole = new HashMap<String, Set<String>>();
        rolePermissions.findAll().forEach(rp ->
            permissionsByRole.computeIfAbsent(rp.getRoleCode(), r -> new HashSet<>()).add(rp.getPermissionCode()));

        var roles = new HashMap<String, Set<String>>();
        var permissions = new HashMap<String, Set<String>>();
        for (var grant : staffRoles.findByUserId(user.getId())) {
            roles.computeIfAbsent(grant.getMarketCode(), m -> new HashSet<>()).add(grant.getRoleCode());
            permissions.computeIfAbsent(grant.getMarketCode(), m -> new HashSet<>())
                .addAll(permissionsByRole.getOrDefault(grant.getRoleCode(), Set.of()));
        }
        return new Actor(user.getId(), user.getUserType(), roles, permissions);
    }
}
