package com.shunyalink.auth;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.io.UnsupportedEncodingException;
import java.util.List;

/**
 * Every email ShunyaLink sends. Each is HTML in the site's colours with a plain-text copy of the same words
 * ({@link MailContent}), from "ShunyaLink" rather than a bare address.
 */
@Service
public class EmailService {

    private final JavaMailSender mailSender;
    private final String baseUrl;
    private final String frontendUrl;
    private final String mailUsername;

    public EmailService(JavaMailSender mailSender,
                        @Value("${app.base-url}") String baseUrl,
                        @Value("${app.frontend-url}") String frontendUrl,
                        @Value("${spring.mail.username:noreply.shunyalink@gmail.com}") String mailUsername) {
        this.mailSender = mailSender;
        this.baseUrl = baseUrl;
        this.frontendUrl = frontendUrl;
        this.mailUsername = mailUsername;
    }

    @Async
    public void sendVerificationEmail(String to, String token) {
        send(to, verification(token));
    }

    @Async
    public void sendPasswordResetEmail(String to, String token) {
        send(to, passwordReset(token));
    }

    /**
     * Tells an owner that links were blocked. Names them by short address only: the destination is dangerous, and a title may
     * have come from that page. Not async: the caller has to know whether it was sent.
     */
    public void sendBlockedLinks(String to, List<String> shortIds) {
        send(to, blockedLinks(shortIds));
    }

    @Async
    public void sendWelcomeEmail(String to, String name) {
        send(to, welcome(name, false));
    }

    @Async
    public void sendGoogleWelcomeEmail(String to, String name) {
        send(to, welcome(name, true));
    }

    // ─── the emails ───

    MailContent verification(String token) {
        return new MailContent("Verify your email for ShunyaLink", "One click, and you can start making links.",
                "Verify your email")
                .paragraph("Confirm that this is your email address, and you can start making short links.")
                .action("Verify my email", baseUrl + "/api/v1/auth/verify?token=" + token)
                .note("This link works once, for 24 hours. If you didn't sign up for ShunyaLink, ignore this email: "
                        + "nothing happens unless the link is opened.")
                .footer("You're getting this because this address was used to sign up at ShunyaLink.", null, null);
    }

    MailContent passwordReset(String token) {
        return new MailContent("Reset your ShunyaLink password", "The link works for one hour.", "Reset your password")
                .paragraph("Someone, hopefully you, asked to reset the password for your ShunyaLink account.")
                .action("Choose a new password", frontendUrl + "/reset-password?token=" + token)
                .note("This link works once, for 1 hour. If you didn't ask for it, ignore this email: your password stays "
                        + "as it is.")
                .footer("You're getting this because a password reset was asked for on ShunyaLink.", null, null);
    }

    MailContent blockedLinks(List<String> shortIds) {
        boolean one = shortIds.size() == 1;
        String count = one ? "one of your links" : shortIds.size() + " of your links";
        return new MailContent("ShunyaLink blocked " + count, "Anyone who opens " + (one ? "it" : "them")
                + " now sees a warning instead.", "We blocked " + count)
                .paragraph("A safety check found a problem with where " + (one ? "this link leads:" : "these links lead:"))
                .alarmItems(shortIds.stream().map(id -> withoutScheme(baseUrl) + "/" + id).toList())
                .paragraph("Anyone who opens " + (one ? "it" : "them") + " now sees a warning instead of the page. Your dashboard "
                        + "shows what the check found.")
                .action("See why", frontendUrl + "/dashboard?link=" + shortIds.getFirst())
                .footer("You're getting this because you have links on ShunyaLink.", "Stop these emails",
                        frontendUrl + "/dashboard/account");
    }

    MailContent welcome(String name, boolean google) {
        String hello = name == null || name.isBlank() ? "Your account is ready" : "Your account is ready, " + name.strip();
        return new MailContent("Welcome to ShunyaLink", "Short links, a bio page and a coding profile.", hello)
                .paragraph(google ? "You signed up with Google, so there's no password to remember."
                        : "Thanks for verifying your email. Here's what you can do now:")
                .items(List.of(
                        "Make short links. Each one is checked for phishing and malware, and checked again every few hours.",
                        "Build a bio page: one address for all your links.",
                        "Show your coding profile: Codeforces, LeetCode, AtCoder, CodeChef and GitHub on one page."))
                .action("Make your first link", frontendUrl + "/dashboard")
                .footer("You're getting this because you made a ShunyaLink account.", null, null);
    }

    // ─── sending ───

    private void send(String to, MailContent content) {
        MimeMessage message = mailSender.createMimeMessage();
        try {
            MimeMessageHelper mail = new MimeMessageHelper(message, true, "UTF-8"); // multipart: the text and the HTML
            mail.setFrom(mailUsername, "ShunyaLink");
            mail.setTo(to);
            mail.setSubject(content.subject());
            mail.setText(content.text(), content.html());
        } catch (MessagingException | UnsupportedEncodingException e) {
            throw new MailPreparationException("Couldn't build the email", e);
        }
        mailSender.send(message);
    }

    /** "https://sl.madhavv.me" → "sl.madhavv.me": how a short address is written for people. */
    private static String withoutScheme(String url) {
        return url.replaceFirst("^https?://", "");
    }
}
