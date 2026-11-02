package com.vigo_be.infrastructure.security;

import com.vigo_be.infrastructure.integration.mail.AuthMailSender;
import com.vigo_be.modules.auth.exception.AuthException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AuthMailSenderTest {
    private final JavaMailSender smtp = mock(JavaMailSender.class);

    @Test
    void sendsConfiguredPlainTextEmailAndDoesNotLeakProviderErrors() {
        AuthMailSender sender = new AuthMailSender(smtp, true, "sender@example.test");
        sender.send("an@example.test", "Verify", "link");
        var message = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(smtp).send(message.capture());
        assertThat(message.getValue().getFrom()).isEqualTo("sender@example.test");
        assertThat(message.getValue().getTo()).containsExactly("an@example.test");
        assertThat(message.getValue().getText()).isEqualTo("link");
        doThrow(new MailSendException("sensitive SMTP details")).when(smtp).send(any(SimpleMailMessage.class));
        assertThatThrownBy(() -> sender.send("an@example.test", "Verify", "secret token"))
                .isInstanceOfSatisfying(AuthException.class, ex -> {
                    assertThat(ex.getCode()).isEqualTo("EMAIL_UNAVAILABLE");
                    assertThat(ex.getMessage()).doesNotContain("sensitive", "secret token");
                });
    }

    @Test
    void disabledOrMissingSenderDoesNotTryToSendMail() {
        assertThatThrownBy(() -> new AuthMailSender(smtp, false, "sender@example.test").requireConfigured()).isInstanceOf(AuthException.class);
        assertThatThrownBy(() -> new AuthMailSender(smtp, true, "").requireConfigured()).isInstanceOf(AuthException.class);
        verifyNoInteractions(smtp);
    }
}
