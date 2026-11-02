package com.vigo_be.infrastructure.integration.mail;

import com.vigo_be.modules.auth.exception.AuthException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

@Component
public class AuthMailSender {
    private final JavaMailSender mail;
    private final boolean enabled;
    private final String from;

    public AuthMailSender(JavaMailSender mail, @Value("${app.auth.email.enabled:false}") boolean enabled,
                          @Value("${app.auth.email.from:}") String from) {
        this.mail = mail;
        this.enabled = enabled;
        this.from = from;
    }

    public void requireConfigured() {
        if (!enabled || from.isBlank()) { throw unavailable(); }
    }

    public void send(String recipient, String subject, String body) {
        requireConfigured();
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(recipient);
        message.setSubject(subject);
        message.setText(body);
        try {
            mail.send(message);
        } catch (MailException ex) {
            // Không đưa thông tin SMTP, địa chỉ hoặc token vào response/log.
            throw unavailable();
        }
    }

    private AuthException unavailable() {
        return new AuthException(HttpStatus.SERVICE_UNAVAILABLE, "EMAIL_UNAVAILABLE",
                "Chưa thể gửi email. Vui lòng thử lại bằng chức năng gửi lại email xác minh");
    }
}
