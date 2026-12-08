package com.claims.backend.security;

import com.claims.backend.observability.ClaimMetrics;
import com.claims.backend.repository.UserRepository;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.ProviderNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.event.AbstractAuthenticationFailureEvent;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reacts to Spring Security's sign-in events: records {@code last_login_at} and logs
 * refusals. Token checks on API calls also raise success events; only password
 * sign-ins (a {@link ClaimsUserDetails} principal) count here.
 */
@Component
public class AuthenticationEventsListener {

    private static final Logger log = LoggerFactory.getLogger(AuthenticationEventsListener.class);

    private final UserRepository users;
    private final ClaimMetrics metrics;
    private final Clock clock;

    public AuthenticationEventsListener(UserRepository users, ClaimMetrics metrics, Clock clock) {
        this.users = users;
        this.metrics = metrics;
        this.clock = clock;
    }

    @EventListener
    @Transactional
    public void onSuccess(AuthenticationSuccessEvent event) {
        if (event.getAuthentication().getPrincipal() instanceof ClaimsUserDetails user) {
            users.updateLastLoginAt(user.getId(), clock.instant());
            log.info("User {} signed in", user.getId());
            metrics.signIn("SUCCESS", "none");
        }
    }

    /**
     * Logs refused sign-ins and refused tokens. The email isn't logged: it may be someone
     * else's, or mistyped personal data.
     *
     * <p>When a bearer token fails, Spring also offers it to the password sign-in manager,
     * which can't handle tokens and reports ProviderNotFoundException. That isn't a second
     * refusal, so it's skipped.
     */
    @EventListener
    public void onFailure(AbstractAuthenticationFailureEvent event) {
        var exception = event.getException();
        if (exception instanceof ProviderNotFoundException) {
            return;
        }
        if (event.getAuthentication() instanceof UsernamePasswordAuthenticationToken) {
            log.info("Sign-in refused: {}", exception.getClass().getSimpleName());
            metrics.signIn("REFUSED", exception.getClass().getSimpleName());
        } else {
            log.info("Token refused: {}", exception.getMessage());
            metrics.tokenRefused();
        }
    }
}
