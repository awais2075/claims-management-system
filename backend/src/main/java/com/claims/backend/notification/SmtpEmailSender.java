package com.claims.backend.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/**
 * Sends emails to the SMTP server under {@code spring.mail}: locally Mailpit from
 * docker-compose (http://localhost:8025), in production a real mail server or email service.
 * A failure (server down, address refused) throws, so the email is retried and finally
 * marked FAILED.
 */
@Component
@ConditionalOnProperty(name = "claims.notifications.sender", havingValue = "smtp", matchIfMissing = true)
public class SmtpEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(SmtpEmailSender.class);

    private final JavaMailSender mail;
    private final String from;

    public SmtpEmailSender(JavaMailSender mail, @Value("${claims.notifications.from}") String from) {
        this.mail = mail;
        this.from = from;
    }

    @Override
    public void send(String to, String subject, String body) {
        var message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(to);
        message.setSubject(subject);
        message.setText(body);
        mail.send(message);
        // No address or content in the log (personal data); the caller logs the notification id.
        log.debug("Email handed to the SMTP server");
    }
}
