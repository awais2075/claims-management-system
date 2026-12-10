package com.claims.backend.security;

import com.claims.backend.model.User;
import com.claims.backend.model.enums.UserStatus;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/**
 * A portal user as Spring Security sees them at sign-in (D26). The username is the email.
 * INACTIVE accounts are disabled and LOCKED accounts are locked, so Spring refuses both.
 */
public final class ClaimsUserDetails implements UserDetails, CredentialsContainer {

    private final UUID id;
    private final String email;
    private final String fullName;
    private final String userType;
    private final String homeMarket;
    private final UserStatus status;
    private final List<String> roles;
    private final int tokenVersion;
    private String passwordHash;

    /**
     * @param roles CLAIMANT for claimants; {MARKET}_{ROLE} such as SG_REVIEWER for staff
     */
    public ClaimsUserDetails(User user, List<String> roles) {
        this.id = user.getId();
        this.email = user.getEmail();
        this.fullName = user.getFullName();
        this.userType = user.getUserType().name();
        this.homeMarket = user.getHomeMarket();
        this.status = user.getStatus();
        this.roles = List.copyOf(roles);
        this.tokenVersion = user.getTokenVersion();
        this.passwordHash = user.getPasswordHash();
    }

    public int getTokenVersion() {
        return tokenVersion;
    }

    public UUID getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getFullName() {
        return fullName;
    }

    public String getUserType() {
        return userType;
    }

    public String getHomeMarket() {
        return homeMarket;
    }

    public List<String> getRoles() {
        return roles;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return roles.stream().map(role -> new SimpleGrantedAuthority("ROLE_" + role)).toList();
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return email;
    }

    @Override
    public boolean isEnabled() {
        return status != UserStatus.INACTIVE;
    }

    @Override
    public boolean isAccountNonLocked() {
        return status != UserStatus.LOCKED;
    }

    /** Spring calls this after sign-in, so the hash doesn't linger in memory. */
    @Override
    public void eraseCredentials() {
        passwordHash = null;
    }
}
