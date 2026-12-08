package com.claims.backend.service;

import com.claims.backend.dto.request.LoginRequest;
import com.claims.backend.dto.response.LoginResponse;
import com.claims.backend.dto.response.MeResponse;
import com.claims.backend.repository.UserRepository;
import com.claims.backend.security.ClaimsUserDetails;
import com.claims.backend.security.ClaimsUserDetailsService;
import com.claims.backend.security.TokenService;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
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

    public AuthService(AuthenticationManager authenticationManager, ClaimsUserDetailsService userDetailsService,
                       UserRepository users, TokenService tokens) {
        this.authenticationManager = authenticationManager;
        this.userDetailsService = userDetailsService;
        this.users = users;
        this.tokens = tokens;
    }

    public LoginResponse login(LoginRequest request) {
        var authentication = authenticationManager.authenticate(
            UsernamePasswordAuthenticationToken.unauthenticated(request.email().trim(), request.password()));
        var user = (ClaimsUserDetails) authentication.getPrincipal();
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
