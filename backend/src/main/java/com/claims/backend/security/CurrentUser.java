package com.claims.backend.security;

import java.util.Optional;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/** The signed-in person: the subject of their access token is their {@code users.id} (D26). */
@Component
public class CurrentUser {

    /** The signed-in user's id, or empty when no one is signed in (seed data, background jobs). */
    public Optional<UUID> id() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof Jwt jwt)) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(jwt.getSubject()));
        } catch (IllegalArgumentException | NullPointerException e) {
            return Optional.empty();
        }
    }

    /** Like {@link #id()}, but refuses the request when there's no signed-in user. */
    public UUID requireId() {
        return id().orElseThrow(() -> new AccessDeniedException("No signed-in user"));
    }
}
