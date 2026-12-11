package com.claims.backend.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Writes emails to the log instead of sending them ({@code EMAIL_SENDER=log}): for tests,
 * and for running without an SMTP server. Nothing reaches the claimant.
 */
@Component
@ConditionalOnProperty(name = "claims.notifications.sender", havingValue = "log")
public class LoggingEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingEmailSender.class);

    @Override
    public void send(String to, String subject, String body) {
        log.info("EMAIL to={} subject=\"{}\"\n{}", to, subject, body);
    }
}
