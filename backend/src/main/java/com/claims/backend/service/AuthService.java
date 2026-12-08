package com.claims.backend.service;

import com.claims.backend.dto.request.ChangePasswordRequest;
import com.claims.backend.dto.request.LoginRequest;
import com.claims.backend.dto.response.LoginResponse;
import com.claims.backend.dto.response.MeResponse;
import com.claims.backend.error.BusinessRuleException;
import com.claims.backend.repository.UserRepository;
import com.claims.backend.security.ClaimsUserDetails;
import com.claims.backend.security.ClaimsUserDetailsService;
import com.claims.backend.security.TokenService;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sign-in through Spring Security's {@link AuthenticationManager}, then an access token
 * for the signed-in user (D26). A failed sign-in throws Spring's AuthenticationException,
 * which the API turns into one 401 answer.
 */
@Service
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final ClaimsUserDetailsService userDetailsService;
    private final UserRepository users;
    private final TokenService tokens;
    private final PasswordEncoder passwordEncoder;

    public AuthService(AuthenticationManager authenticationManager, ClaimsUserDetailsService userDetailsService,
                       UserRepository users, TokenService tokens, PasswordEncoder passwordEncoder) {
        this.authenticationManager = authenticationManager;
        this.userDetailsService = userDetailsService;
        this.users = users;
        this.tokens = tokens;
        this.passwordEncoder = passwordEncoder;
    }

    public LoginResponse login(LoginRequest request) {
        var authentication = authenticationManager.authenticate(
            UsernamePasswordAuthenticationToken.unauthenticated(request.email().trim(), request.password()));
        return tokenFor((ClaimsUserDetails) authentication.getPrincipal());
    }

    /**
     * A fresh token for someone with a valid one, so the frontend can keep them signed in.
     * The account is loaded again, so an inactive or locked account gets no new token and
     * the new token carries their current roles.
     */
    @Transactional(readOnly = true)
    public LoginResponse refresh(UUID userId) {
        var user = users.findById(userId).orElseThrow(() -> new BadCredentialsException("No account for this token"));
        var details = userDetailsService.loadUserByUsername(user.getEmail());
        if (!details.isEnabled() || !details.isAccountNonLocked()) {
            throw new BadCredentialsException("Account not active");
        }
        return tokenFor(details);
    }

    /** Checks the current password through Spring Security, then stores the new one's hash. */
    @Transactional
    public void changePassword(UUID userId, ChangePasswordRequest request) {
        var user = users.findById(userId).orElseThrow(() -> new BadCredentialsException("No account for this token"));
        try {
            authenticationManager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(user.getEmail(), request.currentPassword()));
        } catch (AuthenticationException e) {
            // 422, not 401: the person is signed in, only the password they typed is wrong.
            throw new BusinessRuleException("WRONG_CURRENT_PASSWORD", "The current password is wrong.");
        }
        if (request.currentPassword().equals(request.newPassword())) {
            throw new BusinessRuleException("SAME_PASSWORD", "Choose a password different from the current one.");
        }
        users.updatePasswordHash(user.getId(), passwordEncoder.encode(request.newPassword()));
    }

    private LoginResponse tokenFor(ClaimsUserDetails user) {
        var token = tokens.issue(user);
        var me = new MeResponse(user.getId(), user.getEmail(), user.getFullName(), user.getUserType(),
            user.getHomeMarket(), user.getRoles(), token.getExpiresAt());
        return new LoginResponse(token.getTokenValue(), "Bearer",
            ChronoUnit.SECONDS.between(token.getIssuedAt(), token.getExpiresAt()), token.getExpiresAt(), me);
    }

    @Transactional(readOnly = true)
    public MeResponse me(UUID userId, Instant tokenExpiresAt) {
        var user = users.findById(userId).orElseThrow(() -> new AccessDeniedException("No account for this token"));
        return new MeResponse(user.getId(), user.getEmail(), user.getFullName(), user.getUserType().name(),
            user.getHomeMarket(), userDetailsService.rolesOf(user), tokenExpiresAt);
    }
}
