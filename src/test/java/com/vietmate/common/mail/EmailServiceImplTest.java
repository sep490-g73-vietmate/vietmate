package com.vietmate.common.mail;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** API-06: Gmail SMTP sender. Credentials come from .env; a failure never breaks the caller. */
class EmailServiceImplTest {

    private final JavaMailSender sender = mock(JavaMailSender.class);

    @Test
    void sendsWhenConfigured() {
        EmailServiceImpl service = new EmailServiceImpl(sender, "team@vietmate.vn", "app-password");

        assertThat(service.send("an@gmail.com", "Chào", "Nội dung")).isTrue();

        ArgumentCaptor<SimpleMailMessage> msg = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(sender).send(msg.capture());
        assertThat(msg.getValue().getFrom()).isEqualTo("team@vietmate.vn");
        assertThat(msg.getValue().getTo()).containsExactly("an@gmail.com");
    }

    @Test
    void doesNothingWithoutCredentials() {
        EmailServiceImpl service = new EmailServiceImpl(sender, "", "");

        assertThat(service.isConfigured()).isFalse();
        assertThat(service.send("an@gmail.com", "Chào", "Nội dung")).isFalse();
        assertThat(service.sendVerificationEmail("an@gmail.com", "123456")).isFalse();
        verifyNoInteractions(sender);
    }

    @Test
    void aWrongAppPasswordIsReportedNotThrown() {
        EmailServiceImpl service = new EmailServiceImpl(sender, "team@vietmate.vn", "wrong");
        doThrow(new MailAuthenticationException("535 Username and Password not accepted")).when(sender).send(any(SimpleMailMessage.class));

        assertThat(service.send("an@gmail.com", "Chào", "Nội dung")).isFalse();
    }

    @Test
    void noRecipientNoMail() {
        EmailServiceImpl service = new EmailServiceImpl(sender, "team@vietmate.vn", "app-password");
        assertThat(service.send(" ", "Chào", "Nội dung")).isFalse();
        verifyNoInteractions(sender);
    }
}
