package com.claims.backend.security;

import com.claims.backend.model.User;
import com.claims.backend.model.enums.UserType;
import com.claims.backend.repository.StaffMarketRoleRepository;
import com.claims.backend.repository.UserRepository;
import java.util.List;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsPasswordService;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Loads a user by email for Spring Security's sign-in (D26), with their roles from
 * {@code staff_market_roles} (D2). Also stores a re-hashed password when Spring upgrades one.
 */
@Service
public class ClaimsUserDetailsService implements UserDetailsService, UserDetailsPasswordService {

    private final UserRepository users;
    private final StaffMarketRoleRepository staffRoles;

    public ClaimsUserDetailsService(UserRepository users, StaffMarketRoleRepository staffRoles) {
        this.users = users;
        this.staffRoles = staffRoles;
    }

    /** The SYSTEM user and accounts without a password count as not found: they can't sign in. */
    @Override
    @Transactional(readOnly = true)
    public ClaimsUserDetails loadUserByUsername(String email) {
        var user = users.findByEmail(email.trim())
            .filter(u -> u.getUserType() != UserType.SYSTEM && u.getPasswordHash() != null)
            .orElseThrow(() -> new UsernameNotFoundException("No user can sign in with that email"));
        return new ClaimsUserDetails(user, rolesOf(user));
    }

    /** CLAIMANT for claimants; one {MARKET}_{ROLE} per grant for staff, e.g. SG_REVIEWER (D2). */
    @Transactional(readOnly = true)
    public List<String> rolesOf(User user) {
        if (user.getUserType() == UserType.CLAIMANT) {
            return List.of("CLAIMANT");
        }
        return staffRoles.findByUserId(user.getId()).stream()
            .map(grant -> grant.getMarketCode() + "_" + grant.getRoleCode())
            .sorted()
            .toList();
    }

    /** Called by Spring after a successful sign-in if the stored hash uses weaker settings than now. */
    @Override
    @Transactional
    public UserDetails updatePassword(UserDetails userDetails, String newPasswordHash) {
        var details = (ClaimsUserDetails) userDetails;
        users.updatePasswordHash(details.getId(), newPasswordHash);
        return loadUserByUsername(details.getEmail());
    }
}
