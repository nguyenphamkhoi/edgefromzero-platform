package com.edgefromzero.notification.email.infrastructure;

import com.edgefromzero.notification.email.application.EmailSendException;
import com.edgefromzero.notification.email.application.EmailSender;
import com.edgefromzero.notification.email.application.OutgoingEmail;
import jakarta.mail.MessagingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import org.eclipse.angus.mail.smtp.SMTPAddressFailedException;
import org.eclipse.angus.mail.smtp.SMTPSendFailedException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

/**
 * SMTP adapter of {@link EmailSender} over Spring Mail: Mailpit locally, the provider's SMTP in production, both
 * chosen by {@code MAIL_HOST} and the other {@code spring.mail} settings. Every message has {@code From}, a text and an
 * HTML part.
 */
@Component
public class SmtpEmailSender implements EmailSender {

    private final JavaMailSender mailSender;
    private final String from;

    @Autowired
    public SmtpEmailSender(JavaMailSender mailSender, @Value("${platform.mail.from:no-reply@localhost}") String from) {
        this.mailSender = mailSender;
        this.from = from;
    }

    @Override
    public void send(OutgoingEmail email) {
        try {
            var message = mailSender.createMimeMessage();
            var helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            helper.setFrom(from);
            helper.setTo(email.to());
            helper.setSubject(email.subject());
            helper.setText(email.text(), email.html());
            for (var header : email.headers().entrySet()) {
                message.addHeader(header.getKey(), header.getValue());
            }
            mailSender.send(message);
        } catch (MessagingException | MailException | IllegalArgumentException e) {
            throw new EmailSendException(describe(e), e);
        }
    }

    /** Exception class and SMTP reply code only: the message of a mail exception may hold the address. */
    private static String describe(Exception e) {
        var causes = new ArrayList<Throwable>();
        for (Throwable t = e; t != null; t = t.getCause()) {
            causes.add(t);
            if (t instanceof MailSendException sendException) {
                causes.addAll(
                        sendException.getMessageExceptions() == null
                                ? java.util.List.of()
                                : java.util.Arrays.asList(sendException.getMessageExceptions()));
            }
        }
        var code = -1;
        for (var t : causes) {
            if (t instanceof SMTPSendFailedException failed) {
                code = failed.getReturnCode();
            } else if (t instanceof SMTPAddressFailedException failed) {
                code = failed.getReturnCode();
            }
            if (code > 0) {
                break;
            }
        }
        var description = e.getClass().getSimpleName();
        return code > 0 ? description + " (SMTP " + code + ")" : description;
    }
}
