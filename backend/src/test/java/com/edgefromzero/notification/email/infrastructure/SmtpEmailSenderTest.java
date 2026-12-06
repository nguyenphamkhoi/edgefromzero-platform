package com.edgefromzero.notification.email.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.edgefromzero.notification.email.application.EmailSendException;
import com.edgefromzero.notification.email.application.OutgoingEmail;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.util.Map;
import java.util.Properties;
import org.eclipse.angus.mail.smtp.SMTPSendFailedException;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

class SmtpEmailSenderTest {

    private final JavaMailSender mailSender = mock(JavaMailSender.class);
    private final SmtpEmailSender sender = new SmtpEmailSender(mailSender, "no-reply@example.test");
    private final OutgoingEmail email =
            new OutgoingEmail("member@example.test", "Subject", "<p>Hello</p>", "Hello", Map.of("X-Test", "1"));

    @Test
    void send_withAnAddress_setsFromAndBothParts() throws Exception {
        var message = new MimeMessage(Session.getInstance(new Properties()));
        when(mailSender.createMimeMessage()).thenReturn(message);

        sender.send(email);

        message.saveChanges();
        assertThat(message.getFrom()[0].toString()).isEqualTo("no-reply@example.test");
        assertThat(message.getHeader("X-Test")).containsExactly("1");
        assertThat(message.getContent().toString()).isNotBlank();
        org.mockito.Mockito.verify(mailSender).send(message);
    }

    @Test
    void send_smtpRejection_throwsAnErrorWithTheReplyCodeAndNoAddress() throws Exception {
        var message = new MimeMessage(Session.getInstance(new Properties()));
        when(mailSender.createMimeMessage()).thenReturn(message);
        var smtp = new SMTPSendFailedException(
                "RCPT", 550, "mailbox member@example.test unavailable", null, null, null, null);
        doThrow(new MailSendException("failed for member@example.test", smtp))
                .when(mailSender)
                .send(any(MimeMessage.class));

        assertThatThrownBy(() -> sender.send(email))
                .isInstanceOf(EmailSendException.class)
                .hasMessage("MailSendException (SMTP 550)")
                .hasMessageNotContaining("example.test");
    }
}
