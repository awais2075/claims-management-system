package com.claims.backend.observability;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Gives every request an id (the caller's X-Request-Id if it's safe, otherwise a new one),
 * returns it in the response, and puts it on every log line of the request (MDC
 * {@code requestId}; the user is added by {@link UserLoggingFilter}). Writes one access-log
 * line per API call: method, path, status and time. Query strings aren't logged, as they
 * can hold search text.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RequestLoggingFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Request-Id";
    static final String REQUEST_ID = "requestId";
    static final String USER_ID = "userId";
    static final String USER_ATTRIBUTE = RequestLoggingFilter.class.getName() + ".userId";

    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9._-]{8,64}");
    private static final Logger access = LoggerFactory.getLogger("com.claims.backend.access");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var incoming = request.getHeader(HEADER);
        var requestId = incoming != null && SAFE_ID.matcher(incoming).matches() ? incoming : UUID.randomUUID().toString();
        MDC.put(REQUEST_ID, requestId);
        response.setHeader(HEADER, requestId);
        var start = System.nanoTime();
        try {
            chain.doFilter(request, response);
        } finally {
            if (!request.getRequestURI().startsWith("/actuator")) {
                logAccess(request, response, (System.nanoTime() - start) / 1_000_000);
            }
            MDC.remove(REQUEST_ID);
            MDC.remove(USER_ID);
        }
    }

    private static void logAccess(HttpServletRequest request, HttpServletResponse response, long millis) {
        if (request.getAttribute(USER_ATTRIBUTE) instanceof String userId) {
            MDC.put(USER_ID, userId);
        }
        var status = response.getStatus();
        (status >= 500 ? access.atWarn() : access.atInfo())
            .addKeyValue("http.request.method", request.getMethod())
            .addKeyValue("url.path", request.getRequestURI())
            .addKeyValue("http.response.status_code", status)
            .addKeyValue("event.duration_ms", millis)
            .log("{} {} {} {}ms", request.getMethod(), request.getRequestURI(), status, millis);
    }
}
