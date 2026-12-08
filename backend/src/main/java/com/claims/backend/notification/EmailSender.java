package com.claims.backend.notification;

/** Delivers one email. Swap the logging implementation for SMTP or an email service when deployed. */
public interface EmailSender {

    void send(String to, String subject, String body);
}
