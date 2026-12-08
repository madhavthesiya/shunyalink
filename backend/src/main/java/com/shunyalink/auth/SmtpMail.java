package com.shunyalink.auth;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;

import java.io.UnsupportedEncodingException;

/**
 * Email over SMTP (Gmail, with an app password). Production uses it until {@code RESEND_API_KEY} is set: Render's free
 * plan says it blocks SMTP, but on 8 Dec 2026 it still worked from our service (ADR 0056).
 */
final class SmtpMail implements MailTransport {

    private final JavaMailSender mailSender;

    SmtpMail(JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    @Override
    public void send(String from, String to, MailContent content) {
        MimeMessage message = mailSender.createMimeMessage();
        try {
            MimeMessageHelper mail = new MimeMessageHelper(message, true, "UTF-8"); // multipart: the text and the HTML
            mail.setFrom(from, "ShunyaLink");
            mail.setTo(to);
            mail.setSubject(content.subject());
            mail.setText(content.text(), content.html());
        } catch (MessagingException | UnsupportedEncodingException e) {
            throw new MailPreparationException("Couldn't build the email", e);
        }
        mailSender.send(message);
    }
}
