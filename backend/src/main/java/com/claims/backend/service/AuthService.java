package com.claims.backend.service;

import com.claims.backend.dto.request.LoginRequest;
import com.claims.backend.dto.response.LoginResponse;
import com.claims.backend.dto.response.MeResponse;
import com.claims.backend.error.InvalidCredentialsException;
import com.claims.backend.model.User;
import com.claims.backend.model.enums.UserStatus;
import com.claims.backend.model.enums.UserType;
import com.claims.backend.repository.StaffMarketRoleRepository;
import com.claims.backend.repository.UserRepository;
import com.claims.backend.security.TokenService;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Signs people in with email and password and issues their access token (D26). */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserRepository users;
    private final StaffMarketRoleRepository staffRoles;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokens;
    private final Clock clock;

    /** Checked when the email is unknown, so a wrong email takes as long as a wrong password. */
    private final String dummyHash;

    public AuthService(UserRepository users, StaffMarketRoleRepository staffRoles, PasswordEncoder passwordEncoder,
                       TokenService tokens, Clock clock) {
        this.users = users;
        this.staffRoles = staffRoles;
        this.passwordEncoder = passwordEncoder;
        this.tokens = tokens;
        this.clock = clock;
        this.dummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    @Transactional
    public LoginResponse login(LoginRequest request) {
        var user = users.findByEmail(request.email().trim()).orElse(null);
        var hash = user != null && user.getPasswordHash() != null ? user.getPasswordHash() : dummyHash;
        var passwordOk = passwordEncoder.matches(request.password(), hash);

        // One answer for every failure, so sign-in can't be used to find out which emails exist.
        if (user == null || !passwordOk || user.getUserType() == UserType.SYSTEM || user.getStatus() != UserStatus.ACTIVE) {
            log.info("Sign-in refused for {}", user == null ? "an unknown email" : "user " + user.getId());
            throw new InvalidCredentialsException();
        }

        user.setLastLoginAt(clock.instant());
        var roles = rolesOf(user);
        var token = tokens.issue(user, roles);
        log.info("User {} signed in", user.getId());
        return new LoginResponse(token.getTokenValue(), "Bearer",
            ChronoUnit.SECONDS.between(token.getIssuedAt(), token.getExpiresAt()), token.getExpiresAt(),
            toMe(user, roles, token.getExpiresAt()));
    }

    @Transactional(readOnly = true)
    public MeResponse me(UUID userId, Instant tokenExpiresAt) {
        var user = users.findById(userId).orElseThrow(() -> new AccessDeniedException("No account for this token"));
        return toMe(user, rolesOf(user), tokenExpiresAt);
    }

    /** CLAIMANT for claimants; one {MARKET}_{ROLE} per grant for staff, e.g. SG_REVIEWER (D2). */
    private List<String> rolesOf(User user) {
        if (user.getUserType() == UserType.CLAIMANT) {
            return List.of("CLAIMANT");
        }
        return staffRoles.findByUserId(user.getId()).stream()
            .map(grant -> grant.getMarketCode() + "_" + grant.getRoleCode())
            .sorted()
            .toList();
    }

    private static MeResponse toMe(User user, List<String> roles, Instant tokenExpiresAt) {
        return new MeResponse(user.getId(), user.getEmail(), user.getFullName(), user.getUserType().name(),
            user.getHomeMarket(), roles, tokenExpiresAt);
    }
}
