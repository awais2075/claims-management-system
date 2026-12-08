package com.claims.backend.observability;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.MDC;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Runs in the security chain once the token is checked: puts the user's id (the token's
 * subject, users.id) on the request's log lines. Ids only, never emails or names.
 * Not a bean, so it runs only inside the security chain.
 */
public class UserLoggingFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken token) {
            MDC.put(RequestLoggingFilter.USER_ID, token.getName());
            request.setAttribute(RequestLoggingFilter.USER_ATTRIBUTE, token.getName());
        }
        chain.doFilter(request, response);
    }
}
