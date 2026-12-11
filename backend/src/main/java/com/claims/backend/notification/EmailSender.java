package com.claims.backend.notification;

/** Delivers one email: {@link SmtpEmailSender}, or {@link LoggingEmailSender} with {@code EMAIL_SENDER=log}. */
public interface EmailSender {

    void send(String to, String subject, String body);
}
