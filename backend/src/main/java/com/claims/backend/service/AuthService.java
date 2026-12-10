package com.claims.backend.service;

import com.claims.backend.config.JwtProperties;
import com.claims.backend.dto.request.ChangePasswordRequest;
import com.claims.backend.dto.request.LoginRequest;
import com.claims.backend.dto.response.LoginResponse;
import com.claims.backend.dto.response.MeResponse;
import com.claims.backend.error.BusinessRuleException;
import com.claims.backend.repository.UserRepository;
import com.claims.backend.security.ClaimsUserDetails;
import com.claims.backend.security.ClaimsUserDetailsService;
import com.claims.backend.security.TokenService;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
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
    private final JwtProperties jwtProperties;
    private final Clock clock;

    public AuthService(AuthenticationManager authenticationManager, ClaimsUserDetailsService userDetailsService,
                       UserRepository users, TokenService tokens, PasswordEncoder passwordEncoder,
                       JwtProperties jwtProperties, Clock clock) {
        this.authenticationManager = authenticationManager;
        this.userDetailsService = userDetailsService;
        this.users = users;
        this.tokens = tokens;
        this.passwordEncoder = passwordEncoder;
        this.jwtProperties = jwtProperties;
        this.clock = clock;
    }

    public LoginResponse login(LoginRequest request) {
        var authentication = authenticationManager.authenticate(
            UsernamePasswordAuthenticationToken.unauthenticated(request.email().trim(), request.password()));
        return tokenFor((ClaimsUserDetails) authentication.getPrincipal());
    }

    /**
     * A fresh token for someone with a valid one, so the frontend can keep them signed in.
     * The account is loaded again, so an inactive or locked account gets no new token and
     * the new token carries their current roles. The sign-in time is carried over: after
     * {@code claims.jwt.max-session} (12 h) the person must sign in with their password again,
     * so a stolen token can't be kept alive for ever (F7, review 2026-12-11).
     */
    @Transactional(readOnly = true)
    public LoginResponse refresh(Jwt jwt) {
        var userId = UUID.fromString(jwt.getSubject());
        var user = users.findById(userId).orElseThrow(() -> new BadCredentialsException("No account for this token"));
        var details = userDetailsService.loadUserByUsername(user.getEmail());
        if (!details.isEnabled() || !details.isAccountNonLocked()) {
            throw new BadCredentialsException("Account not active");
        }
        var authTime = authTime(jwt);
        if (authTime.plus(jwtProperties.maxSession()).isBefore(clock.instant())) {
            throw new BadCredentialsException("Signed in too long ago; sign in again");
        }
        return tokenFor(details, authTime);
    }

    /** When the token's holder signed in with their password; tokens from before this claim existed use their issue time. */
    static Instant authTime(Jwt jwt) {
        var claim = jwt.getClaims().get(TokenService.AUTH_TIME_CLAIM);
        if (claim instanceof Number seconds) {
            return Instant.ofEpochSecond(seconds.longValue());
        }
        if (claim instanceof Instant instant) {
            return instant;
        }
        return jwt.getIssuedAt() == null ? Instant.EPOCH : jwt.getIssuedAt();
    }

    /**
     * Checks the current password through Spring Security, then stores the new one's hash. Every
     * token issued before, including the caller's, stops working: they sign in again.
     */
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
        users.changePassword(user.getId(), passwordEncoder.encode(request.newPassword()));
    }

    private LoginResponse tokenFor(ClaimsUserDetails user) {
        return tokenFor(user, clock.instant());
    }

    private LoginResponse tokenFor(ClaimsUserDetails user, Instant authTime) {
        var token = tokens.issue(user, authTime);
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
